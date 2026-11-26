// S18: a language chip asks the model for the explanation; the instruction table stays code built.
import { describe, expect, it } from 'vitest';
import { fireEvent, screen, waitFor } from '@testing-library/preact';
import { boot } from './helpers';
import { copyDate } from '../../src/data/copy';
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
  it('a device timeout says what happened and lets the tailor type the explanation', async () => {
    const sent: string[] = [];
    Object.assign(navigator, { share: async ({ text }: { text: string }) => { sent.push(text); } });
    await open({ status: 'deviceTimeout' });
    fireEvent.click(screen.getByRole('button', { name: 'Español' }));
    await waitFor(() => expect(screen.getByText('Este dispositivo no pudo leerlo. Inténtalo de nuevo o escríbelo.')).toBeTruthy());
    const field = screen.getByRole('textbox', { name: 'Escribir la explicación' }) as HTMLTextAreaElement;
    fireEvent.input(field, { target: { value: 'Mi explicación.' } });
    expect(field.value).toBe('Mi explicación.');
    expect(screen.getByTestId('copy').querySelectorAll('tbody tr').length).toBeGreaterThan(0);
    fireEvent.click(screen.getByRole('button', { name: 'Share' }));
    expect(sent[0]).toContain('Mi explicación.');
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

// The due date in a Spanish or French copy is in that language: the short weekday, the day and the short month, as the
// iPhone writes it ("jue, 19 nov", "jeu. 19 nov."). The words come from the language's own lists, so web, Android and
// iPhone write the same string. The seeded ticket is due 2026-11-20.
describe('S18 the due date in the copy language', { timeout: 20_000 }, () => {
  const ENGLISH_DATE = /\b(Mon|Tue|Wed|Thu|Fri|Sat|Sun|Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec)\b/;
  it('copyDate writes the short weekday, the day and the short month in Spanish and French', () => {
    expect(copyDate('2026-11-19', 'es')).toBe('jue, 19 nov');
    expect(copyDate('2026-11-19', 'fr')).toBe('jeu. 19 nov.');
    expect(copyDate('2026-01-05', 'es')).toBe('lun, 5 ene');
    expect(copyDate('2026-08-01', 'fr')).toBe('sam. 1 août');
    expect(copyDate('2026-09-07', 'es')).toBe('lun, 7 sept');
    expect(copyDate('2026-09-07', 'fr')).toBe('lun. 7 sept.');
  });
  it('the word lists write what the own date format of the language writes, every day of 2026', () => {
    const bad: string[] = [];
    for (let day = 0; day < 365; day++) {
      const dt = new Date(Date.UTC(2026, 0, 1 + day));
      const iso = dt.toISOString().slice(0, 10);
      for (const lang of ['es', 'fr'] as const) {
        const want = new Intl.DateTimeFormat(lang, { weekday: 'short', day: 'numeric', month: 'short', timeZone: 'UTC' }).format(dt);
        if (copyDate(iso, lang) !== want) bad.push(`${lang} ${iso}: ${copyDate(iso, lang)} != ${want}`);
      }
    }
    expect(bad).toEqual([]);
  });
  it('the Spanish and French copies and their share text show no English date', async () => {
    const shared: string[] = [];
    Object.assign(navigator, { share: async (d: { text: string }) => { shared.push(d.text); } });
    await open({ status: 'failed' });
    fireEvent.click(screen.getByRole('button', { name: 'Español' }));
    await waitFor(() => expect(screen.getByTestId('copy').textContent).toContain('Listo para el vie, 20 nov'));
    expect(screen.getByTestId('copy').textContent).not.toMatch(ENGLISH_DATE);
    fireEvent.click(screen.getByRole('button', { name: 'Français' }));
    await waitFor(() => expect(screen.getByTestId('copy').textContent).toContain('Prêt pour le ven. 20 nov.'));
    expect(screen.getByTestId('copy').textContent).not.toMatch(ENGLISH_DATE);
    const share = screen.queryByRole('button', { name: 'Share' });
    if (share) {
      fireEvent.click(share);
      await waitFor(() => expect(shared.length).toBe(1));
      expect(shared[0]).toContain('Prêt pour le ven. 20 nov.');
      expect(shared[0]).not.toMatch(ENGLISH_DATE);
    }
  });
});
