// Spec 16.A5 and 16.A15 S13: a price list holds at most 2000 rows. Saving past that shows "This price list has 2000
// rows. Remove a row or keep this import as a file." and keeps the draft. A shop currency change asks "Start a price
// list in {currency}?" first; old rows keep their currency and are never used to price the new currency.
import { describe, expect, it } from 'vitest';
import { fireEvent, screen } from '@testing-library/preact';
import { act } from 'preact/test-utils';
import { boot } from './helpers';
import { t } from '../../src/strings';
import limits from '@shared/rules/limits.json';
import type { Repo } from '../../src/data/repo';
import type { PriceRow } from '../../src/data/types';

async function fill(repo: Repo, n: number, currency = 'USD') {
  for (let i = 0; i < n; i++) {
    const id = `01JPRICE${String(i).padStart(18, '0')}`;
    await repo.savePriceRow({ schemaVersion: 1, id, label: `Row ${i}`, garment: 'skirt', part: 'waist', op: 'take_in', priceMinor: 100 + i,
      currency, chargeScope: 'whole_garment', origin: 'manual', createdAt: '2026-11-17T16:00:00.000Z', updatedAt: '2026-11-17T16:00:00.000Z' } as PriceRow);
  }
}

const found = (n: number) => ({
  rows: Array.from({ length: n }, (_, i) => ({ id: `01JCAND${String(i).padStart(19, '0')}`, label: `New ${i}`, garment: 'trousers' as const, part: 'leg_hem' as const, op: 'shorten' as const, priceMinor: 1500, quote: `Hem ${i}`, pins: [] })),
  dropped: 0, failedBlocks: 0, waiting: false,
});
const press = async (name: string) => act(async () => { fireEvent.click(screen.getByRole('button', { name })); await new Promise((r) => setTimeout(r, 20)); });

describe('the price list cap (S13)', { timeout: 20_000 }, () => {
  it('is 2000 rows', () => expect(limits.priceRowsMax).toBe(2000));

  it('a saved import that would pass 2000 rows saves nothing, says so and keeps the draft', async () => {
    const b = await boot('/', (_w, repo) => fill(repo, 1999));
    let take = found(2) as ReturnType<typeof found> | null;
    b.app.ai.value = { startRead() {}, async queueRead() {}, progress: () => null, stop() {}, download() {}, takeFoundPrices: () => { const f = take; take = null; return f; } } as never;
    await act(async () => { b.app.go('/prices'); });
    await press(t('s13.saveRows'));
    expect(b.repo.priceRows()).toHaveLength(1999);
    expect(screen.getByText(t('s13.cap'))).toBeTruthy();
    expect(screen.getAllByTestId('import-row')).toHaveLength(2);
    expect(screen.getByRole('button', { name: t('s13.keepFile') })).toBeTruthy();
  });

  it('an import that fits saves', async () => {
    const b = await boot('/', (_w, repo) => fill(repo, 1999));
    let take = found(1) as ReturnType<typeof found> | null;
    b.app.ai.value = { startRead() {}, async queueRead() {}, progress: () => null, stop() {}, download() {}, takeFoundPrices: () => { const f = take; take = null; return f; } } as never;
    await act(async () => { b.app.go('/prices'); });
    await press(t('s13.saveRows'));
    expect(b.repo.priceRows()).toHaveLength(2000);
    expect(screen.queryByText(t('s13.cap'))).toBeNull();
  });

  it('Add price at 2000 rows says so and saves nothing', async () => {
    const b = await boot('/', (_w, repo) => fill(repo, 2000));
    await act(async () => { b.app.go('/prices'); });
    await press(t('s13.add'));
    expect(b.repo.priceRows()).toHaveLength(2000);
    expect(screen.getByText(t('s13.cap'))).toBeTruthy();
  });
});

describe('a shop currency change (16.A5)', () => {
  const pick = async (c: string) => act(async () => { fireEvent.change(screen.getByLabelText(t('s15.currency')), { target: { value: c } }); });

  it('asks first; No keeps the currency', async () => {
    const b = await boot('/settings');
    await pick('EUR');
    expect(screen.getByText(t('s13.newCurrency', { currency: 'EUR' }))).toBeTruthy();
    expect(b.repo.shop()?.currency).toBe('USD');
    await press(t('common.no'));
    expect(b.repo.shop()?.currency).toBe('USD');
  });

  it('Yes changes it; old rows keep their currency and never price the new one', async () => {
    let tid = '';
    const b = await boot('/settings', async (work, repo) => {
      const tk = await work.newTicket({ garment: 'trousers', label: 'Navy suit', dueDate: '2026-11-24', rush: false });
      let f = work.newFitting(tk, 'Shorten left leg 2 cm.');
      const c = f.review.clauses[0]!;
      f = work.putLine(f, { part: 'leg_hem', op: 'shorten', side: 'left', amount: 2, unit: 'cm', basis: 'total', quoteStart: c.start, quoteEnd: c.end });
      await work.confirm(tk, f);
      await work.savePrice({ label: 'Hem', garment: 'trousers', part: 'leg_hem', op: 'shorten', priceMinor: 1500, chargeScope: 'whole_garment' });
      tid = tk.id;
      expect(work.approvalDraft(repo.ticket(tk.id)!).totals.subtotalMinor).toBe(1500);
    });
    await pick('EUR');
    await press(t('common.yes'));
    expect(b.repo.shop()?.currency).toBe('EUR');
    expect(b.repo.priceRows()[0]!.currency).toBe('USD');
    expect(b.work.approvalDraft(b.repo.ticket(tid)!).totals.subtotalMinor).toBe(0);
  });
});
