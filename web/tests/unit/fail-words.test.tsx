// Spec 5c "Other failures" on S6: a phone at its limit offers "Use the cloud for this note" (not in Device model only)
// and "Add lines by hand"; a missing model offers "Open" (S0).
import { describe, expect, it, vi } from 'vitest';
import { fireEvent, screen, waitFor } from '@testing-library/preact';
import { act } from 'preact/test-utils';
import { boot } from './helpers';
import { t } from '../../src/strings';

async function review(err: string, deviceOnly = false) {
  let tid = '', fid = '';
  const b = await boot('/', async (work, repo) => {
    const tk = await work.newTicket({ garment: 'trousers', label: 'Navy suit', dueDate: '2026-11-24', rush: false });
    const f = work.newFitting(repo.ticket(tk.id)!, 'Shorten left leg 2 cm.');
    await work.saveFitting(repo.ticket(tk.id)!, f);
    if (deviceOnly) await repo.saveShop({ ...repo.shop()!, deviceOnly: true });
    tid = tk.id; fid = f.id;
  });
  b.app.cloudAllowed.value = true; // the region answer says the cloud is offered here
  const startRead = vi.fn();
  b.app.ai.value = { startRead, async queueRead() {}, progress: () => null, stop() {}, download() {}, error: () => err } as never;
  window.location.hash = `/t/${tid}/review/${fid}`;
  await waitFor(() => expect(screen.getByTestId('read-error')).toBeTruthy());
  return { ...b, startRead, tid, fid };
}

describe('5c failure actions on S6', { timeout: 20_000 }, () => {
  it('a phone at its limit: Use the cloud for this note reads in the cloud; Add lines by hand opens the editor', async () => {
    const r = await review('err.deviceQuota');
    expect(screen.getByTestId('read-error').textContent).toContain('This device has read all it can for now.');
    await act(async () => { fireEvent.click(screen.getByRole('button', { name: 'Use the cloud for this note' })); });
    expect(r.startRead).toHaveBeenCalledWith(r.tid, r.fid, { cloud: true });
    await act(async () => { fireEvent.click(screen.getByRole('button', { name: t('s5.byHand') })); });
    expect(screen.getByRole('dialog')).toBeTruthy();
  });
  it('in Device model only there is no cloud button', async () => {
    await review('err.deviceQuota', true);
    expect(screen.queryByRole('button', { name: 'Use the cloud for this note' })).toBeNull();
    expect(screen.getByRole('button', { name: t('s5.byHand') })).toBeTruthy();
  });
  it('a missing model: Open goes to the model screen (S0)', async () => {
    const r = await review('err.deviceMissing');
    expect(screen.getByTestId('read-error').textContent).toContain('The model is not ready on this device.');
    await act(async () => { fireEvent.click(screen.getByRole('button', { name: t('s15.open') })); });
    expect(r.app.route.value).toMatch(/model/);
  });
});
