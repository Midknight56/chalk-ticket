// Spec C line 1315, as Android (data/QueueReceiptTest.kt): the earlier lines in each read prompt are `part op side
// amount unit` rows, at most 4 on a small chunk and 12 on the whole note, lines whose part words are in the chunk
// first. Cases: shared/fixtures/earlier.json.
import { describe, expect, it } from 'vitest';
import { createKitConfig, createRouter, createManualSignal, newId } from '@kit/index';
import { createFakeBackend } from '@kit/testing';
import { guard } from '../../src/data/schemas';
import { FEATURES, readNote, secondRead } from '../../src/ai/read';
import fixture from '@shared/fixtures/earlier.json';
import type { FittingRec } from '../../src/data/types';

const SIX = fixture.cases[1]!.lines;
const block = (rows: string) => `Lines from earlier fittings, for reference only. Do not repeat them:\n${rows}\nNote:`;

async function rig(device: 'available' | 'no_api') {
  const backend = createFakeBackend();
  backend.setDeviceState(device === 'available' ? 'available' : 'unavailable');
  const config = createKitConfig({
    defaults: { cloud_enabled: true, model_read_cloud: 'gemini-3.5-flash-lite', model_second_reader: 'gemini-4-hydrogen' },
    allowList: ['gemini-3.5-flash-lite', 'gemini-4-hydrogen', 'gemini-3.8-flash'],
    source: { fetchAndActivate: async () => true, getString: () => undefined, hasFetched: () => true },
  });
  await config.fetch();
  const gate = { current: () => ({ kind: device }), refresh: async () => ({ kind: device }), get: async () => ({ kind: device }), check: async () => ({ kind: device }), subscribe: () => () => {} } as never;
  const router = createRouter({ backend, config, gate, features: FEATURES, guard, signal: createManualSignal(true) });
  backend.answer(/./, [{ text: JSON.stringify({ lines: [] }), source: device === 'available' ? 'device' : 'cloud' }, { text: JSON.stringify({ lines: [] }), source: 'device' }]);
  return { backend, router };
}

describe('earlier lines in the read prompt (spec line 1315)', () => {
  it('a small chunk gets 4 rows, the chunk\'s own part first', async () => {
    const { backend, router } = await rig('available');
    await readNote(router, { note: 'Take the waistband in a little more.', clauses: [], garment: 'trousers', earlier: SIX, unit: 'cm', deviceReady: true, newId });
    expect(backend.calls[0]!.prompt).toContain(block(fixture.cases[1]!.want));
  });

  it('the whole note gets up to 12 rows', async () => {
    const { backend, router } = await rig('no_api');
    await readNote(router, { note: 'Take the waistband in a little more.', clauses: [], garment: 'trousers', earlier: SIX, unit: 'cm', deviceReady: false, newId });
    expect(backend.calls[0]!.prompt).toContain(block(SIX.map((l) => `${l.part} ${l.op} ${l.side} ${(l.nm ?? 0) / 10_000_000} cm`).join('\n')));
  });

  it('no earlier lines says none', async () => {
    const { backend, router } = await rig('no_api');
    await readNote(router, { note: 'Shorten left leg 2 cm.', clauses: [], garment: 'trousers', earlier: [], unit: 'cm', deviceReady: false, newId });
    expect(backend.calls[0]!.prompt).toContain(block('none'));
  });

  it('the second reader gets the whole note rows', async () => {
    const { backend, router } = await rig('no_api');
    const f = { noteText: 'Take the waistband in a little more.', review: { clauses: [] }, lines: [] } as unknown as FittingRec;
    await secondRead(router, { f, garment: 'trousers', earlier: SIX.slice(0, 3), unit: 'cm', firstModel: null, newId, now: '2026-11-17T16:00:00.000Z', consentGiven: true });
    expect(backend.calls[0]!.prompt).toContain(block('waist take_in none 1 cm\nseat let_out none 1 cm\nhip take_in none 1.5 cm'));
  });
});
