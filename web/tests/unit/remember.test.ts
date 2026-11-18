// Spec C 16.A7 (line 3441) and R-16: a yes is bound to the exact payload and the account; a change needs a new
// preview. Only C7, the customer copy (fixed text the code builds), may remember a yes. The read (C1, C4), the
// second reading (C5) and the price list (C6) never store a standing yes.
import { describe, expect, it } from 'vitest';

async function setupWith(uid: string | null) {
  const { createFakeBackend } = await import('@kit/testing');
  const { createMemoryStore } = await import('@kit/index');
  const { createRepo } = await import('../../src/data/repo');
  const { createWork } = await import('../../src/data/work');
  const { makeApp } = await import('../../src/app/app');
  const { startAi } = await import('../../src/ai/setup');
  localStorage.clear();
  const repo = await createRepo(createMemoryStore());
  const work = createWork(repo, { now: () => new Date('2026-11-17T16:00:00.000Z'), pickNumber: () => 3 });
  await work.startShop({ unit: 'cm', currency: 'USD' });
  const app = makeApp(repo, work, { online: true });
  return startAi(app, { backend: createFakeBackend(), account: () => uid });
}

const payload = (feature: string) => ({ feature, kind: 'text' as const, text: 'Shorten left leg 2 cm.', attachments: [], bytes: 22, modelName: null });

describe('per feature yes (16.A7, R-16)', () => {
  it('only the customer copy may remember a yes', async () => {
    const s = await setupWith('shop-a');
    for (const f of ['c1_read', 'c4_read_whole', 'c5_second', 'c6_prices']) expect(s.preview.canRemember(f), f).toBe(false);
    expect(s.preview.canRemember('c7_copy')).toBe(true);
  });

  it('do not ask again on a read stores nothing', async () => {
    const s = await setupWith('shop-a');
    await s.preview.setDontAsk('c1_read', true);
    expect(s.preview.dontAsk('c1_read')).toBe(false);
  });

  it('the receipt holds the signed in account, so another account is asked again', async () => {
    const a = await (await setupWith('shop-a')).preview.receipt(payload('c1_read') as never);
    const b = await (await setupWith('shop-b')).preview.receipt(payload('c1_read') as never);
    expect(a).not.toBe(b);
  });
});
