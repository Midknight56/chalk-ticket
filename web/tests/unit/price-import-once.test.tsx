// R-35 (spec 4164: "Resume price import twice; save rows twice. Each selected row added once."). Saving a price
// review again (S13 opened again on the same rows, or a second tap while the first save runs) adds no row twice: a kept
// row already in the price list is skipped. The Android twin is PriceImportOnceTest.
import { describe, expect, it } from 'vitest';
import { fireEvent, screen } from '@testing-library/preact';
import { act } from 'preact/test-utils';
import { boot } from './helpers';
import { t } from '../../src/strings';

const found = () => ({
  rows: Array.from({ length: 3 }, (_, i) => ({ id: `01JCAND${String(i).padStart(19, '0')}`, label: `Hem ${i}`, garment: 'trousers' as const, part: 'leg_hem' as const, op: 'shorten' as const, priceMinor: 1500 + i, quote: `Hem ${i} $15`, pins: [] })),
  dropped: 0, failedBlocks: 0, waiting: false,
});
const hooks = (take: () => ReturnType<typeof found> | null) => ({ startRead() {}, async queueRead() {}, progress: () => null, stop() {}, download() {}, takeFoundPrices: take }) as never;
const labels = (rows: { label: string }[]) => rows.map((r) => r.label).sort();

describe('R-35 a price review saved again adds no row twice', { timeout: 20_000 }, () => {
  it('the same rows saved on two visits to S13 are in the list once', async () => {
    const b = await boot('/');
    b.app.ai.value = hooks(() => found()); // a resumed import hands the same rows over again
    for (let visit = 0; visit < 2; visit++) {
      await act(async () => { b.app.go(visit ? '/queue' : '/settings'); });
      await act(async () => { b.app.go('/prices'); });
      await act(async () => { fireEvent.click(screen.getByRole('button', { name: t('s13.saveRows') })); await new Promise((r) => setTimeout(r, 20)); });
    }
    expect(labels(b.repo.priceRows())).toEqual(['Hem 0', 'Hem 1', 'Hem 2']);
  });

  it('a second tap while the first save runs adds nothing more', async () => {
    const b = await boot('/');
    let take: ReturnType<typeof found> | null = found();
    b.app.ai.value = hooks(() => { const f = take; take = null; return f; });
    await act(async () => { b.app.go('/prices'); });
    const save = screen.getByRole('button', { name: t('s13.saveRows') });
    await act(async () => { fireEvent.click(save); fireEvent.click(save); await new Promise((r) => setTimeout(r, 20)); });
    expect(labels(b.repo.priceRows())).toEqual(['Hem 0', 'Hem 1', 'Hem 2']);
  });
});
