"""Renders a realistic picture of a refined model in its neighbourhood with Cycles.

Usage: blender -b -P render.py -- <model.glb> <surroundings.json> <output.webp> [width] [samples]
"""

import json
import math
import random
import sys

import bmesh
import bpy
from mathutils import Vector, noise
from mathutils.geometry import tessellate_polygon

CAMERA = (262, 178, 268)
TARGET = (6, 0, 4)
LENS = 46
SUN_ELEVATION = math.radians(40)
SUN_AZIMUTH = (0.42, 0.9)
ROAD_WIDTHS = {"primary": 11, "secondary": 10, "tertiary": 9, "pedestrian": 5, "service": 4.5}
CAR_COLORS = ["#c9ccce", "#23262b", "#6d7378", "#8c1c22", "#26426b", "#e8e8e6"]
SITE = ((-124, -126), (132, 90))

SURFACES = {
    "seat": {"color": "#b30c24", "roughness": 0.45},
    "seatWhite": {"color": "#e8e8e4", "roughness": 0.45},
    "step": {"color": "#7d7973", "roughness": 0.9},
    "concrete": {"color": "#a5a29c", "roughness": 0.9, "variation": 0.15},
    "cladding": {"color": "#c9cdd0", "roughness": 0.45, "variation": 0.06, "ribs": 0.6},
    "roof": {"color": "#d5d8da", "roughness": 0.4, "variation": 0.1, "ribs": 1.2},
    "canopy": {"color": "#9fb0bc", "roughness": 0.12, "transmission": 0.55},
    "steel": {"color": "#8b9299", "roughness": 0.4, "metallic": 0.6},
    "brick": {"color": "#7a4334", "roughness": 0.9, "variation": 0.3},
    "glass": {"color": "#16202a", "roughness": 0.06, "metallic": 0.4},
    "shade": {"color": "#26282c", "roughness": 0.8},
    "accent": {"color": "#a30a20", "roughness": 0.45},
    "grassLight": {"color": "#4c8a2b", "roughness": 0.95, "variation": 0.12},
    "grassDark": {"color": "#37701f", "roughness": 0.95, "variation": 0.12},
    "marking": {"color": "#f2f2f2", "roughness": 0.7},
    "paving": {"color": "#857c72", "roughness": 0.9, "variation": 0.25},
    "land": {"color": "#66655a", "roughness": 1, "variation": 0.45},
    "road": {"color": "#3d3e41", "roughness": 0.9, "variation": 0.12},
    "green": {"color": "#4a6b2c", "roughness": 1, "variation": 0.35},
    "wall": {"color": "#6d4a40", "roughness": 0.95, "variation": 0.5},
    "tiles": {"color": "#4b4644", "roughness": 0.85, "variation": 0.5},
    "leaves": {"color": "#33491f", "roughness": 1, "variation": 0.6},
}


def linear(hexadecimal):
    channels = [int(hexadecimal[i : i + 2], 16) / 255 for i in (1, 3, 5)]
    return [c / 12.92 if c <= 0.04045 else ((c + 0.055) / 1.055) ** 2.4 for c in channels]


def make_material(name, color, roughness, metallic=0, transmission=0, variation=0, ribs=0):
    material = bpy.data.materials.new(f"render-{name}")
    nodes, links = material.node_tree.nodes, material.node_tree.links
    shader = nodes["Principled BSDF"]
    base = linear(color)
    shader.inputs["Base Color"].default_value = (*base, 1)
    shader.inputs["Roughness"].default_value = roughness
    shader.inputs["Metallic"].default_value = metallic
    shader.inputs["Alpha"].default_value = 1 - transmission
    position = nodes.new("ShaderNodeNewGeometry").outputs["Position"]
    if variation:
        grain = nodes.new("ShaderNodeTexNoise")
        grain.inputs["Scale"].default_value = 0.35
        grain.inputs["Detail"].default_value = 9
        grain.inputs["Roughness"].default_value = 0.68
        ramp = nodes.new("ShaderNodeMapRange")
        ramp.inputs["From Min"].default_value, ramp.inputs["From Max"].default_value = 0.3, 0.7
        ramp.inputs["To Min"].default_value, ramp.inputs["To Max"].default_value = 1 - variation, 1 + variation
        tint = nodes.new("ShaderNodeVectorMath")
        tint.operation = "SCALE"
        tint.inputs[0].default_value = base
        links.new(position, grain.inputs["Vector"])
        links.new(grain.outputs[0], ramp.inputs["Value"])
        links.new(ramp.outputs[0], tint.inputs["Scale"])
        links.new(tint.outputs[0], shader.inputs["Base Color"])
    if ribs:
        wave = nodes.new("ShaderNodeTexWave")
        wave.bands_direction = "Z" if name == "cladding" else "X"
        wave.inputs["Scale"].default_value = 0.3 / ribs
        bump = nodes.new("ShaderNodeBump")
        bump.inputs["Strength"].default_value = 0.6
        bump.inputs["Distance"].default_value = 0.15
        links.new(position, wave.inputs["Vector"])
        links.new(wave.outputs[1], bump.inputs["Height"])
        links.new(bump.outputs[0], shader.inputs["Normal"])
    return material


def add_object(name, vertices, faces, materials, indices=None):
    data = bpy.data.meshes.new(name)
    data.from_pydata(vertices, [], faces)
    for material in materials:
        data.materials.append(material)
    if indices:
        data.polygons.foreach_set("material_index", indices)
    instance = bpy.data.objects.new(name, data)
    bpy.context.collection.objects.link(instance)
    return instance


def flat_areas(name, outlines, height, material):
    vertices, faces = [], []
    for outline in outlines:
        points = [Vector((x, -z, height)) for x, z in outline]
        if points[0] == points[-1]:
            points.pop()
        if len(points) < 3:
            continue
        offset = len(vertices)
        vertices += points
        faces += [[offset + i for i in triangle] for triangle in tessellate_polygon([points])]
    add_object(name, vertices, faces, [material])


def roads(items, height, material):
    outlines = []
    for item in items:
        half = ROAD_WIDTHS.get(item["kind"], 7) / 2
        for (x0, z0), (x1, z1) in zip(item["path"], item["path"][1:]):
            length = math.hypot(x1 - x0, z1 - z0)
            if length < 0.1:
                continue
            dx, dz = (x1 - x0) / length * half, (z1 - z0) / length * half
            x0, z0, x1, z1 = x0 - dx * 0.4, z0 - dz * 0.4, x1 + dx * 0.4, z1 + dz * 0.4
            outlines.append([(x0 - dz, z0 + dx), (x1 - dz, z1 + dx), (x1 + dz, z1 - dx), (x0 + dz, z0 - dx)])
    flat_areas("roads", outlines, height, material)


def on_site(outline):
    x = sum(point[0] for point in outline) / len(outline)
    z = sum(point[1] for point in outline) / len(outline)
    (x0, z0), (x1, z1) = SITE
    return x0 + 14 < x < x1 - 8 and z0 + 14 < z < z1 - 8


def house_details(vertices, faces, indices, axis, across, bounds, ridge):
    """Adds a chimney and, on both long sides, windows on two floors."""
    a0, a1, b0, b1 = bounds

    def quad(corners, material):
        start = len(vertices)
        for a, b, height in corners:
            point = axis * a + across * b
            vertices.append((point.x, point.y, height))
        faces.append([start, start + 1, start + 2, start + 3])
        indices.append(material)

    middle, low, high = (b0 + b1) / 2, ridge - 0.8, ridge + 1.1
    near, far, left, right = a0 + 0.1, a0 + 0.8, middle - 0.7, middle + 0.7
    ring = [(near, left), (far, left), (far, right), (near, right)]
    for i, (a, b) in enumerate(ring):
        following = ring[(i + 1) % 4]
        quad([(a, b, low), (*following, low), (*following, high), (a, b, high)], 0)
    quad([(a, b, high) for a, b in ring], 0)

    count = max(1, round((a1 - a0) / 2.4))
    for side in (b0 - 0.04, b1 + 0.04):
        for i in range(count):
            centre = a0 + (a1 - a0) * (i + 0.5) / count
            for sill in (0.9, 3.5):
                quad([
                    (centre - 0.5, side, sill), (centre + 0.5, side, sill),
                    (centre + 0.5, side, sill + 1.4), (centre - 0.5, side, sill + 1.4),
                ], 2)


def cars(items, paints, pane):
    """Parks cars along both sides of the streets."""
    dice = random.Random(11)
    vertices, faces, indices = [], [], []
    for item in items:
        if item["kind"] not in {"residential", "tertiary", "service"}:
            continue
        kerb = ROAD_WIDTHS.get(item["kind"], 7) / 2 - 1.1
        for start, end in zip(item["path"], item["path"][1:]):
            origin = Vector((start[0], -start[1]))
            street = Vector((end[0], -end[1])) - origin
            if street.length < 9 or on_site([start]):
                continue
            along = street.normalized()
            across = Vector((-along.y, along.x))
            for slot in range(int(street.length / 6)):
                for side in (-1, 1):
                    if dice.random() > 0.45:
                        continue
                    centre = origin + along * (slot * 6 + 3 + dice.uniform(-0.6, 0.6)) + across * side * kerb
                    paint = dice.randrange(len(paints))
                    for half_length, half_width, low, high, top, material in [
                        (2.1, 0.88, 0.1, 0.85, 1, paint), (1.2, 0.78, 0.85, 1.45, 0.8, len(paints)),
                    ]:
                        first = len(vertices)
                        for height, scale in ((low, 1), (high, top)):
                            for u, v in ((-1, -1), (1, -1), (1, 1), (-1, 1)):
                                point = centre + along * u * half_length * scale + across * v * half_width * scale
                                vertices.append((point.x, point.y, height))
                        faces += [[first + i, first + (i + 1) % 4, first + 4 + (i + 1) % 4, first + 4 + i] for i in range(4)]
                        faces.append([first + 4, first + 5, first + 6, first + 7])
                        indices += [material] * 4 + [paint]
    add_object("cars", vertices, faces, [*paints, pane], indices)


def buildings(outlines, wall, tiles, pane):
    """Extrudes footprints; plain rectangles get a gabled roof along their neighbours' ridge line."""
    vertices, faces, indices = [], [], []
    for outline in outlines:
        points = [Vector((x, -z)) for x, z in outline[:-1]]
        if len(points) < 3 or on_site(outline):
            continue
        edges = [points[(i + 1) % len(points)] - point for i, point in enumerate(points)]
        axis = max(edges, key=lambda edge: edge.length).normalized()
        across = Vector((-axis.y, axis.x))
        along_values = [point.dot(axis) for point in points]
        across_values = [point.dot(across) for point in points]
        a0, a1, b0, b1 = min(along_values), max(along_values), min(across_values), max(across_values)
        area = abs(sum(p.cross(points[(i + 1) % len(points)]) for i, p in enumerate(points))) / 2
        offset, count = len(vertices), len(points)
        eaves = 5.6 if area < 260 else 6.5
        vertices += [(p.x, p.y, 0) for p in points] + [(p.x, p.y, eaves) for p in points]
        for i in range(count):
            following = (i + 1) % count
            faces.append([offset + i, offset + following, offset + count + following, offset + count + i])
            indices.append(0)
        if area < 260 and area > 0.6 * (a1 - a0) * (b1 - b0):
            if b1 - b0 < 7.5:
                a0, a1, b0, b1, axis, across = b0, b1, a0, a1, across, axis
            middle, ridge = (b0 + b1) / 2, eaves + 2.6
            start = len(vertices)
            for a, b, height in [
                (a0, b0, eaves), (a1, b0, eaves), (a1, middle, ridge), (a0, middle, ridge), (a0, b1, eaves), (a1, b1, eaves),
            ]:
                point = axis * a + across * b
                vertices.append((point.x, point.y, height))
            faces += [[start, start + 1, start + 2, start + 3], [start + 3, start + 2, start + 5, start + 4]]
            indices += [1, 1]
            faces += [[start, start + 3, start + 4], [start + 1, start + 5, start + 2]]
            indices += [0, 0]
            house_details(vertices, faces, indices, axis, across, (a0, a1, b0, b1), ridge)
        else:
            top = [Vector((p.x, p.y, eaves)) for p in points]
            for triangle in tessellate_polygon([top]):
                faces.append([offset + count + i for i in triangle])
                indices.append(1)
    add_object("buildings", vertices, faces, [wall, tiles, pane], indices)


def inside(point, outline):
    x, z = point
    result = False
    for (x0, z0), (x1, z1) in zip(outline, outline[1:]):
        if (z0 > z) != (z1 > z) and x < (x1 - x0) * (z - z0) / (z1 - z0) + x0:
            result = not result
    return result


def trees(positions, greens, material):
    """Places mapped trees, then lines the edges of green areas with others."""
    dice = random.Random(7)
    spots = [tuple(position) for position in positions]
    for outline in greens:
        for (x0, z0), (x1, z1) in zip(outline, outline[1:]):
            for _ in range(int(math.hypot(x1 - x0, z1 - z0) / 9)):
                t = dice.random()
                spot = (x0 + (x1 - x0) * t + dice.uniform(-16, 16), z0 + (z1 - z0) * t + dice.uniform(-16, 16))
                if inside(spot, outline) and not on_site([spot]):
                    spots.append(spot)
    crowns = []
    for variant in range(4):
        mesh = bmesh.new()
        for _ in range(9):
            tuft = bmesh.ops.create_icosphere(mesh, subdivisions=3, radius=dice.uniform(0.38, 0.6))["verts"]
            offset = Vector([dice.gauss(0, 1) for _ in range(3)]).normalized() * dice.uniform(0.3, 0.6)
            for vertex in tuft:
                bump = noise.noise(vertex.co * 5 + offset * 9) * 0.22 + noise.noise(vertex.co * 13) * 0.12
                vertex.co += vertex.co.normalized() * bump + offset
        data = bpy.data.meshes.new(f"crown-{variant}")
        mesh.to_mesh(data)
        data.materials.append(material)
        crowns.append(data)
    for x, z in spots:
        radius = dice.uniform(3, 5.6)
        crown = bpy.data.objects.new("tree", dice.choice(crowns))
        crown.location = (x, -z, radius * 1.15)
        crown.scale = (radius, radius, radius * dice.uniform(1, 1.35))
        crown.rotation_euler.z = dice.uniform(0, math.tau)
        bpy.context.collection.objects.link(crown)


def light_and_camera(scene):
    sky = bpy.data.worlds.new("sky")
    scene.world = sky
    texture = sky.node_tree.nodes.new("ShaderNodeTexSky")
    texture.sky_type = "MULTIPLE_SCATTERING"
    texture.sun_disc = False
    texture.sun_elevation = SUN_ELEVATION
    background = sky.node_tree.nodes["Background"]
    background.inputs["Strength"].default_value = 0.11
    sky.node_tree.links.new(texture.outputs[0], background.inputs["Color"])

    sun = bpy.data.objects.new("sun", bpy.data.lights.new("sun", "SUN"))
    sun.data.energy = 4
    sun.data.angle = math.radians(0.7)
    sun.data.color = (1, 0.93, 0.83)
    x, z = Vector(SUN_AZIMUTH).normalized() * math.cos(SUN_ELEVATION)
    sun.rotation_euler = Vector((x, -z, math.sin(SUN_ELEVATION))).to_track_quat("Z", "Y").to_euler()
    scene.collection.objects.link(sun)

    camera = bpy.data.objects.new("camera", bpy.data.cameras.new("camera"))
    camera.data.lens = LENS
    camera.data.clip_end = 5000
    position, target = (Vector((x, -z, y)) for x, y, z in (CAMERA, TARGET))
    camera.location = position
    camera.rotation_euler = (target - position).to_track_quat("-Z", "Y").to_euler()
    scene.collection.objects.link(camera)
    scene.camera = camera


def configure(scene, output, width, samples):
    scene.render.engine = "CYCLES"
    preferences = bpy.context.preferences.addons["cycles"].preferences
    for backend in ("METAL", "OPTIX", "CUDA", "HIP", "ONEAPI"):
        try:
            preferences.compute_device_type = backend
        except TypeError:
            continue
        preferences.get_devices()
        if any(device.type == backend for device in preferences.devices):
            for device in preferences.devices:
                device.use = device.type == backend
            scene.cycles.device = "GPU"
            break
    scene.cycles.samples = samples
    scene.cycles.use_denoising = True
    scene.cycles.max_bounces = 6
    scene.view_settings.view_transform = "AgX"
    scene.view_settings.look = "AgX - Medium High Contrast"
    scene.render.resolution_x, scene.render.resolution_y = width, width * 9 // 16
    scene.render.image_settings.file_format = "WEBP"
    scene.render.image_settings.quality = 82
    scene.render.filepath = output


def main(model, surroundings, output, width="1600", samples="192"):
    bpy.ops.wm.read_factory_settings(use_empty=True)
    bpy.ops.import_scene.gltf(filepath=model)
    materials = {name: make_material(name, **settings) for name, settings in SURFACES.items()}
    for source in bpy.data.objects:
        if source.type == "MESH":
            for slot in source.material_slots:
                slot.material = materials[slot.material.name]
    bpy.data.objects["Ground"].location.z -= 0.02

    with open(surroundings, encoding="utf-8") as file:
        area = json.load(file)
    far = 6000
    flat_areas("land", [[(-far, -far), (far, -far), (far, far), (-far, far)]], -0.3, materials["land"])
    flat_areas("greens", area["greens"], -0.24, materials["green"])
    flat_areas("parkings", area["parkings"], -0.18, materials["road"])
    roads(area["roads"], -0.12, materials["road"])
    buildings(area["buildings"], materials["wall"], materials["tiles"], materials["glass"])
    paints = [make_material(f"paint-{color}", color, 0.25) for color in CAR_COLORS]
    cars(area["roads"], paints, materials["glass"])
    trees(area["trees"], area["greens"], materials["leaves"])

    light_and_camera(bpy.context.scene)
    configure(bpy.context.scene, output, int(width), int(samples))
    bpy.ops.render.render(write_still=True)


main(*sys.argv[sys.argv.index("--") + 1 :])
