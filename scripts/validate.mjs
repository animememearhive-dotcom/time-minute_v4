// Checks that quotes.json is valid and that every file the shell needs exists.
import { readFileSync, existsSync } from 'node:fs';
import { join, dirname } from 'node:path';
import { fileURLToPath } from 'node:url';

const web = join(dirname(fileURLToPath(import.meta.url)), '..', 'web');
const errors = [];

try {
  const quotes = JSON.parse(readFileSync(join(web, 'quotes.json'), 'utf8'));
  if (!Array.isArray(quotes) || quotes.length === 0) errors.push('quotes.json: expected a non-empty array');
  else quotes.forEach((q, i) => {
    if (typeof q.author !== 'string' || !q.author.trim()) errors.push(`quotes.json[${i}]: "author" must be a non-empty string`);
    if (typeof q.text !== 'string' || !q.text.trim()) errors.push(`quotes.json[${i}]: "text" must be a non-empty string`);
  });
  console.log(`quotes.json: ${quotes.length} quotes`);
} catch (e) {
  errors.push('quotes.json: ' + e.message);
}

for (const f of ['index.html', 'styles.css', 'app.js', 'sw.js', 'manifest.webmanifest',
  'icons/icon.svg', 'icons/icon-192.png', 'icons/icon-512.png', 'icons/icon-maskable-512.png', 'icons/apple-touch-icon.png']) {
  if (!existsSync(join(web, f))) errors.push('missing file: web/' + f);
}
try { JSON.parse(readFileSync(join(web, 'manifest.webmanifest'), 'utf8')); } catch (e) { errors.push('manifest: ' + e.message); }

if (errors.length) { console.error(errors.join('\n')); process.exit(1); }
console.log('OK');
