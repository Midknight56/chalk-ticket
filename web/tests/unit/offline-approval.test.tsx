// Spec 16.A9 step 7: an approval made with no signal is valid for the branch this device knows. Its paper says "Saved on
// this device. Not checked against other devices." until this device has saved to the account with signal again.
import { describe, expect, it } from 'vitest';
import { fireEvent, screen } from '@testing-library/preact';
import { act } from 'preact/test-utils';
import { boot } from './helpers';
import { t } from '../../src/strings';

async function approve(online: boolean) {
  let id = '';
  const b = await boot('/', async (work, repo) => {
    const tk = await work.newTicket({ garment: 'trousers', label: 'Navy suit', dueDate: '2026-11-24', rush: false });
    let f = work.newFitting(tk, 'Shorten left leg 2 cm.');
    const c = f.review.clauses[0]!;
    f = work.putLine(f, { part: 'leg_hem', op: 'shorten', side: 'left', amount: 2, unit: 'cm', basis: 'total', quoteStart: c.start, quoteEnd: c.end });
    await work.confirm(tk, f);
    await work.setCut(repo.ticket(tk.id)!, work.stateLines(tk.id)[0]!, 'turn_up');
    id = tk.id;
  });
  b.app.online.value = online;
  await act(async () => { b.app.go(`/t/${id}/approve`); });
  const click = async (name: string) => act(async () => { fireEvent.click(screen.getByRole('button', { name })); await new Promise((r) => setTimeout(r, 30)); });
  await click(t('s9.confirmApprove'));
  await click(t('common.yes'));
  const v = b.repo.versions(id)[0]!;
  expect(v).toBeTruthy();
  await act(async () => { b.app.go(`/t/${id}/v/${v.id}`); });
  return { b, id, v };
}

describe('the offline approval line (16.A9 step 7)', () => {
  it('a version approved with no signal says it is saved on this device only', async () => {
    await approve(false);
    expect(screen.getByText(t('s10.offlineApproval'))).toBeTruthy();
  });

  it('a version approved with signal does not', async () => {
    await approve(true);
    expect(screen.queryByText(t('s10.offlineApproval'))).toBeNull();
  });

  it('the line goes once this device has saved everything with signal', async () => {
    const { b, id, v } = await approve(false);
    await act(async () => { b.app.online.value = true; b.app.sync.value = { kind: 'allSaved' }; });
    await act(async () => { b.app.go(`/t/${id}`); });
    await act(async () => { b.app.go(`/t/${id}/v/${v.id}`); });
    expect(screen.queryByText(t('s10.offlineApproval'))).toBeNull();
  });
});
