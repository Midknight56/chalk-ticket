// S18: a language chip asks the model for the explanation; the instruction table stays code built.
import { describe, expect, it } from 'vitest';
import { fireEvent, screen, waitFor } from '@testing-library/preact';
import { boot } from './helpers';
import { seed } from '../../src/dev/seed';

async function open(answer: unknown) {
  let tid = '';
  const b = await boot('/queue', async (work, repo) => { tid = (await seed({ work, repo })).approved.id; });
  const asked: string[][] = [];
  b.app.ai.value = { startRead() {}, async queueRead() {}, progress: () => null, stop() {}, download() {},
    async makeCopy(s: string[]) { asked.push(s); return answer; } } as never;
  window.location.hash = `/t/${tid}/copy`;
  await waitFor(() => expect(screen.getByTestId('copy')).toBeTruthy());
  return { ...b, asked };
}

describe('S18 customer copy', { timeout: 20_000 }, () => {
  it('Español shows the checked explanation from the model', async () => {
    const { asked } = await open({ status: 'ok', device: false, sentences: ['Uno.', 'Dos.', 'Tres.'] });
    fireEvent.click(screen.getByRole('button', { name: 'Español' }));
    await waitFor(() => expect(screen.getByText('Dos.')).toBeTruthy());
    expect(asked[0].length).toBe(3);
    expect(screen.queryByText('Translated on this device. Read it before you hand it over.')).toBeNull();
  });
  it('a device made copy says so', async () => {
    await open({ status: 'ok', device: true, sentences: ['Un.', 'Deux.', 'Trois.'] });
    fireEvent.click(screen.getByRole('button', { name: 'Français' }));
    await waitFor(() => expect(screen.getByText('Translated on this device. Read it before you hand it over.')).toBeTruthy());
  });
  it('a failed explanation keeps the translated instructions at full size and says so (spec 16.A6, line 3418)', async () => {
    await open({ status: 'failed' });
    fireEvent.click(screen.getByRole('button', { name: 'Español' }));
    await waitFor(() => expect(screen.getByText('The explanation is not ready. The instructions are ready.')).toBeTruthy());
    expect(screen.queryByText(/Could not make/)).toBeNull();
    const table = screen.getByTestId('copy').querySelector('table')!;
    expect(table.querySelectorAll('tbody tr').length).toBeGreaterThan(0);
    expect(table.closest('[class*="soft"]')).toBeNull(); // the fixed instructions are not shrunk or greyed
  });
  it('Spanish and French are labelled "Check this translation." until a language review (spec 16.A6, line 3383)', async () => {
    await open({ status: 'ok', device: false, sentences: ['Uno.', 'Dos.', 'Tres.'] });
    expect(screen.queryByText('Check this translation.')).toBeNull();
    fireEvent.click(screen.getByRole('button', { name: 'Español' }));
    await waitFor(() => expect(screen.getByText('Check this translation.')).toBeTruthy());
    expect(screen.getByTestId('copy').textContent).toContain('Revise esta traducción.');
    fireEvent.click(screen.getByRole('button', { name: 'Français' }));
    await waitFor(() => expect(screen.getByTestId('copy').textContent).toContain('Vérifiez cette traduction.'));
    fireEvent.click(screen.getByRole('button', { name: 'English' }));
    await waitFor(() => expect(screen.queryByText('Check this translation.')).toBeNull());
  });
});
