// R-48 on web (spec C: "Expected fallback writes an error log. Test requires the expected source and recovery. It does
// not fail solely for the known fallback log."), as Android data/ExpectedFallbackLogTest.kt. The app's error log is
// runTrace (src/app/runTrace.ts). A broken model answer is a known fallback: the read logs it ("bad_output ...") and
// asks once more (spec 5c). This test:
// - names each known fallback log by its source and the recovery that must follow it (KNOWN);
// - passes with that log present when the recovery happened (the second ask made the line);
// - fails on any log line no known source explains (console errors and warnings too), and on a known log with no recovery.
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { createKitConfig, createRouter, createManualSignal, newId } from '@kit/index';
import { createFakeBackend } from '@kit/testing';
import { guard } from '../../src/data/schemas';
import { FEATURES, readNote } from '../../src/ai/read';
import { runTrace } from '../../src/app/runTrace';

const KNOWN = [
  { source: 'src/ai/read.ts readNote: a broken model answer', pattern: /^bad_output source=\S+ model=\S+ feature=c[14]_read(_whole)?$/, recovery: 'the read asks once more and keeps the second answer' },
];
const NOTE = 'Take in waist 2 cm.';
const GOOD = { part: 'waist', op: 'take_in', side: 'none', amount: 2, unit: 'cm', basis: 'unstated', quote: 'Take in waist 2 cm' };

let log: string[] = [];
let consoleLines: string[] = [];
beforeEach(() => {
  log = []; consoleLines = [];
  runTrace.sink = (l) => { log.push(l); };
  for (const k of ['error', 'warn'] as const) vi.spyOn(console, k).mockImplementation((...a: unknown[]) => { consoleLines.push(a.join(' ')); });
});
afterEach(() => { runTrace.sink = null; vi.restoreAllMocks(); });

async function read(answers: string[]) {
  const backend = createFakeBackend();
  backend.setDeviceState('unavailable');
  const config = createKitConfig({
    defaults: { cloud_enabled: true, model_read_cloud: 'gemini-3.5-flash-lite' },
    allowList: ['gemini-3.5-flash-lite'],
    source: { fetchAndActivate: async () => true, getString: () => undefined, hasFetched: () => true },
  });
  await config.fetch();
  const kind = 'no_api';
  const gate = { current: () => ({ kind }), refresh: async () => ({ kind }), get: async () => ({ kind }), check: async () => ({ kind }), subscribe: () => () => {} } as never;
  const router = createRouter({ backend, config, gate, features: FEATURES, guard, signal: createManualSignal(true) });
  backend.answer(/./, answers.map((text) => ({ text, source: 'cloud' as const })));
  const r = await readNote(router, { note: NOTE, clauses: [], garment: 'trousers', earlier: [], unit: 'cm', deviceReady: false, newId, consentGiven: true });
  return { backend, r };
}

describe('R-48 a known fallback log names its source and its recovery', () => {
  it('a broken answer is logged once as its known source, and the read recovers', async () => {
    const { backend, r } = await read(['{"lines":[{"part":"waist","op":"take_in"', JSON.stringify({ lines: [GOOD] })]);
    const unknown = [...log, ...consoleLines].filter((l) => !KNOWN.some((k) => k.pattern.test(l)));
    expect(unknown, 'every error log line has a known source').toEqual([]);
    const bad = KNOWN[0]!;
    expect(log.filter((l) => bad.pattern.test(l)), `the broken answer is logged once, from ${bad.source}`).toHaveLength(1);
    // The recovery the known log promises: asked once more, and the second answer made the line.
    expect(backend.calls, `recovery: ${bad.recovery}`).toHaveLength(2);
    expect(r.lines.map((l) => l.quote), `recovery: ${bad.recovery}`).toEqual(['Take in waist 2 cm']);
  });
  it('a clean read writes no error log', async () => {
    await read([JSON.stringify({ lines: [GOOD] })]);
    expect([...log, ...consoleLines]).toEqual([]);
  });
});
