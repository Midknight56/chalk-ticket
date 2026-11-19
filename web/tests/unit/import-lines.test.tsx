// 16.A6 on S13: the review shows every nonempty line of the pasted list, and a row whose price needs a pick starts
// with Keep off.
import { describe, expect, it } from 'vitest';
import { fireEvent, screen, waitFor, within } from '@testing-library/preact';
import { boot } from './helpers';

const FOUND = {
  rows: [
    { id: '01JD0000000000000000000001', label: 'Hem trousers', garment: 'trousers', part: 'leg_hem', op: 'shorten', priceMinor: 1500, quote: 'Hem trousers $15', pins: [] },
    { id: '01JD0000000000000000000002', label: 'Take in waist', garment: 'any', part: 'waist', op: 'take_in', priceMinor: 2000, quote: 'Take in waist 20', pins: ['check'] },
  ],
  dropped: 0, failedBlocks: 0, waiting: false,
  lines: [
    { line: 'Alterations', kind: 'heading' },
    { line: 'Hem trousers $15', kind: 'row', rowIds: ['01JD0000000000000000000001'] },
    { line: 'Take in waist 20', kind: 'row', rowIds: ['01JD0000000000000000000002'] },
    { line: 'Open 9 to 5', kind: 'notImported' },
  ],
};

describe('16.A6 S13 import review lines', () => {
  it('shows the heading, both rows and the line not imported, and a pick row starts with Keep off', async () => {
    const { app } = await boot('/prices');
    app.ai.value = { startRead() {}, async queueRead() {}, progress: () => null, stop() {}, download() {},
      async readPrices() { return FOUND; }, queuePrices() {} } as never;
    fireEvent.click(screen.getByRole('button', { name: 'Paste your price list' }));
    fireEvent.input(screen.getByRole('textbox', { name: 'Paste your price list' }), { target: { value: 'Alterations\nHem trousers $15\nTake in waist 20\nOpen 9 to 5' } });
    fireEvent.click(screen.getByRole('button', { name: 'Read the list' }));
    await waitFor(() => expect(screen.getAllByTestId('import-row')).toHaveLength(2));
    expect(screen.getByTestId('import-heading').textContent).toBe('Alterations');
    const skipped = screen.getByTestId('import-skipped');
    expect(skipped.textContent).toContain('Open 9 to 5');
    expect(within(skipped).getByText('Not imported.')).toBeTruthy();
    const boxes = screen.getAllByTestId('import-row').map((r) => (r.querySelector('input') as HTMLInputElement).checked);
    expect(boxes).toEqual([true, false]);
    // In the order of the list.
    const order = [...document.querySelectorAll('[data-testid^="import-"]')].map((e) => e.getAttribute('data-testid'));
    expect(order).toEqual(['import-heading', 'import-row', 'import-row', 'import-skipped']);
  });
});
