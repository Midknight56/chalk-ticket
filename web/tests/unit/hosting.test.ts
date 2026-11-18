// Hosting headers: the page itself is never cached, so a redeploy reaches a returning judge at once. Hosting's
// default for "/" is max-age=3600 (read from the judges preview on 18 Nov), which showed an old build for an hour.
import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { describe, expect, it } from 'vitest';

type Header = { source: string; headers: { key: string; value: string }[] };
const hosting = JSON.parse(readFileSync(join(__dirname, '..', '..', '..', 'firebase.json'), 'utf8')).hosting as { public: string; headers: Header[] };
const cache = (source: string) => hosting.headers.find((h) => h.source === source)?.headers.find((x) => x.key === 'Cache-Control')?.value;

describe('hosting', () => {
  it('serves web/dist', () => expect(hosting.public).toBe('web/dist'));
  it('the root page and index.html are no-cache; built assets are kept a year', () => {
    expect(cache('/')).toBe('no-cache');
    expect(cache('/index.html')).toBe('no-cache');
    expect(cache('/assets/**')).toBe('public, max-age=31536000, immutable');
  });
});
