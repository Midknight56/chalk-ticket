// No screen draws a bare select: each uses the Select part, which carries the kit's down arrow.
import { readdirSync, readFileSync } from 'node:fs';
import { expect, it } from 'vitest';

it('no screen draws a bare select', () => {
  const bare = readdirSync('src/screens').filter((f) => f.endsWith('.tsx') && /<select/.test(readFileSync(`src/screens/${f}`, 'utf8')));
  expect(bare).toEqual([]);
});
