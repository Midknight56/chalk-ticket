// Spec R27 (line 3274) and 16.A2 "Taper" (line 3293): a taper line needs `extent` (whole part, from knee, or other
// text) and `measurementScope` (total, each seam, each side). Pin "Taper from where, and how is it measured?" until
// both are set. S7 sets them too ("Taper from", "Measured as"), and an edit never drops them. Golden g07 and g34.
import { describe, expect, it } from 'vitest';
import { fireEvent, screen, within } from '@testing-library/preact';
import { act } from 'preact/test-utils';
import { boot } from './helpers';
import { t } from '../../src/strings';
import golden07 from '@shared/fixtures/golden/g07.json';
import golden34 from '@shared/fixtures/golden/g34.json';

async function taperDraft(note: string, side: 'both' | 'left', extra: Record<string, unknown> = {}) {
  let ids = { tk: '', f: '' };
  const b = await boot('/', async (work, repo) => {
    const tk = await work.newTicket({ garment: 'trousers', label: 'Navy suit', dueDate: '2026-11-24', rush: false });
    let f = work.newFitting(tk, note);
    const c = f.review.clauses[0]!;
    f = work.putLine(f, { part: 'leg_hem', op: 'taper', side, amount: 1, amountText: '1', unit: 'cm', basis: 'unstated', quoteStart: c.start, quoteEnd: c.end });
    if (Object.keys(extra).length) f = { ...f, lines: f.lines.map((l) => ({ ...l, ...extra })) };
    await work.saveFitting(repo.ticket(tk.id)!, f);
    ids = { tk: tk.id, f: f.id };
  });
  await act(async () => { b.app.go(`/t/${ids.tk}/review/${ids.f}`); });
  const line = () => b.repo.fittings(ids.tk).find((x) => x.id === ids.f)!.lines[0]!;
  return { b, ids, line };
}
const press = async (name: string) => act(async () => { fireEvent.click(screen.getByRole('button', { name })); await new Promise((r) => setTimeout(r, 20)); });

describe('taper extent and scope (R27, 16.A2)', () => {
  it('g07: the pin asks, and From knee then Each side answer it', async () => {
    const { line } = await taperDraft(golden07.fittings[0]!.note, 'both');
    expect(screen.getByText(t('pin.R27'))).toBeTruthy();
    await press(t('extent.knee'));
    await press('Each side');
    expect(line().extent).toBe('knee');
    expect(line().measurementScope).toBe('each_side');
    expect(screen.queryByText(t('pin.R27'))).toBeNull();
  });

  it('g34: S7 sets "Taper from" other text and "Measured as" Total', async () => {
    const { line } = await taperDraft(golden34.fittings[0]!.note, 'left');
    await press(t('common.edit'));
    const sheet = screen.getByRole('dialog');
    const extent = within(sheet).getByRole('group', { name: t('s7.extent') });
    await act(async () => { fireEvent.click(within(extent).getByRole('button', { name: t('extent.other') })); });
    await act(async () => { fireEvent.input(within(sheet).getByRole('textbox', { name: t('s7.extent') }), { target: { value: 'from mid thigh' } }); });
    const scope = within(sheet).getByRole('group', { name: t('s7.scope') });
    await act(async () => { fireEvent.click(within(scope).getByRole('button', { name: 'Total' })); });
    await act(async () => { fireEvent.click(within(sheet).getByRole('button', { name: t('common.save') })); await new Promise((r) => setTimeout(r, 20)); });
    expect(line().extent).toBe('from mid thigh');
    expect(line().measurementScope).toBe('total_reduction');
    expect(screen.queryByText(t('pin.R27'))).toBeNull();
  });

  it('an edit of a taper line keeps its extent and scope', async () => {
    const { line } = await taperDraft(golden07.fittings[0]!.note, 'both', { extent: 'knee', measurementScope: 'each_side' });
    expect(screen.queryByText(t('pin.R27'))).toBeNull();
    await press(t('common.edit'));
    const sheet = screen.getByRole('dialog');
    expect(within(within(sheet).getByRole('group', { name: t('s7.extent') })).getByRole('button', { name: t('extent.knee') }).getAttribute('aria-pressed')).toBe('true');
    await act(async () => { fireEvent.click(within(sheet).getByRole('button', { name: t('common.save') })); await new Promise((r) => setTimeout(r, 20)); });
    expect(line().extent).toBe('knee');
    expect(line().measurementScope).toBe('each_side');
  });

  it('S7 shows the taper fields only for a taper line', async () => {
    let ids = { tk: '', f: '' };
    const b = await boot('/', async (work, repo) => {
      const tk = await work.newTicket({ garment: 'trousers', label: '', dueDate: '2026-11-24', rush: false });
      let f = work.newFitting(tk, 'Shorten left leg 2 cm.');
      const c = f.review.clauses[0]!;
      f = work.putLine(f, { part: 'leg_hem', op: 'shorten', side: 'left', amount: 2, unit: 'cm', basis: 'total', quoteStart: c.start, quoteEnd: c.end });
      await work.saveFitting(repo.ticket(tk.id)!, f);
      ids = { tk: tk.id, f: f.id };
    });
    await act(async () => { b.app.go(`/t/${ids.tk}/review/${ids.f}`); });
    await press(t('common.edit'));
    expect(screen.queryByRole('group', { name: t('s7.extent') })).toBeNull();
  });
});
