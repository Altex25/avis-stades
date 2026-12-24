"""Refines one part of a generated model in Blender: chamfered edges and soft shadows stored per vertex.

Usage: blender -b -P refine.py -- <model.glb> <part> <output.json>
The output holds one triangle list per material, in glTF axes, with a colour multiplier per vertex.
"""

import json
import math
import sys
from collections import defaultdict

import bmesh
import bpy
from mathutils import Vector
from mathutils.bvhtree import BVHTree

CELL_SIZES = {
    "grassLight": 6, "grassDark": 6, "paving": 14, "concrete": 11, "cladding": 10, "brick": 9,
    "roof": 14, "canopy": 14, "shade": 10, "glass": 25, "accent": 25, "step": 32,
}
SMOOTH_MATERIALS = {"seat", "seatWhite", "step", "steel", "marking"}
CHAMFERED_MATERIALS = {"brick": {"brick"}, "roof": {"roof", "cladding"}}
CHAMFER = 0.28
SHARP_EDGE = math.radians(50)
CREASE = math.radians(30)
RAYS = 48
REACH = 45.0
THIN_MATERIALS = {"steel", "marking"}
SELF_SHADED = {"seat": 1.4, "seatWhite": 1.4, "step": 1.25, "steel": 1.25}


def world_mesh(source):
    mesh = bmesh.new()
    mesh.from_mesh(source.data)
    mesh.transform(source.matrix_world)
    bmesh.ops.remove_doubles(mesh, verts=mesh.verts, dist=0.008)
    return mesh


def material_names(source):
    return [material.name for material in source.data.materials]


def remove_hidden_partitions(mesh):
    """Deletes the faces that two neighbouring plates share."""
    bmesh.ops.dissolve_limit(
        mesh, angle_limit=math.radians(0.4), verts=mesh.verts, edges=mesh.edges, delimit={"MATERIAL"}
    )
    groups = defaultdict(list)
    for face in mesh.faces:
        groups[frozenset(vertex.index for vertex in face.verts)].append(face)
    doubled = [face for faces in groups.values() if len(faces) > 1 for face in faces]
    bmesh.ops.delete(mesh, geom=doubled, context="FACES_ONLY")


def is_step(edge):
    """Tells stairs and plinths apart: their edges are horizontal and close to the ground."""
    (low, high) = sorted(vertex.co.z for vertex in edge.verts)
    return high - low < 0.1 and high < 5


def chamfer(mesh, names):
    bmesh.ops.recalc_face_normals(mesh, faces=mesh.faces)
    edges = []
    for edge in mesh.edges:
        if len(edge.link_faces) != 2 or edge.calc_length() < 3 or is_step(edge):
            continue
        materials = {names[face.material_index] for face in edge.link_faces}
        eligible = any(
            leader in materials and materials <= allowed for leader, allowed in CHAMFERED_MATERIALS.items()
        )
        normals = [face.normal for face in edge.link_faces]
        if eligible and SHARP_EDGE < normals[0].angle(normals[1], 0) < math.pi - SHARP_EDGE:
            edges.append(edge)
    if edges:
        bmesh.ops.bevel(
            mesh, geom=edges, offset=CHAMFER, offset_type="OFFSET", segments=1, profile=0.5,
            affect="EDGES", clamp_overlap=True, material=-1,
        )


def split_into_cells(mesh, names):
    for name, size in CELL_SIZES.items():
        if name not in names:
            continue
        index = names.index(name)
        for axis in range(3):
            faces = [face for face in mesh.faces if face.material_index == index]
            if not faces:
                break
            values = [vertex.co[axis] for face in faces for vertex in face.verts]
            low, high = min(values), max(values)
            cells = round((high - low) / size)
            for step in range(1, cells):
                faces = [face for face in mesh.faces if face.material_index == index]
                edges = dict.fromkeys(edge for face in faces for edge in face.edges)
                vertices = dict.fromkeys(vertex for face in faces for vertex in face.verts)
                normal = Vector((axis == 0, axis == 1, axis == 2))
                bmesh.ops.bisect_plane(
                    mesh, geom=[*vertices, *edges, *faces], dist=0.02, plane_no=normal,
                    plane_co=normal * (low + (high - low) * step / cells),
                )
    bmesh.ops.triangulate(mesh, faces=mesh.faces)


def hemisphere():
    """Cosine-weighted directions around +Z."""
    golden = math.pi * (3 - math.sqrt(5))
    directions = []
    for i in range(RAYS):
        radius = math.sqrt((i + 0.5) / RAYS)
        directions.append(
            Vector((radius * math.cos(i * golden), radius * math.sin(i * golden), math.sqrt(1 - radius**2)))
        )
    return directions


def daylight(tree, point, normal, directions):
    """Share of diffuse light received at a point, between 0 and 1, bounces included."""
    turn = Vector((0, 0, 1)).rotation_difference(normal).to_matrix()
    origin = point + normal * 0.04
    total = 0.0
    for direction in directions:
        ray = turn @ direction
        distance = tree.ray_cast(origin, ray, REACH)[3]
        if distance is not None:
            total += 0.2 + 0.6 * distance / REACH
        else:
            total += 1.0 if ray.z > 0 else 0.6
    return total / RAYS


def bake(mesh, names, tree):
    """Returns the light level of every face corner; sheets take the level of their brighter side."""
    directions = hemisphere()
    levels = {}
    for face in mesh.faces:
        gain = SELF_SHADED.get(names[face.material_index], 1)
        centre = face.calc_center_median()
        for loop in face.loops:
            corner = loop.vert.co
            inward = centre - corner
            point = corner + inward * min(0.2, 0.3 / max(inward.length, 1e-6))
            sides = [daylight(tree, point, normal, directions) for normal in (face.normal, -face.normal)]
            levels[loop.index] = min(1, gain * max(sides))
    return average_smooth_corners(mesh, names, levels)


def average_smooth_corners(mesh, names, levels):
    result = {}
    for vertex in mesh.verts:
        for loop in vertex.link_loops:
            material = loop.face.material_index
            smooth = names[material] in SMOOTH_MATERIALS
            peers = [
                levels[other.index] for other in vertex.link_loops
                if other.face.material_index == material
                and (smooth or other.index == loop.index or abs(other.face.normal.dot(loop.face.normal)) > math.cos(CREASE))
            ]
            result[loop.index] = sum(peers) / len(peers)
    return result


def tint(level):
    """Turns a light level into a colour multiplier whose shadows lean slightly towards blue."""
    return [round(level**power, 3) for power in (1.12, 1.05, 0.95)]


def surfaces(mesh, names, levels):
    result = {name: {"positions": [], "colors": [], "triangles": []} for name in names}
    for face in mesh.faces:
        surface = result[names[face.material_index]]
        for loop in face.loops:
            x, y, z = loop.vert.co
            surface["triangles"].append(len(surface["positions"]) // 3)
            surface["positions"] += [round(x, 4), round(z, 4), round(-y, 4)]
            surface["colors"] += tint(levels[loop.index])
    return {name: surface for name, surface in result.items() if surface["triangles"]}


def occluders(part, mesh, names):
    """Gathers the refined part and the rest of the model, thin beams excluded, for ray casting."""
    vertices = [vertex.co.copy() for vertex in mesh.verts]
    polygons = [
        [vertex.index for vertex in face.verts]
        for face in mesh.faces if names[face.material_index] not in THIN_MATERIALS
    ]
    for source in bpy.data.objects:
        if source.type != "MESH" or source.name == part:
            continue
        offset = len(vertices)
        vertices += [source.matrix_world @ vertex.co for vertex in source.data.vertices]
        thin = {i for i, name in enumerate(material_names(source)) if name in THIN_MATERIALS}
        polygons += [
            [offset + i for i in polygon.vertices]
            for polygon in source.data.polygons if polygon.material_index not in thin
        ]
    return BVHTree.FromPolygons(vertices, polygons)


def main(model, part, output):
    bpy.ops.wm.read_factory_settings(use_empty=True)
    bpy.ops.import_scene.gltf(filepath=model)
    bpy.context.view_layer.update()

    source = bpy.data.objects[part]
    names = material_names(source)
    mesh = world_mesh(source)
    mesh.verts.index_update()
    remove_hidden_partitions(mesh)
    mesh.normal_update()
    if part == "Ground":
        lowest = min(vertex.co.z for vertex in mesh.verts)
        underside = [face for face in mesh.faces if face.calc_center_median().z < lowest + 0.01]
        bmesh.ops.delete(mesh, geom=underside, context="FACES_ONLY")
    chamfer(mesh, names)
    split_into_cells(mesh, names)
    mesh.normal_update()
    mesh.verts.index_update()
    mesh.faces.index_update()
    for index, loop in enumerate(loop for face in mesh.faces for loop in face.loops):
        loop.index = index
    with open(output, "w", encoding="utf-8") as file:
        json.dump(surfaces(mesh, names, bake(mesh, names, occluders(part, mesh, names))), file)


main(*sys.argv[sys.argv.index("--") + 1 :])
