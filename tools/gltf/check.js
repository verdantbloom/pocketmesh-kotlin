// Checks GLB files with the Khronos glTF validator: node check.js <file or folder>...
import { readdirSync, readFileSync, statSync } from 'node:fs';
import { join } from 'node:path';
import validator from 'gltf-validator';

const files = process.argv.slice(2).flatMap((path) =>
  statSync(path).isDirectory() ? readdirSync(path).filter((f) => f.endsWith('.glb')).map((f) => join(path, f)) : [path],
);
let failed = files.length === 0;
if (failed) console.error('No GLB files to check.');
for (const file of files) {
  const { issues, info } = await validator.validateBytes(new Uint8Array(readFileSync(file)));
  if (issues.numErrors > 0) failed = true;
  console.log(`${file}: ${issues.numErrors} errors, ${issues.numWarnings} warnings, ${info.totalTriangleCount} triangles`);
  for (const m of issues.messages) console.log(`  ${m.code} ${m.pointer ?? ''}: ${m.message}`);
}
process.exitCode = failed ? 1 : 0;
