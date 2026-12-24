import { execFile } from 'node:child_process';
import { mkdtemp, readFile, rm, writeFile } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { promisify } from 'node:util';
import { gzipSync } from 'node:zlib';
import { stadiums } from './build.mjs';
import { toGlb } from './lib/glb.mjs';

const BLENDER = process.env.BLENDER ?? 'blender';
const script = fileURLToPath(new URL('./blender/refine.py', import.meta.url));
const run = promisify(execFile);

/** Runs Blender once per part of the model, in parallel, and gathers the refined surfaces. */
async function refine({ id, build, palette }) {
  const scene = build();
  const model = fileURLToPath(new URL(`./models/${id}.glb`, import.meta.url));
  const workspace = await mkdtemp(join(tmpdir(), 'stadium-'));
  try {
    const parts = await Promise.all(
      [...scene.parts.keys()].map(async (name) => {
        const output = join(workspace, `${name}.json`);
        const options = ['--background', '--python-exit-code', '1', '--python', script];
        await run(BLENDER, [...options, '--', model, name, output]);
        return [name, { surfaces: new Map(Object.entries(JSON.parse(await readFile(output)))) }];
      }),
    );
    return toGlb({ ...scene, parts: new Map(parts) }, palette);
  } finally {
    await rm(workspace, { recursive: true });
  }
}

for (const stadium of stadiums) {
  const glb = await refine(stadium);
  await writeFile(new URL(`./models/${stadium.id}-refined.glb`, import.meta.url), glb);
  const kilobytes = (bytes) => `${(bytes.length / 1000).toFixed(0)} kB`;
  console.log(`${stadium.id}-refined.glb: ${kilobytes(glb)}, ${kilobytes(gzipSync(glb))} gzipped`);
}
