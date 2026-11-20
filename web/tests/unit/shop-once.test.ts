// A shop is started once. On 20 Nov the Highwater preview ran its setup again over a saved list and made a second
// one. Chalk had the same hole: a second tab still on the first run screen wrote a new shop (new id, new date, default
// tax and name) over the saved one.
import { describe, expect, it } from 'vitest';
import { createMemoryStore } from '@kit/index';
import { createRepo } from '../../src/data/repo';
import { createWork, ShopExistsError } from '../../src/data/work';

const NOW = () => new Date('2026-11-20T14:00:00.000Z');

describe('startShop runs once', () => {
  it('a second start in the same tab is refused and the shop stays', async () => {
    const repo = await createRepo(createMemoryStore());
    const work = createWork(repo, { now: NOW });
    const first = await work.startShop({ unit: 'cm', currency: 'USD' });
    await expect(work.startShop({ unit: 'in', currency: 'CAD' })).rejects.toBeInstanceOf(ShopExistsError);
    expect(repo.shop()!.shopId).toBe(first.shopId);
    expect(repo.shop()!.unit).toBe('cm');
  });

  it('a second tab that loaded before the first saved is refused too and keeps the saved shop', async () => {
    const store = createMemoryStore();
    const tabA = await createRepo(store);
    const tabB = await createRepo(store);
    const first = await createWork(tabA, { now: NOW }).startShop({ unit: 'cm', currency: 'USD' });
    await createWork(tabA, { now: NOW }).updateShop({ shopName: 'Hem and Haw', taxPct: 13 });
    expect(tabB.shop()).toBeFalsy();
    await expect(createWork(tabB, { now: NOW }).startShop({ unit: 'in', currency: 'CAD' })).rejects.toBeInstanceOf(ShopExistsError);
    const again = await createRepo(store);
    expect(again.shop()!.shopId).toBe(first.shopId);
    expect(again.shop()!.shopName).toBe('Hem and Haw');
    expect(tabB.shop()!.shopId).toBe(first.shopId);
  });
});
