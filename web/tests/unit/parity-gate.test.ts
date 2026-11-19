// T-17 (spec 9a): the typed answers are the same in the Kotlin classes, the Swift types and the wire files.
// Runs tools/parity_gate.mjs in the normal test run: the real files pass (only the named iPhone gap), and one changed
// value in one place fails.
import { describe, expect, it } from 'vitest';
import { spawnSync } from 'node:child_process';
import { resolve } from 'node:path';

const root = resolve(process.cwd(), '..');
const run = (...args: string[]) => spawnSync(process.execPath, [resolve(root, 'tools/parity_gate.mjs'), ...args], { cwd: root, encoding: 'utf8' });

describe('T-17 parity_gate', () => {
  it('passes on the real files', () => {
    const r = run();
    expect(r.stdout).toContain('parity_gate: PASS');
    expect(r.status).toBe(0);
  });
  it('one changed value, size or field in the wire file, Kotlin or Swift fails', () => {
    const r = run('--self-test');
    expect(r.stdout).not.toContain('MISSED');
    expect(r.stdout.match(/^caught /gm)?.length).toBe(8);
    expect(r.status).toBe(0);
  });
});
