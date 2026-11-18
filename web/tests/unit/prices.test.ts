// C6 price list import: masked text, blocks in order, grounded rows, a broken block is skipped, a 429 waits.
import { describe, expect, it, vi } from 'vitest';
import { createKitConfig, createRouter, createManualSignal } from '@kit/index';
import { createFakeBackend } from '@kit/testing';
import { guard } from '../../src/data/schemas';
import { PRICE_FEATURES, importPriceList } from '../../src/ai/prices';
import { createAiHooks } from '../../src/ai/hooks';
import { createMemoryStore } from '@kit/index';
import { createRepo } from '../../src/data/repo';
import { createWork } from '../../src/data/work';
import { makeApp } from '../../src/app/app';

let n = 0;
const newId = () => `01JD${String(++n).padStart(22, '0')}`;
const gate = { current: () => ({ kind: 'no_api' }), refresh: async () => ({ kind: 'no_api' }), get: async () => ({ kind: 'no_api' }), check: async () => ({ kind: 'no_api' }), subscribe: () => () => {} } as never;
async function rig() {
  const backend = createFakeBackend();
  backend.setDeviceState('unavailable');
  const config = createKitConfig({
    defaults: { cloud_enabled: true, model_long: 'gemini-3.8-flash' }, allowList: ['gemini-3.8-flash'],
    source: { fetchAndActivate: async () => true, getString: () => undefined, hasFetched: () => true },
  });
  await config.fetch();
  const router = createRouter({ backend, config, gate, features: PRICE_FEATURES, guard, signal: createManualSignal(true) });
  return { backend, router };
}
const rows = (r: object[]) => JSON.stringify({ rows: r });

describe('C6 price list import', () => {
  it('sends the masked text to the cloud on model_long and keeps grounded rows', async () => {
    const { backend, router } = await rig();
    backend.answer('Hem trousers', [{ text: rows([
      { label: 'Hem trousers', garment: 'trousers', part: 'leg_hem', op: 'shorten', price: 15, quote: 'Hem trousers $15' },
      { label: 'Invented', garment: 'any', part: 'any', op: 'other', price: 9, quote: 'Nothing like this 9' },
    ]), source: 'cloud' }]);
    const r = await importPriceList(router, 'Call 555 123 4567 or a@b.co\nHem trousers $15', { digits: 2, newId });
    expect(backend.calls[0].mode).toBe('ONLY_IN_CLOUD');
    expect(backend.calls[0].cloudModel).toBe('gemini-3.8-flash');
    expect(backend.calls[0].prompt).toContain('[phone]');
    expect(backend.calls[0].prompt).toContain('[email]');
    expect(backend.calls[0].prompt).not.toContain('555 123 4567');
    expect(r.rows.map((x) => x.priceMinor)).toEqual([1500]);
    expect(r).toMatchObject({ dropped: 1, failedBlocks: 0, waiting: false });
  });
  it('a block that fails twice is skipped and the next block goes on', async () => {
    const { backend, router } = await rig();
    const long = Array.from({ length: 200 }, (_, i) => `Filler service line ${i} costs ${i + 1}`).join('\n');
    backend.answer('Filler service line 0 ', Array.from({ length: 4 }, () => ({ text: 'not json', source: 'cloud' as const })));
    backend.answer('Dress hem 30', [{ text: rows([{ label: 'Dress hem', garment: 'dress', part: 'hem', op: 'shorten', price: 30, quote: 'Dress hem 30' }]), source: 'cloud' }]);
    const r = await importPriceList(router, `${long}\nDress hem 30`, { digits: 2, newId });
    expect(r.failedBlocks).toBe(1);
    expect(r.rows.map((x) => x.label)).toContain('Dress hem');
  });
  it('a quota error stops and says it waits, keeping the rows found so far', async () => {
    const { backend, router } = await rig();
    backend.answer('Hem trousers', Array.from({ length: 4 }, () => ({ error: { status: 429, message: 'quota' } })));
    const r = await importPriceList(router, 'Hem trousers $15', { digits: 2, newId });
    expect(r.waiting).toBe(true);
    expect(r.rows).toEqual([]);
  });
  it('a list saved with no signal keeps only the masked text and is read when signal returns', async () => {
    const { backend, router } = await rig();
    backend.answer('Hem trousers', [{ text: rows([{ label: 'Hem trousers', garment: 'trousers', part: 'leg_hem', op: 'shorten', price: 15, quote: 'Hem trousers $15' }]), source: 'cloud' }]);
    const repo = await createRepo(createMemoryStore());
    const work = createWork(repo, { now: () => new Date('2026-11-17T16:00:00.000Z'), pickNumber: () => 3 });
    await work.startShop({ unit: 'cm', currency: 'USD' });
    const app = makeApp(repo, work, { online: false });
    app.cloudAllowed.value = true;
    const hooks = createAiHooks(app, router, gate, { newId });
    hooks.queuePrices!('Call 555 123 4567\nHem trousers $15');
    expect(localStorage.getItem('chalk-ticket.priceQueue')).toBe('Call [phone]\nHem trousers $15');
    app.online.value = true;
    await vi.waitFor(() => expect(hooks.takeFoundPrices!()?.rows[0].priceMinor).toBe(1500));
    expect(localStorage.getItem('chalk-ticket.priceQueue')).toBeNull();
  });
});
