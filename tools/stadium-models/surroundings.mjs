import { writeFile } from 'node:fs/promises';
import { stadiums } from './build.mjs';

const OVERPASS = process.env.OVERPASS ?? 'https://overpass-api.de/api/interpreter';
const RADIUS = 650;
const ROADS = 'primary|secondary|tertiary|residential|unclassified|service|pedestrian';

/** Downloads the streets, buildings and green areas around a stadium, in the axes of its model. */
async function surroundings({ latitude, longitude }) {
  const near = `(around:${RADIUS},${latitude},${longitude})`;
  const query = `[out:json][timeout:60];(
    way${near}[building];way${near}[highway~"^(${ROADS})$"];way${near}[leisure~"^(park|pitch)$"];
    way${near}[landuse~"^(grass|cemetery)$"];way${near}[amenity=parking];node${near}[natural=tree];
  );out body geom;`;
  const response = await fetch(OVERPASS, {
    method: 'POST',
    headers: { 'User-Agent': 'stadium-models' },
    body: new URLSearchParams({ data: query }),
  });
  if (!response.ok) throw new Error(`Overpass answered ${response.status}`);
  const { elements } = await response.json();

  const metres = ({ lon, lat }) => [
    (lon - longitude) * 111320 * Math.cos((latitude * Math.PI) / 180),
    (lat - latitude) * 110574,
  ];
  const pitch = elements
    .filter(({ tags }) => tags?.leisure === 'pitch' && tags.sport === 'soccer')
    .map(({ geometry }) => geometry.slice(0, 4).map(metres))
    .sort((a, b) => distanceToOrigin(a) - distanceToOrigin(b))[0];
  const centre = average(pitch);
  const [from, to] = [pitch[1], pitch[0]];
  const length = Math.hypot(to[0] - from[0], to[1] - from[1]);
  const [ux, uy] = [(to[0] - from[0]) / length, (to[1] - from[1]) / length];
  const local = (point) => {
    const [east, north] = metres(point);
    const [x, y] = [east - centre[0], north - centre[1]];
    return [x * ux + y * uy, x * uy - y * ux].map((value) => Math.round(value * 10) / 10);
  };

  const result = { buildings: [], roads: [], greens: [], parkings: [], trees: [] };
  for (const { type, tags, geometry, ...node } of elements) {
    if (type === 'node') result.trees.push(local(node));
    else if (tags.building && tags.building !== 'stadium')
      result.buildings.push(geometry.map(local));
    else if (tags.highway) result.roads.push({ kind: tags.highway, path: geometry.map(local) });
    else if (tags.amenity === 'parking') result.parkings.push(geometry.map(local));
    else if (tags.landuse || tags.leisure === 'park') result.greens.push(geometry.map(local));
  }
  return result;
}

function average(points) {
  return [0, 1].map((axis) => points.reduce((sum, point) => sum + point[axis], 0) / points.length);
}

function distanceToOrigin(points) {
  return Math.hypot(...average(points));
}

for (const { id, build } of stadiums) {
  const data = await surroundings(build().extras);
  await writeFile(
    new URL(`./stadiums/${id}-surroundings.json`, import.meta.url),
    JSON.stringify(data),
  );
  console.log(
    id,
    Object.entries(data)
      .map(([kind, items]) => `${items.length} ${kind}`)
      .join(', '),
  );
}
