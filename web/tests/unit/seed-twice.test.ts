// The layout gate seeds every route into the same browser storage, so the dev seed runs again on a shop that already
// has its price rows. A second run must not add the rows again: two copies of "Take in waist" are a price tie
// (spec 16.A5), which blocks approval and hid the "Approve with confirmation" button the gate clicks.
import { describe, expect, it } from 'vitest';
import { boot } from './helpers';
import { seed, seedPrices } from '../../src/dev/seed';

describe('dev seed run twice', { timeout: 20_000 }, () => {
  it('keeps one copy of each price row, so the approve ticket has no price tie', async () => {
    let first: Awaited<ReturnType<typeof seed>> | undefined;
    const b = await boot('/queue', async (work, repo) => { first = await seed({ work, repo }); await seedPrices({ work, repo }); });
    expect(b.app.repo.priceRows().map((r) => r.label).sort()).toEqual(['Dress hem', 'Hem, each leg', 'Take in waist']);
    const tk = b.app.repo.ticket(first!.outOfDate.id)!;
    expect(b.app.work.approvalDraft(tk).choose).toEqual({});
  });
});
