// Spec 16.A5 (line 3372): when two equally specific price rows match a line, S9 requires a choice. The app never picks
// one by itself (not the first, not the last changed), and approval waits until the tailor picks a row or types a price.
import { describe, expect, it } from 'vitest';
import { fireEvent, screen, waitFor } from '@testing-library/preact';
import { boot } from './helpers';
import { seed } from '../../src/dev/seed';
import { t } from '../../src/strings';

async function tie() {
  let tid = '', key = '';
  const b = await boot('/queue', async (work, repo) => {
    await seed({ work, repo });
    // A second row as specific as the seeded "Take in waist" (garment any, part waist, op take_in).
    await work.savePrice({ label: 'Waist in', garment: 'any', part: 'waist', op: 'take_in', priceMinor: 2400, chargeScope: 'whole_garment' });
    for (const tk of repo.tickets()) {
      const d = work.approvalDraft(tk);
      const k = Object.keys(d.choose)[0];
      if (k && !work.approvalBlock(tk)) { tid = tk.id; key = k; break; }
    }
  });
  expect(tid, 'a seeded ticket with a waist line that can be approved').not.toBe('');
  window.location.hash = `/t/${tid}/approve`;
  await waitFor(() => expect(screen.getByTestId('second-reader')).toBeTruthy());
  return { ...b, tid, key };
}

describe('S9 two price rows match (16.A5)', { timeout: 20_000 }, () => {
  it('blocks approval with "Two prices match. Pick one." and prices nothing by itself', async () => {
    const { work, repo, tid, key } = await tie();
    expect(screen.getByTestId('approve-block').textContent).toBe(t('s9.chooseRow'));
    const line = work.approvalDraft(repo.ticket(tid)!).lines.find((l) => l.key === key)!;
    expect(line.priceMinor).toBe(0);
    expect((screen.getByRole('button', { name: t('s9.confirmApprove') }) as HTMLButtonElement).disabled).toBe(true);
  });
  it('one chip per matching row; picking one prices the line from that row and lets approval go on', async () => {
    const { tid } = await tie();
    const chips = screen.getAllByTestId('price-choice');
    expect(chips).toHaveLength(2);
    const pick = chips.find((c) => c.textContent!.includes('Waist in'))!;
    expect(pick.textContent).toContain('$24.00');
    fireEvent.click(pick);
    await waitFor(() => expect(screen.queryByTestId('approve-block')).toBeNull());
    expect(screen.queryAllByTestId('price-choice')).toHaveLength(0);
    expect(screen.getAllByText('$24.00').length).toBeGreaterThan(0);
    expect((screen.getByRole('button', { name: t('s9.confirmApprove') }) as HTMLButtonElement).disabled).toBe(false);
    expect(tid).not.toBe('');
  });
});
