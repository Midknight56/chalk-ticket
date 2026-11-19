// C6 / spec 16.A4 (lines 3336, 814): the customer name prints only after "Include customer name" is switched on in that
// print or share step. S18: the switch shows only when the ticket has a customer, starts off each time the copy opens,
// and the copy card and the shared text carry the name only while it is on. (S10 is in ticket-print.test.tsx.)
import { describe, expect, it } from 'vitest';
import { fireEvent, screen, waitFor } from '@testing-library/preact';
import { boot } from './helpers';
import { seed } from '../../src/dev/seed';

describe('S18 Include customer name', { timeout: 20_000 }, () => {
  it('the copy shows and shares the name only after the switch, and the switch is off again on the next open', async () => {
    const shared: string[] = [];
    Object.assign(navigator, { share: async (d: { text: string }) => { shared.push(d.text); } });
    let tid = '';
    let other = '';
    await boot('/queue', async (work, repo) => { const s = await seed({ work, repo }); tid = s.approved.id; other = s.outOfDate.id; });
    window.location.hash = `/t/${tid}/copy`;
    await waitFor(() => expect(screen.getByTestId('copy')).toBeTruthy());
    const sw = () => screen.getByRole('switch', { name: 'Include customer name' }) as HTMLInputElement;
    expect(sw().checked).toBe(false);
    expect(screen.getByTestId('copy').textContent).not.toContain('Ana Ruiz');
    fireEvent.click(screen.getByRole('button', { name: 'Share' }));
    await waitFor(() => expect(shared.length).toBe(1));
    expect(shared[0]).not.toContain('Ana Ruiz');
    fireEvent.click(sw());
    await waitFor(() => expect(screen.getByTestId('copy').textContent).toContain('Ana Ruiz'));
    fireEvent.click(screen.getByRole('button', { name: 'Share' }));
    await waitFor(() => expect(shared.length).toBe(2));
    expect(shared[1]).toContain('Ana Ruiz');
    window.location.hash = `/t/${tid}`;
    await waitFor(() => expect(screen.queryByTestId('copy')).toBeNull());
    window.location.hash = `/t/${tid}/copy`;
    await waitFor(() => expect(screen.getByTestId('copy')).toBeTruthy());
    expect(sw().checked).toBe(false);
    expect(screen.getByTestId('copy').textContent).not.toContain('Ana Ruiz');
    // A ticket with no customer has no switch.
    window.location.hash = `/t/${other}`;
    await waitFor(() => expect(screen.queryByTestId('copy')).toBeNull());
    window.location.hash = `/t/${other}/copy`;
    await waitFor(() => expect(screen.getByTestId('copy')).toBeTruthy());
    expect(screen.queryByRole('switch', { name: 'Include customer name' })).toBeNull();
  });
});
