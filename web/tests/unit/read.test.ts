// The model read (C1 small parts on the device, C4 whole note in the cloud): code grounds every quote,
// lines carry the stored clause ids, a quote not in the note is dropped, and the source is recorded.
import { describe, expect, it } from 'vitest';
import { createKitConfig, createRouter, createMemoryStore, createManualSignal, newId } from '@kit/index';
import { createFakeBackend } from '@kit/testing';
import { guard } from '../../src/data/schemas';
import { FEATURES, readNote, readPrompt, mergeRead, secondRead } from '../../src/ai/read';
import { createRepo } from '../../src/data/repo';
import { createWork } from '../../src/data/work';

const NOW = '2026-11-17T16:00:00.000Z';
function gateOf(state: 'available' | 'no_api') {
  return { current: () => ({ kind: state }), refresh: async () => ({ kind: state }), get: async () => ({ kind: state }), check: async () => ({ kind: state }), subscribe: () => () => {} } as never;
}
async function rig(device: 'available' | 'no_api', cloud = true) {
  const backend = createFakeBackend();
  backend.setDeviceState(device === 'available' ? 'available' : 'unavailable');
  const config = createKitConfig({
    defaults: { cloud_enabled: cloud, model_read_cloud: 'gemini-3.5-flash-lite', model_second_reader: 'gemini-4-hydrogen' },
    allowList: ['gemini-3.5-flash-lite', 'gemini-4-hydrogen', 'gemini-3.8-flash'],
    source: { fetchAndActivate: async () => true, getString: () => undefined, hasFetched: () => true },
  });
  await config.fetch();
  const router = createRouter({ backend, config, gate: gateOf(device), features: FEATURES, guard, signal: createManualSignal(true) });
  let k = 0;
  const repo = await createRepo(createMemoryStore());
  const work = createWork(repo, { now: () => new Date(NOW), pickNumber: () => (k++ * 7) % 31 });
  await work.startShop({ unit: 'cm', currency: 'USD' });
  const tk = await work.newTicket({ garment: 'trousers', label: '', dueDate: '2026-11-20', rush: false });
  const f = work.newFitting(tk, 'Take in waist 2 cm. Shorten left leg 3 cm.');
  await work.saveFitting(tk, f);
  return { backend, router, repo, work, tk, f };
}
const wire = (lines: object[]) => JSON.stringify({ lines });

describe('read', () => {
  it('fills the prompt with the garment, earlier lines and the note, and keeps a $ sign as typed', () => {
    const p = readPrompt('trousers', 'leg_hem shorten left 2 cm', 'Hem $5 extra');
    expect(p).toContain('Garment: trousers');
    expect(p).toContain('leg_hem shorten left 2 cm');
    expect(p).toContain('<<<\nHem $5 extra\n>>>');
  });

  it('with no device model, reads the whole note once in the cloud; lines carry the stored clause ids', async () => {
    const { backend, router, f } = await rig('no_api');
    backend.answer('Take in waist', [{ text: wire([
      { part: 'waist', op: 'take_in', side: 'none', amount: 2, unit: 'cm', basis: 'unstated', quote: 'Take in waist 2 cm' },
      { part: 'leg_hem', op: 'shorten', side: 'left', amount: 3, unit: 'cm', basis: 'unstated', quote: 'Shorten left leg 3 cm' },
      { part: 'hem', op: 'shorten', side: 'none', unit: 'none', basis: 'unstated', quote: 'not in the note at all' },
    ]), source: 'cloud' }]);
    const r = await readNote(router, { note: f.noteText, clauses: f.review.clauses, garment: 'trousers', earlier: [], unit: 'cm', deviceReady: false, newId });
    // The made up quote gets one repair turn (spec 5d); the fake has no second answer, so the first answer stands.
    expect(backend.calls).toHaveLength(2);
    expect(backend.calls[0].mode).toBe('ONLY_IN_CLOUD');
    expect(r.readBy).toBe('cloud');
    expect(r.lines).toHaveLength(2);
    expect(r.dropped.map((d) => d.reason)).toEqual(['quote_not_in_note']);
    const ids = new Set(f.review.clauses.map((c) => c.id));
    for (const l of r.lines) { const s = l.sourceClauseIds ?? []; expect(s.length).toBe(1); expect(ids.has(s[0])).toBe(true); expect(s[0]).toMatch(/^[0-9A-HJKMNP-TV-Z]{26}$/); }
  });

  it('with the device model ready, reads small parts on the device and reports progress', async () => {
    const { backend, router, f } = await rig('available');
    backend.answer('Take in waist', [{ text: wire([
      { part: 'waist', op: 'take_in', side: 'none', amount: 2, unit: 'cm', basis: 'unstated', quote: 'Take in waist 2 cm' },
      { part: 'leg_hem', op: 'shorten', side: 'left', amount: 3, unit: 'cm', basis: 'unstated', quote: 'Shorten left leg 3 cm' },
    ]), source: 'device' }]);
    const seen: string[] = [];
    const r = await readNote(router, { note: f.noteText, clauses: f.review.clauses, garment: 'trousers', earlier: [], unit: 'cm', deviceReady: true, newId, onProgress: (i, n) => seen.push(`${i}/${n}`) });
    expect(backend.calls.every((c) => c.mode === 'PREFER_ON_DEVICE')).toBe(true);
    expect(seen).toEqual(['1/1']); // two short sentences make one small part (6c step 4)
    expect(r.readBy).toBe('device');
    expect(r.lines.map((l) => l.part)).toEqual(['waist', 'leg_hem']);
  });

  it('merging a read saves the lines on the draft, links clauses, and the fitting passes the store guard', async () => {
    const { backend, router, repo, work, tk, f } = await rig('no_api');
    backend.answer('Take in waist', [{ text: wire([{ part: 'waist', op: 'take_in', side: 'none', amount: 2, unit: 'cm', basis: 'unstated', quote: 'Take in waist 2 cm' }]), source: 'cloud' }]);
    const r = await readNote(router, { note: f.noteText, clauses: f.review.clauses, garment: 'trousers', earlier: [], unit: 'cm', deviceReady: false, newId });
    await work.saveFitting(tk, mergeRead(f, r, NOW));
    const saved = repo.fittings(tk.id)[0];
    expect(saved.readBy).toBe('cloud');
    expect(saved.lines).toHaveLength(1);
    expect(saved.review.clauses.find((c) => c.lineIds.includes(saved.lines[0].id))).toBeTruthy();
  });
});

describe('second reader (C5)', () => {
  async function confirmed() {
    const r = await rig('no_api');
    const c0 = r.f.review.clauses;
    let f = r.work.putLine(r.f, { part: 'waist', op: 'take_in', side: 'none', amount: 2, unit: 'cm', basis: 'unstated', quoteStart: c0[0].start, quoteEnd: c0[0].end - 1 });
    f = r.work.putLine(f, { part: 'leg_hem', op: 'shorten', side: 'left', amount: 3, unit: 'cm', basis: 'unstated', quoteStart: c0[1].start, quoteEnd: c0[1].end - 1 });
    await r.work.confirm(r.tk, f);
    return { ...r, f: r.repo.fittings(r.tk.id)[0] };
  }
  it('agrees when the cloud reads the same lines, on the second chain model', async () => {
    const { backend, router, f } = await confirmed();
    backend.answer('Take in waist', [{ text: wire([
      { part: 'waist', op: 'take_in', side: 'none', amount: 2, unit: 'cm', basis: 'unstated', quote: 'Take in waist 2 cm' },
      { part: 'leg_hem', op: 'shorten', side: 'left', amount: 3, unit: 'cm', basis: 'unstated', quote: 'Shorten left leg 3 cm' },
    ]), source: 'cloud' }]);
    const sr = await secondRead(router, { f, garment: 'trousers', earlier: [], unit: 'cm', firstModel: null, newId, now: NOW });
    expect(backend.calls[0].mode).toBe('ONLY_IN_CLOUD');
    expect(backend.calls[0].cloudModel).toBe('gemini-4-hydrogen');
    expect(sr).toMatchObject({ status: 'agreed', model: 'gemini-4-hydrogen', diffs: [] });
    expect(guard.check('fitting.schema.json', { ...f, secondReader: sr }).ok).toBe(true);
  });
  it('differs when an amount does not match, with a diff the schema takes', async () => {
    const { backend, router, f } = await confirmed();
    backend.answer('Take in waist', [{ text: wire([
      { part: 'waist', op: 'take_in', side: 'none', amount: 2, unit: 'cm', basis: 'unstated', quote: 'Take in waist 2 cm' },
    ]), source: 'cloud' }]);
    const sr = await secondRead(router, { f, garment: 'trousers', earlier: [], unit: 'cm', firstModel: null, newId, now: NOW });
    expect(sr.status).toBe('differs');
    expect(sr.diffs.length).toBeGreaterThan(0);
    expect(guard.check('fitting.schema.json', { ...f, secondReader: sr }).ok).toBe(true);
  });
  it('a quota error leaves it waiting; a broken answer twice is failed', async () => {
    const { backend, router, f } = await confirmed();
    backend.answer('Take in waist', [{ error: { status: 429, message: 'quota' } }, { error: { status: 429, message: 'quota' } }, { error: { status: 429, message: 'quota' } }]);
    expect((await secondRead(router, { f, garment: 'trousers', earlier: [], unit: 'cm', firstModel: null, newId, now: NOW })).status).toBe('waiting');
    const fresh = await confirmed();
    const broken = Array.from({ length: 6 }, () => ({ text: 'not json', source: 'cloud' as const }));
    fresh.backend.answer('Take in waist', broken);
    expect((await secondRead(fresh.router, { f: fresh.f, garment: 'trousers', earlier: [], unit: 'cm', firstModel: null, newId, now: NOW })).status).toBe('failed');
  });
});
