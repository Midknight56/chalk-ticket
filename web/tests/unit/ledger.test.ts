// S14 ledger: each model call the router records lands in the right feature row, with the last calls and bytes up.
import { describe, expect, it, vi } from 'vitest';
import { createLedger, createMemoryLedgerStore } from '@kit/index';
import { ledgerViewOf } from '../../src/ai/ledger';
import { screen } from '@testing-library/preact';
import { t } from '../../src/strings';
import { boot } from './helpers';

describe('ledger view', () => {
  it('counts answers by feature and side, adds the waiting work, and lists the last calls', async () => {
    let t = Date.parse('2026-11-17T16:00:00.000Z');
    const ledger = createLedger({ store: createMemoryLedgerStore(), now: () => (t += 1000) });
    await ledger.record({ feature: 'c1_read', source: 'device', ok: true, modelName: null, ms: 900, bytesUp: 0 });
    await ledger.record({ feature: 'c4_read_whole', source: 'cloud', ok: true, modelName: 'gemini-3.5-flash-lite', ms: 2100, bytesUp: 1467 });
    await ledger.record({ feature: 'c5_second', source: 'cloud', ok: true, modelName: 'gemini-4-hydrogen', ms: 29500, bytesUp: 1500 });
    await ledger.record({ feature: 'c6_prices', source: 'cloud', ok: false, failure: 'rate_limited', modelName: null, ms: 0, bytesUp: 0 });
    await ledger.record({ feature: 'c7_copy', source: 'device', ok: true, modelName: null, ms: 700, bytesUp: 0 });
    const v = await ledgerViewOf(ledger, { read: 2, second: 1, prices: 1, copy: 0 });
    const row = (f: string) => v.rows.find((r) => r.feature === f)!;
    expect(row('read')).toMatchObject({ device: 1, cloud: 1, waiting: 2 });
    expect(row('second')).toMatchObject({ device: 0, cloud: 1, waiting: 1 });
    expect(row('prices')).toMatchObject({ device: 0, cloud: 0, waiting: 1 });
    expect(row('copy')).toMatchObject({ device: 1, cloud: 0 });
    expect(v.bytesUp).toBe(2967);
    expect(v.last[0]).toMatchObject({ feature: 'copy', source: 'device', ms: 700 });
    expect(v.last.find((c) => c.feature === 'second')?.model).toBe('gemini-4-hydrogen');
    expect(v.last.some((c) => c.feature === 'prices')).toBe(false);
  });
});

describe('ledger in the app', () => {
  it('shows the cloud model name beside its translated feature label', async () => {
    const { ledgerView } = await import('../../src/screens/S14Ledger');
    const previous = ledgerView.value;
    ledgerView.value = {
      rows: [{ feature: 'second', device: 0, cloud: 1, waiting: 0 }],
      last: [{ at: '2026-11-17T16:00:00.000Z', feature: 'second', source: 'cloud', model: 'gemini-3.5-flash-lite', ms: 2100 }],
      bytesUp: 0,
    };
    try {
      await boot('/ledger');
      const call = screen.getByText('gemini-3.5-flash-lite').closest('p');
      expect(call?.textContent).toContain(t('s14.f.second'));
    } finally {
      ledgerView.value = previous;
    }
  });

  it('a model call through the app moves the S14 numbers', async () => {
    const { createFakeBackend } = await import('@kit/testing');
    const { createMemoryStore } = await import('@kit/index');
    const { createRepo } = await import('../../src/data/repo');
    const { createWork } = await import('../../src/data/work');
    const { makeApp } = await import('../../src/app/app');
    const { startAi } = await import('../../src/ai/setup');
    const { ledgerView } = await import('../../src/screens/S14Ledger');
    localStorage.clear();
    const repo = await createRepo(createMemoryStore());
    const work = createWork(repo, { now: () => new Date('2026-11-17T16:00:00.000Z'), pickNumber: () => 3 });
    await work.startShop({ unit: 'cm', currency: 'USD' });
    const app = makeApp(repo, work, { online: true });
    const backend = createFakeBackend();
    backend.setDeviceState('unavailable');
    backend.answer('Hem trousers', [{ text: JSON.stringify({ rows: [{ label: 'Hem trousers', garment: 'trousers', part: 'leg_hem', op: 'shorten', price: 15, quote: 'Hem trousers $15' }] }), source: 'cloud' }]);
    const setup = startAi(app, { backend, source: { fetchAndActivate: async () => true, getString: (k: string) => (k === 'cloud_enabled' ? 'true' : undefined), hasFetched: () => true }, languageModel: undefined });
    await vi.waitFor(() => expect(app.cloudAllowed.value).toBe(true));
    app.consent.subscribe((c) => c?.answer('send'));
    const r = await setup.hooks.readPrices!('Hem trousers $15');
    expect(r.rows).toHaveLength(1);
    await vi.waitFor(() => expect(ledgerView.value.rows.find((x) => x.feature === 'prices')!.cloud).toBe(1));
  });
});
