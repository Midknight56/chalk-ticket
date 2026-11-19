// Spec 5c and 5d (call C4, T-31), as Android (ui/AndroidPathBadTest.kt, data/ReadRepairTest.kt): a quote not in the
// note gets one repair turn (the C1 prompt, a blank line, then prompts/repair.txt), and lines that still fail are
// dropped; an answer that is not JSON is asked once more, then the chunk keeps no line so R6 boxes its sentences.
import { describe, expect, it } from 'vitest';
import { createKitConfig, createRouter, createManualSignal, newId } from '@kit/index';
import { createFakeBackend } from '@kit/testing';
import { guard } from '../../src/data/schemas';
import { FEATURES, readNote } from '../../src/ai/read';
import { repairShown } from '../../src/ai/sheet';

const NOTE = 'Shorten left leg 2 cm.';
const BAD = { part: 'sleeve_hem', op: 'shorten', side: 'both', amount: 3, unit: 'cm', basis: 'unstated', quote: 'Shorten both sleeves 3 cm' };
const GOOD = { part: 'leg_hem', op: 'shorten', side: 'left', amount: 2, unit: 'cm', basis: 'unstated', quote: 'Shorten left leg 2 cm' };
const REPAIR = '1 of your lines failed a check. These quotes are not in the note:\n- "Shorten both sleeves 3 cm"\n'
  + 'Answer again with every line. Copy each quote letter for letter from the note. If the words are not in the note, leave that line out.';

async function rig(answers: string[]) {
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
  const read = () => readNote(router, { note: NOTE, clauses: [], garment: 'trousers', earlier: [], unit: 'cm', deviceReady: false, newId, consentGiven: true });
  return { backend, read };
}

describe('the repair turn (spec 5d, C4)', () => {
  it('a quote not in the note is sent back once with the read prompt, then dropped when it still fails', async () => {
    const { backend, read } = await rig([JSON.stringify({ lines: [BAD] }), JSON.stringify({ lines: [BAD] })]);
    const r = await read();
    expect(backend.calls).toHaveLength(2);
    expect(backend.calls[1]!.prompt).toBe(`${backend.calls[0]!.prompt}\n\n${REPAIR}`);
    // Only what the sheet showed (the read prompt and the repair template) plus the model's own quote goes up.
    expect(backend.calls[1]!.prompt).toBe(`${backend.calls[0]!.prompt}\n\n${repairShown('c4_read_whole')!.replace('{N}', '1').replace('{LIST}', '- "Shorten both sleeves 3 cm"')}`);
    expect(r.lines).toHaveLength(0);
    expect(r.dropped.map((d) => d.quote)).toEqual(['Shorten both sleeves 3 cm']);
  });
  it('the repaired answer replaces the first one', async () => {
    const { backend, read } = await rig([JSON.stringify({ lines: [BAD] }), JSON.stringify({ lines: [GOOD] })]);
    const r = await read();
    expect(backend.calls).toHaveLength(2);
    expect(r.lines.map((l) => l.quote)).toEqual(['Shorten left leg 2 cm']);
    expect(r.dropped).toHaveLength(0);
  });
  it('a clean answer asks for no repair', async () => {
    const { backend, read } = await rig([JSON.stringify({ lines: [GOOD] })]);
    await read();
    expect(backend.calls).toHaveLength(1);
  });
});

describe('an answer that is not JSON (spec 5c)', () => {
  it('is asked once more, then the read ends with no line for that chunk instead of failing', async () => {
    const { backend, read } = await rig(['this is not json', 'still not json']);
    const r = await read();
    expect(backend.calls).toHaveLength(2);
    expect(r.lines).toHaveLength(0);
    expect(r.readBy).toBe('cloud');
  });
  it('a good second answer is used', async () => {
    const { backend, read } = await rig(['this is not json', JSON.stringify({ lines: [GOOD] })]);
    const r = await read();
    expect(backend.calls).toHaveLength(2);
    expect(r.lines.map((l) => l.quote)).toEqual(['Shorten left leg 2 cm']);
  });
});

describe('a refusal (spec line 3815)', () => {
  it('a blocked answer is not asked again and gets no repair: the read fails and the tailor writes the lines', async () => {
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
    backend.answer(/./, [{ error: { code: 'response-error', message: 'AI: Response error: Candidate was blocked due to SAFETY (AI/response-error)' } }, { text: JSON.stringify({ lines: [GOOD] }), source: 'cloud' }]);
    await expect(readNote(router, { note: NOTE, clauses: [], garment: 'trousers', earlier: [], unit: 'cm', deviceReady: false, newId, consentGiven: true })).rejects.toMatchObject({ kind: 'guardrail' });
    expect(backend.calls).toHaveLength(1);
  });
});
