// S13 paste: Read the list shows the found rows with their pins; Save rows keeps only the ticked rows.
import { describe, expect, it } from 'vitest';
import { fireEvent, screen, waitFor, within } from '@testing-library/preact';
import { boot } from './helpers';
import type { PriceImport } from '../../src/ai/prices';

const FOUND: PriceImport = {
  dropped: 1, failedBlocks: 1, waiting: false,
  rows: [
    { id: '01JD0000000000000000000001', label: 'Hem trousers', garment: 'trousers', part: 'leg_hem', op: 'shorten', priceMinor: 1500, quote: 'Hem trousers $15', pins: [] },
    { id: '01JD0000000000000000000002', label: 'Take in waist', garment: 'any', part: 'waist', op: 'take_in', priceMinor: 2000, quote: 'Take in waist 20 / rush 30', pins: ['check'] },
  ],
};

describe('S13 price list import', { timeout: 20_000 }, () => {
  it('reads the list, shows rows and pins, and saves only the kept rows as cloud rows', async () => {
    const { app, repo } = await boot('/prices');
    const asked: string[] = [];
    app.ai.value = { startRead() {}, async queueRead() {}, progress: () => null, stop() {}, download() {},
      async readPrices(text: string) { asked.push(text); return FOUND; }, queuePrices() {} } as never;
    fireEvent.click(screen.getByRole('button', { name: 'Paste your price list' }));
    fireEvent.input(screen.getByRole('textbox', { name: 'Paste your price list' }), { target: { value: 'Hem trousers $15\nTake in waist 20 / rush 30' } });
    fireEvent.click(screen.getByRole('button', { name: 'Read the list' }));
    await waitFor(() => expect(screen.getAllByTestId('import-row')).toHaveLength(2));
    expect(asked).toEqual(['Hem trousers $15\nTake in waist 20 / rush 30']);
    expect(screen.getByText('Check price')).toBeTruthy();
    expect(screen.getByText('1 dropped.')).toBeTruthy();
    expect(screen.getByText('Part of the list could not be read.')).toBeTruthy();
    // 16.A6: the second row needs a price pick, so its Keep starts off.
    const second = screen.getAllByTestId('import-row')[1];
    expect((within(second).getByRole('checkbox') as HTMLInputElement).checked).toBe(false);
    fireEvent.click(screen.getByRole('button', { name: 'Save rows' }));
    await waitFor(() => expect(repo.priceRows()).toHaveLength(1));
    expect(repo.priceRows()[0]).toMatchObject({ label: 'Hem trousers', priceMinor: 1500, origin: 'cloud', quote: 'Hem trousers $15' });
  });
  it('with no signal the list waits for signal', async () => {
    const { app } = await boot('/prices', undefined, { online: false });
    const queued: string[] = [];
    app.ai.value = { startRead() {}, async queueRead() {}, progress: () => null, stop() {}, download() {},
      async readPrices() { throw new Error('no'); }, queuePrices(text: string) { queued.push(text); } } as never;
    fireEvent.click(screen.getByRole('button', { name: 'Paste your price list' }));
    fireEvent.input(screen.getByRole('textbox', { name: 'Paste your price list' }), { target: { value: 'Hem $15' } });
    fireEvent.click(screen.getByRole('button', { name: 'Save. Read when signal returns' }));
    expect(queued).toEqual(['Hem $15']);
  });
  it('explains a waiting price import as sign-in and signal change', async () => {
    const { app } = await boot('/prices');
    app.ai.value = { async readPrices() { return { ...FOUND, waiting: true }; }, queuePrices() {} } as never;
    fireEvent.click(screen.getByRole('button', { name: 'Paste your price list' }));
    fireEvent.input(screen.getByRole('textbox', { name: 'Paste your price list' }), { target: { value: 'Hem $15' } });
    fireEvent.click(screen.getByRole('button', { name: 'Read the list' }));
    expect(await screen.findByText('Still waiting for sign in.')).toBeTruthy();
    app.account.value = { email: null };
    expect(await screen.findByText('Waiting for the cloud')).toBeTruthy();
    expect(screen.queryByText('Waiting for signal')).toBeNull();
    app.online.value = false;
    expect(await screen.findByText('Waiting for signal')).toBeTruthy();
  });
});
