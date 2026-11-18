// Spec 4h: every usage count in events.json is counted on its own path. Each name needs an expectCounted check in a
// test that drives the real act (a screen, a hook or a flow), not a direct usage.count call.
import { readFileSync, readdirSync } from 'node:fs';
import { join } from 'node:path';
import { describe, expect, it } from 'vitest';

const root = join(__dirname, '..', '..', '..');
const events = JSON.parse(readFileSync(join(root, 'shared', 'rules', 'events.json'), 'utf8')) as Record<string, unknown>;
const names = Object.keys(events).filter((k) => !k.startsWith('$'));

describe('usage counts on their paths', () => {
  it('every events.json name has an expectCounted check in a unit test', () => {
    const dir = __dirname;
    const checked = new Set<string>();
    for (const f of readdirSync(dir).filter((x) => /\.test\.tsx?$/.test(x) && x !== 'events-paths.test.ts')) {
      for (const m of readFileSync(join(dir, f), 'utf8').matchAll(/expectCounted\([^,]+,\s*'(\w+)'/g)) checked.add(m[1]);
    }
    expect(names.filter((n) => !checked.has(n))).toEqual([]);
    expect([...checked].filter((n) => !names.includes(n))).toEqual([]);
  });
});
