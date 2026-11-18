// S7 with no note source (16.A15): "Add the instruction to the note" puts the line's code built sentence at the end
// of the note as its own clause and links the line to it.
import { describe, expect, it } from 'vitest';
import { fireEvent, screen, waitFor } from '@testing-library/preact';
import { act } from 'preact/test-utils';
import { boot } from './helpers';
import { t } from '../../src/strings';

describe('S7 Add the instruction to the note', () => {
  it('a line with no source quote gets its sentence added to the note, as a linked clause', async () => {
    let tid = '', fid = '';
    const b = await boot('/', async (w) => {
      const tk = await w.newTicket({ garment: 'trousers', label: '', dueDate: '2026-11-20', rush: false });
      const f = w.newFitting(tk, 'Customer prefers a slim fit.');
      await w.saveFitting(tk, f);
      tid = tk.id; fid = f.id;
    });
    await act(async () => { b.app.go(`/t/${tid}/review/${fid}`); });
    await act(async () => { fireEvent.click(screen.getAllByRole('button', { name: t('s6.addLine') }).at(-1)!); });
    const pick = (group: string, value: string) => fireEvent.change(screen.getByLabelText(t(group)), { target: { value } });
    await act(async () => { pick('s7.part', 'waist'); pick('s7.do', 'take_in'); });
    const none = screen.queryByRole('button', { name: t('side.none') });
    if (none) await act(async () => { fireEvent.click(none); });
    await act(async () => { fireEvent.input(screen.getByLabelText(t('s7.amount')), { target: { value: '2' } }); });
    await act(async () => { fireEvent.click(screen.getByRole('button', { name: 'cm' })); });
    await act(async () => { fireEvent.click(screen.getByRole('button', { name: t('s7.addToNote') })); });
    await waitFor(() => expect(b.repo.fittings(tid).find((x) => x.id === fid)!.lines).toHaveLength(1));
    const f = b.repo.fittings(tid).find((x) => x.id === fid)!;
    const l = f.lines[0];
    expect(f.noteText.startsWith('Customer prefers a slim fit. ')).toBe(true);
    expect(l.quoteStart).toBeGreaterThan(0);
    expect(f.noteText.slice(l.quoteStart, l.quoteEnd)).toBe(l.quote);
    expect(l.quote.length).toBeGreaterThan(0);
    const c = f.review.clauses.find((x) => x.start === l.quoteStart)!;
    expect(c.lineIds).toEqual([l.id]);
    expect(l.sourceClauseIds).toEqual([c.id]);
    expect(f.review.clauses).toHaveLength(2);
  });
});
