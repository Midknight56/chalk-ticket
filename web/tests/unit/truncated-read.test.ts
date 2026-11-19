// R-39 on web (spec C: "Truncated generated JSON and nullable amount. Truncation is incomplete; null is omitted during
// adaptation. No confirmed malformed record."), as Android data/TruncatedReadTest.kt. Through the real read:
// - an answer cut off in the middle (both tries) gives no line at all, so the sentence stays for hand work;
// - an answer whose amount is null gives a line with no amount, still proposed (never confirmed), and the synced fitting
//   record leaves the amount out and fits the shared schema.
import { describe, expect, it } from 'vitest';
import { createKitConfig, createRouter, createManualSignal, createMemoryStore, newId } from '@kit/index';
import { createFakeBackend } from '@kit/testing';
import { guard } from '../../src/data/schemas';
import { FEATURES, mergeRead, readNote } from '../../src/ai/read';
import { toCloud } from '../../src/data/sync';
import { createRepo } from '../../src/data/repo';
import { createWork } from '../../src/data/work';

async function rig(note: string, answers: string[]) {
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
  const repo = await createRepo(createMemoryStore());
  const work = createWork(repo, { now: () => new Date('2026-11-19T12:00:00.000Z'), pickNumber: () => 3 });
  await work.startShop({ unit: 'cm', currency: 'USD' });
  const tk = await work.newTicket({ garment: 'trousers', label: 'Navy suit', dueDate: '2026-11-24', rush: false });
  const f0 = work.newFitting(tk, note);
  const r = await readNote(router, { note: f0.noteText, clauses: f0.review.clauses, garment: 'trousers', earlier: [], unit: 'cm', deviceReady: false, newId, consentGiven: true });
  const f = mergeRead(f0, r, '2026-11-19T12:00:00.000Z');
  await work.saveFitting(tk, f);
  return { backend, r, f: repo.fittings(tk.id).find((x) => x.id === f.id)! };
}

describe('R-39 a cut off answer and a null amount', () => {
  it('a truncated answer, twice, gives no line and confirms nothing', async () => {
    const cut = '{"lines":[{"part":"waist","op":"take_in","side":"none","amount":2,"unit":"cm","basis":"unst';
    const { backend, r, f } = await rig('Take in waist 2 cm.', [cut, cut]);
    expect(backend.calls).toHaveLength(2);
    expect(r.lines).toEqual([]);
    expect(f.lines).toEqual([]);
    expect(f.status).not.toBe('confirmed');
  });
  it('a null amount is left out, the line stays proposed, and the record fits the schema', async () => {
    const ans = JSON.stringify({ lines: [{ part: 'waist', op: 'take_in', side: 'none', amount: null, unit: 'none', basis: 'unstated', quote: 'Take in waist a little' }] });
    const { backend, r, f } = await rig('Take in waist a little.', [ans]);
    expect(backend.calls).toHaveLength(1);
    expect(r.lines).toHaveLength(1);
    const line = f.lines[0]!;
    expect(line.amount ?? null).toBeNull();
    expect(line.status).toBe('proposed');
    expect(f.status).not.toBe('confirmed');
    const rec = toCloud('fitting', f, (x) => x) as { lines: Record<string, unknown>[] };
    expect('amount' in rec.lines[0]!).toBe(false);
    const ok = guard.check('fitting.schema.json', rec);
    expect(ok.ok, JSON.stringify(ok)).toBe(true);
    // A stored record with a null amount is still refused.
    expect(guard.check('fitting.schema.json', { ...rec, lines: [{ ...rec.lines[0], amount: null }] }).ok).toBe(false);
  });
});
