// S7 rounded amounts (spec 6, amounts): a fraction that is not a whole number of nm shows the rounded value and needs
// "Use this value" before Save. The tap is recorded on the line (valueConfirmed).
import { describe, expect, it } from 'vitest';
import { fireEvent, screen, waitFor } from '@testing-library/preact';
import { act } from 'preact/test-utils';
import { boot } from './helpers';
import { t } from '../../src/strings';

async function openEditor() {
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
  return { b, tid, fid };
}

async function type(amount: string) {
  await act(async () => { fireEvent.input(screen.getByLabelText(t('s7.amount')), { target: { value: amount } }); });
  await act(async () => { fireEvent.click(screen.getByRole('button', { name: 'cm' })); });
}

const save = () => screen.getByRole('button', { name: t('common.save') }) as HTMLButtonElement;

describe('S7 Use this value', () => {
  it('a rounded fraction needs Use this value before Save, and the tap is recorded', async () => {
    const { b, tid, fid } = await openEditor();
    await type('1/3');
    const use = screen.getByRole('button', { name: t('s7.useValue') });
    expect(screen.getByTestId('rounded').textContent).toContain('0.33 cm');
    expect(save().disabled).toBe(true);
    await act(async () => { fireEvent.click(save()); });
    expect(b.repo.fittings(tid).find((x) => x.id === fid)!.lines).toHaveLength(0);
    await act(async () => { fireEvent.click(use); });
    expect(save().disabled).toBe(false);
    await act(async () => { fireEvent.click(save()); });
    await waitFor(() => expect(b.repo.fittings(tid).find((x) => x.id === fid)!.lines).toHaveLength(1));
    const l = b.repo.fittings(tid).find((x) => x.id === fid)!.lines[0];
    expect(l.valueConfirmed).toBe(true);
    expect(l.nm).toBe(3333333);
  });

  it('an exact amount needs no extra tap', async () => {
    await openEditor();
    await type('2');
    expect(screen.queryByRole('button', { name: t('s7.useValue') })).toBeNull();
    expect(save().disabled).toBe(false);
  });

  it('changing the amount after the tap asks again', async () => {
    await openEditor();
    await type('1/3');
    await act(async () => { fireEvent.click(screen.getByRole('button', { name: t('s7.useValue') })); });
    await type('2/3');
    expect(save().disabled).toBe(true);
  });
});
