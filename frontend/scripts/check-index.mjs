// Fails when the built index.html holds code of its own: a script without a file, an "on..." handler or a
// "javascript:" address. The content policy of the web server blocks all three (NFR9.5).
//
//   node frontend/scripts/check-index.mjs [path of index.html]
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';

const BUILT = fileURLToPath(
  new URL('../dist/skyroute-frontend/browser/index.html', import.meta.url),
);

function codeInside(html) {
  const found = [];
  const scripts = [...html.matchAll(/<script\b([^>]*)>([\s\S]*?)<\/script\s*>/gi)];
  if (scripts.length === 0) {
    found.push('no script at all: this is not the page of the application');
  }
  for (const [tag, attributes, body] of scripts) {
    if (!/\ssrc\s*=/i.test(attributes) || body.trim() !== '') {
      found.push(`a script written inside the page: ${tag.slice(0, 80)}`);
    }
  }
  for (const [tag] of html.matchAll(/<[a-z][^>]*>/gi)) {
    if (/\son[a-z]+\s*=/i.test(tag)) {
      found.push(`a handler: ${tag.slice(0, 80)}`);
    }
    if (/=\s*["']?\s*javascript:/i.test(tag)) {
      found.push(`a javascript: address: ${tag.slice(0, 80)}`);
    }
  }
  return found;
}

const file = process.argv[2] ?? BUILT;
let html;
try {
  html = readFileSync(file, 'utf8');
} catch (error) {
  console.error(`FAIL  ${file} cannot be read. Run "npm run build" first. (${error.code})`);
  process.exit(1);
}
const found = codeInside(html);
if (found.length > 0) {
  console.error(`FAIL  ${file} holds code the content policy blocks:`);
  found.forEach((text) => console.error(`      ${text}`));
  process.exit(1);
}
console.log('PASS  index.html holds no script, handler or javascript: address of its own');
