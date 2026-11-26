// S1 first run, S2 queue, S3 new ticket: every state the spec names.
import { describe, expect, it } from 'vitest';
import { fireEvent, screen, waitFor } from '@testing-library/preact';
import { boot, expectCounted } from './helpers';

const click = (name: string | RegExp) => fireEvent.click(screen.getByRole('button', { name }));

describe('S1 first run', () => {
  it('shows the three cards, then the choices, and Start makes the shop and opens the model screen once', async () => {
    const { repo, app } = await boot('/', undefined, { shop: false });
    expect(screen.getByText('Type the fitting note. This device reads it.')).toBeTruthy();
    click('Next');
    expect(screen.getByText('A wrong unit or a missing side gets a pin.')).toBeTruthy();
    click('Skip');
    expect(screen.getByText('For shop owners aged 18 or over.')).toBeTruthy();
    expect(screen.getByText(/Customer fields stay on this device/)).toBeTruthy();
    click('in');
    click('Start');
    await waitFor(() => expect(repo.shop()?.unit).toBe('in'));
    expectCounted(app, 'tour_start');
    expectCounted(app, 'tour_end');
    await waitFor(() => expect(screen.getByRole('heading', { name: 'Model' })).toBeTruthy());
    click('Done');
    await waitFor(() => expect(screen.getByText('No tickets yet. Start with the garment on your table.')).toBeTruthy());
  });
});

describe('S2 queue', () => {
  it('empty: a drawn ticket, the sentence and New ticket', async () => {
    await boot('/queue');
    expect(screen.getByText('No tickets yet. Start with the garment on your table.')).toBeTruthy();
    expect(screen.getAllByRole('button', { name: 'New ticket' }).length).toBeGreaterThan(0);
  });
  it('lists open tickets by due date, filters by chip and by search, and marks an overdue date red', async () => {
    await boot('/queue', async (w) => {
      await w.newTicket({ garment: 'trousers', label: 'Navy suit', dueDate: '2026-11-30', rush: false });
      const b = await w.newTicket({ garment: 'skirt', label: 'Red skirt', dueDate: '2026-11-10', rush: false });
      await w.setState(b, 'fitted');
    });
    const cards = screen.getAllByTestId('ticket-card');
    expect(cards.map((c) => c.textContent)).toEqual([expect.stringContaining('Red skirt'), expect.stringContaining('Navy suit')]);
    expect(cards[0].querySelector('.overdue')).toBeTruthy();
    click('To approve');
    expect(screen.getAllByTestId('ticket-card')).toHaveLength(1);
    click('All open');
    fireEvent.input(screen.getByPlaceholderText('Number or label'), { target: { value: 'navy' } });
    expect(screen.getAllByTestId('ticket-card').map((c) => c.textContent)).toEqual([expect.stringContaining('Navy suit')]);
  });
  it('shows the waiting count from the sync chip with no signal', async () => {
    const { app } = await boot('/queue', undefined, { online: false });
    app.sync.value = { kind: 'waiting', n: 3 };
    await waitFor(() => expect(screen.getByTestId('sync-chip').textContent).toBe('3 waiting for signal'));
  });
  it('distinguishes sign-in and an online send still pending from no signal', async () => {
    const { app } = await boot('/queue');
    app.sync.value = { kind: 'waiting', n: 3 };
    const chip = () => screen.getByTestId('sync-chip').textContent;
    await waitFor(() => expect(chip()).toBe('Still waiting for sign in.'));
    app.account.value = { email: null };
    await waitFor(() => expect(chip()).toBe('3 waiting to sync'));
    app.online.value = false;
    await waitFor(() => expect(chip()).toBe('3 waiting for signal'));
  });
});

describe('S3 new ticket', () => {
  it('Save stays off until a garment is picked, then saves and opens the ticket', async () => {
    const { repo, app } = await boot('/new');
    expect(screen.getByText(/^No\. [0-9A-Z]{4}$/)).toBeTruthy();
    expect((screen.getByRole('button', { name: 'Save' }) as HTMLButtonElement).disabled).toBe(true);
    click('Trousers');
    fireEvent.input(screen.getByLabelText('Label'), { target: { value: 'Navy suit' } });
    click('Save');
    await waitFor(() => expect(repo.tickets()).toHaveLength(1));
    expect(repo.tickets()[0]).toMatchObject({ garment: 'trousers', label: 'Navy suit', dueDate: '2026-11-24' });
    expectCounted(app, 'ticket_new_start');
    expectCounted(app, 'ticket_new_end');
    await waitFor(() => expect(screen.getByText('Write the first fitting note.')).toBeTruthy());
  });
  it('a label over 60 characters is cut with the count shown', async () => {
    await boot('/new');
    fireEvent.input(screen.getByLabelText('Label'), { target: { value: 'x'.repeat(65) } });
    expect((screen.getByLabelText('Label') as HTMLInputElement).value).toHaveLength(60);
    expect(screen.getByText('Cut at 60 characters (65).')).toBeTruthy();
  });
  it('Save and write the note opens fitting 1', async () => {
    await boot('/new');
    click('Dress');
    click('Save and write the note');
    await waitFor(() => expect(screen.getByRole('heading', { name: 'Fitting 1' })).toBeTruthy());
  });
  it('Cancel saves nothing', async () => {
    const { repo } = await boot('/new');
    click('Skirt');
    click('Cancel');
    expect(repo.tickets()).toHaveLength(0);
  });
});
