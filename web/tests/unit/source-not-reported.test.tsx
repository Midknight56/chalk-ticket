// R40 parity (CH-IOS-GAPS 27.1): an answer whose SDK reply names no side (the kit says cloud with sourceReported false)
// keeps that fact. Its lines carry origin "unknown", the fitting reads readBy "unknown", and the chip says "Source not
// reported", never "In the cloud" or "On this device". Rows saved before this change (device, cloud) still read as they
// were: the new value is added to the enums, so no old row changes.
import { describe, expect, it } from 'vitest';
import { render, screen } from '@testing-library/preact';
import { createKitConfig, createRouter, createManualSignal, newId } from '@kit/index';
import { createFakeBackend } from '@kit/testing';
import { guard } from '../../src/data/schemas';
import { FEATURES, mergeRead, readNote } from '../../src/ai/read';
import { SourceChip } from '../../src/ui/parts';
import { t } from '../../src/strings';
import en from '@shared/rules/strings.en.json';
import es from '@shared/rules/strings.es.json';
import fr from '@shared/rules/strings.fr.json';

const NOTE = 'Take in waist 2 cm.';
const LINE = { part: 'waist', op: 'take_in', side: 'none', amount: 2, unit: 'cm', basis: 'unstated', quote: 'Take in waist 2 cm' };

async function read(step: { sourceReported?: false; source?: 'device' | 'cloud' }) {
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
  backend.answer(/./, [{ text: JSON.stringify({ lines: [LINE] }), source: step.source ?? 'cloud', ...(step.sourceReported === false ? { sourceReported: false as const } : {}) }]);
  return readNote(router, { note: NOTE, clauses: [], garment: 'trousers', earlier: [], unit: 'cm', deviceReady: false, newId, consentGiven: true });
}

describe('Source not reported (R40)', () => {
  it('an answer with no reported side makes unknown lines and readBy unknown', async () => {
    const r = await read({ sourceReported: false });
    expect(r.lines.map((l) => l.origin)).toEqual(['unknown']);
    expect(r.readBy).toBe('unknown');
  });
  it('a reported cloud answer still says cloud', async () => {
    const r = await read({ source: 'cloud' });
    expect(r.lines.map((l) => l.origin)).toEqual(['cloud']);
    expect(r.readBy).toBe('cloud');
  });
  it('the merged fitting fits the schema, and an old fitting with cloud lines still does', async () => {
    const r = await read({ sourceReported: false });
    const f0 = { schemaVersion: 1, id: newId(), seq: 1, noteText: NOTE, readBy: 'none', status: 'draft', lines: [], remarks: [], dropped: [], removedKeys: [], asymOk: [],
      secondReader: { status: 'off', diffs: [] }, review: { noteDigest: '0'.repeat(64), clauses: [] }, createdOn: 'web', createdAt: '2026-11-19T12:00:00.000Z', updatedAt: '2026-11-19T12:00:00.000Z' } as never;
    const f = mergeRead(f0, r, '2026-11-19T12:00:00.000Z');
    expect(f.readBy).toBe('unknown');
    expect(guard.check('fitting.schema.json', f)).toMatchObject({ ok: true });
    const old = mergeRead(f0, await read({ source: 'cloud' }), '2026-11-19T12:00:00.000Z');
    expect(guard.check('fitting.schema.json', old)).toMatchObject({ ok: true });
    expect(old.lines[0]!.origin).toBe('cloud');
  });
  it('the chip says Source not reported, in en, es and fr', () => {
    render(<SourceChip by="unknown" />);
    expect(screen.getByText('Source not reported')).toBeTruthy();
    expect(screen.queryByText(t('chip.source.cloud'))).toBeNull();
    expect(screen.queryByText(t('chip.source.device'))).toBeNull();
    for (const s of [en, es, fr] as Record<string, unknown>[]) expect(typeof s['chip.source.unknown']).toBe('string');
  });
});
