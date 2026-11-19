// Spec 4h usage counts on their screen paths: Approve (S9), Print (S10) and Pickup (S11).
import { describe, expect, it, vi } from 'vitest';
import { fireEvent, screen, waitFor } from '@testing-library/preact';
import { act } from 'preact/test-utils';
import { boot, expectCounted } from './helpers';
import { seed } from '../../src/dev/seed';
import { t } from '../../src/strings';

async function seeded(path: (s: Awaited<ReturnType<typeof seed>>) => string) {
  let to = '';
  const b = await boot('/queue', async (work, repo) => { to = path(await seed({ work, repo })); });
  await act(async () => { b.app.go(to); });
  return b;
}

async function approveWithConfirmation() {
  await act(async () => { fireEvent.click(await screen.findByRole('button', { name: t('s9.confirmApprove') })); });
  await act(async () => { fireEvent.click(screen.getByRole('button', { name: t('common.yes') })); });
}

describe('S9 Approve counts', () => {
  it('a good approval counts start and end', async () => {
    const b = await seeded((s) => `/t/${s.outOfDate.id}/approve`);
    await approveWithConfirmation();
    await waitFor(() => expectCounted(b.app, 'approve_end'));
    expectCounted(b.app, 'approve_start');
    expectCounted(b.app, 'approve_fail', 0);
  });

  it('a failed approval counts start and fail', async () => {
    const b = await seeded((s) => `/t/${s.outOfDate.id}/approve`);
    vi.spyOn(b.work, 'approve').mockRejectedValueOnce(new Error('disk full'));
    await approveWithConfirmation();
    await waitFor(() => expectCounted(b.app, 'approve_fail'));
    expectCounted(b.app, 'approve_start');
    expectCounted(b.app, 'approve_end', 0);
  });
});

describe('S10 Print counts', () => {
  // R-50 (spec 4179, 16.A15 "Print cancel"): window.print() returns the same way when the person prints and when they
  // cancel, so web never counts print_end (printed). It counts the dialog opening (print_start) and says only "Print
  // dialog opened". Android counts print_end from the print job's own outcome.
  it('Print counts start, never end (a browser cannot tell a cancel); a print that throws counts fail', async () => {
    const b = await seeded((s) => `/t/${s.approved.id}/v/${s.versionId}`);
    const print = vi.spyOn(window, 'print').mockImplementation(() => undefined); // the person cancels the dialog
    await act(async () => { fireEvent.click(await screen.findByRole('button', { name: t('common.print') })); });
    expectCounted(b.app, 'print_start');
    expectCounted(b.app, 'print_end', 0);
    expect(screen.getByText(t('s10.printOpened'))).toBeTruthy();
    expect(document.body.textContent).not.toMatch(/\bprinted\b/i);
    print.mockImplementation(() => { throw new Error('no printer'); });
    await act(async () => { fireEvent.click(screen.getByRole('button', { name: t('common.print') })); });
    expectCounted(b.app, 'print_start', 2);
    expectCounted(b.app, 'print_fail');
    print.mockRestore();
  });
});

describe('S11 Pickup counts', () => {
  it('Picked up now counts start and end', async () => {
    const b = await seeded((s) => `/t/${s.ready.id}/pickup`);
    await act(async () => { fireEvent.input(await screen.findByLabelText(t('s11.paid')), { target: { value: '40' } }); });
    await act(async () => { fireEvent.click(screen.getByRole('button', { name: t('s11.now') })); });
    await waitFor(() => expectCounted(b.app, 'pickup_end'));
    expectCounted(b.app, 'pickup_start');
  });
});
