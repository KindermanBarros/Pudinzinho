import { createDecipheriv } from 'node:crypto';
import { execFileSync } from 'node:child_process';
import { readFileSync, writeFileSync } from 'node:fs';
import { gunzipSync } from 'node:zlib';

function restore() {
  const [asset, key] = process.env.PRIVATE_BUILD_INPUT.split(':');
  const repo = process.env.GITHUB_REPOSITORY;
  if (!/^\d+$/.test(asset) || process.env.GITHUB_REF !== 'refs/heads/main' ||
      !['push', 'workflow_dispatch'].includes(process.env.GITHUB_EVENT_NAME)) throw Error();
  const data = execFileSync('gh', [
    'api', 'repos/' + repo + '/releases/assets/' + asset,
    '-H', 'Accept: application/octet-stream'
  ], { maxBuffer: 96 * 1024 * 1024, stdio: ['ignore', 'pipe', 'ignore'],
       env: { PATH: process.env.PATH, HOME: process.env.HOME, GH_TOKEN: process.env.GH_TOKEN } });
  // 12-byte nonce, authenticated ciphertext, 16-byte tag. Bind to this repository.
  const cipher = createDecipheriv('aes-256-gcm', Buffer.from(key, 'base64'), data.subarray(0, 12));
  cipher.setAAD(Buffer.from(repo));
  cipher.setAuthTag(data.subarray(-16));
  const plain = Buffer.concat([cipher.update(data.subarray(12, -16)), cipher.final()]);
  const { fields, memories } = JSON.parse(gunzipSync(plain));
  if (Object.keys(fields).length !== 6) throw Error();
  const used = new Set();
  for (const file of execFileSync('git', ['ls-files', '-z'], { encoding: 'utf8' }).split('\0')) {
    if (!/\/src\/main\/.*\.(kt|xml)$/.test(file)) continue;
    const original = readFileSync(file, 'utf8');
    let text = original;
    for (const [marker, value] of Object.entries(fields)) {
      if (!value || value === marker) throw Error();
      if (text.includes(marker)) {
        used.add(marker);
        text = text.replaceAll(marker, () => value);
      }
    }
    if (text !== original) writeFileSync(file, text);
  }
  if (used.size !== 6) throw Error();
  const folder = 'app/src/main/assets/memories/';
  const files = ['catalog.json'];
  for (let i = 1; i <= 60; i++) files.push('art/' + i + '.jpg', 'musga_' + i + '.jpeg');
  for (const file of files) {
    const bytes = Buffer.from(memories[file], 'base64');
    if (!bytes.length) throw Error();
    writeFileSync(folder + file, bytes);
  }
  const cards = JSON.parse(readFileSync(folder + 'catalog.json', 'utf8'));
  if (cards.length !== 60 || cards.some(c => !c.trackUri || !c.title)) throw Error();
}

try {
  restore();
} catch {
  console.error('Private build inputs unavailable or invalid. Build stopped.');
  process.exit(1);
}
