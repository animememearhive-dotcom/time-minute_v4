// Copies web/ to dist/ and stamps the service-worker cache version.
import { cpSync, rmSync, readFileSync, writeFileSync } from 'node:fs';
import { join, dirname } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = join(dirname(fileURLToPath(import.meta.url)), '..');
const dist = join(root, 'dist');
rmSync(dist, { recursive: true, force: true });
cpSync(join(root, 'web'), dist, { recursive: true });

const version = (process.env.GITHUB_SHA || String(Date.now())).slice(0, 12);
const swPath = join(dist, 'sw.js');
writeFileSync(swPath, readFileSync(swPath, 'utf8').replace("'dayleft-__VERSION__'", "'dayleft-" + version + "'"));
writeFileSync(join(dist, '.nojekyll'), '');
console.log('Built dist/ — version', version);
