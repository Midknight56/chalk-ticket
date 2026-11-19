// R-40 (spec 4169, Manual review shown): a word over 280 characters with no space is cut by force to read it. S5 says
// so under the note, and S6 says so above the lines. A note with no such word shows nothing.
import { describe, expect, it } from 'vitest';
import { fireEvent, screen } from '@testing-library/preact';
import { act } from 'preact/test-utils';
import { boot } from './helpers';
import { t } from '../../src/strings';

const long = 'Hem ' + 'x'.repeat(300) + ' 2 cm.';

describe('manual review shown for a forced cut (R-40)', () => {
  it('S5 shows it once the note holds such a word', async () => {
    let path = '';
    await boot('/queue', async (w) => {
      const tk = await w.newTicket({ garment: 'trousers', label: 'A', dueDate: '2026-11-20', rush: false });
      const f = w.newFitting(tk, '');
      await w.saveFitting(tk, f);
      path = `/t/${tk.id}/note/${f.id}`;
    });
    await act(async () => { window.location.hash = path; });
    const box = await screen.findByRole('textbox');
    await act(async () => { fireEvent.input(box, { target: { value: 'Shorten left leg 2 cm.' } }); });
    expect(screen.queryByText(t('s6.manualReview'))).toBeNull();
    await act(async () => { fireEvent.input(box, { target: { value: `Shorten left leg 2 cm. ${long}` } }); });
    expect(screen.getByText(t('s6.manualReview'))).toBeTruthy();
  });

  it('S6 shows it for such a note, and not for a plain one', async () => {
    let id = '', bad = '', plain = '';
    await boot('/queue', async (w) => {
      const tk = await w.newTicket({ garment: 'trousers', label: 'A', dueDate: '2026-11-20', rush: false });
      id = tk.id;
      const f = w.newFitting(tk, `Shorten left leg 2 cm. ${long}`);
      await w.saveFitting(tk, f);
      bad = f.id;
      const tk2 = await w.newTicket({ garment: 'trousers', label: 'B', dueDate: '2026-11-21', rush: false });
      const g = w.newFitting(tk2, 'Shorten left leg 2 cm. Take in waist 3 cm.');
      await w.saveFitting(tk2, g);
      plain = `/t/${tk2.id}/review/${g.id}`;
    });
    await act(async () => { window.location.hash = `/t/${id}/review/${bad}`; });
    expect(await screen.findByText(t('s6.manualReview'))).toBeTruthy();
    await act(async () => { window.location.hash = plain; });
    await new Promise((r) => setTimeout(r, 20));
    expect(screen.queryByText(t('s6.manualReview'))).toBeNull();
  });
});
