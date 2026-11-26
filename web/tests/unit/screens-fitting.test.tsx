// S4 ticket, S5 note, S6 review, S7 line editor: the by hand path and the pin answers.
import { describe, expect, it } from 'vitest';
import { fireEvent, screen, waitFor, within } from '@testing-library/preact';
import { boot, expectCounted } from './helpers';
import type { Work } from '../../src/data/work';

const click = (name: string | RegExp) => fireEvent.click(screen.getByRole('button', { name }));

async function withTicket(w: Work) {
  await w.newTicket({ garment: 'trousers', label: 'Navy suit', dueDate: '2026-11-24', rush: false });
}

describe('S4 ticket', () => {
  it('empty: the map with no markers and New fitting', async () => {
    const { repo } = await boot('/queue', withTicket);
    const tk = repo.tickets()[0];
    window.location.hash = `/t/${tk.id}`;
    await waitFor(() => expect(screen.getByText('Write the first fitting note.')).toBeTruthy());
    expect(screen.getByTestId('garment-map').querySelectorAll('circle').length).toBe(0);
    expect((screen.getByRole('button', { name: 'Compare' }) as HTMLButtonElement).disabled).toBe(true);
    expect((screen.getByRole('button', { name: 'Approve' }) as HTMLButtonElement).disabled).toBe(true);
  });
  it('a missing ticket says so with Back to queue', async () => {
    await boot('/t/01JDXXXXXXXXXXXXXXXXXXXXXX');
    expect(screen.getByText('This ticket could not be opened.')).toBeTruthy();
    click('Back to queue');
    await waitFor(() => expect(screen.getByRole('heading', { name: 'Queue' })).toBeTruthy());
  });
});

describe('S5 note to S6 review, by hand', () => {
  it('types a note, adds lines by hand, answers the boxed sentence, confirms, and the ticket shows the line', async () => {
    const { repo, app } = await boot('/queue', withTicket);
    const tk = repo.tickets()[0];
    window.location.hash = `/t/${tk.id}`;
    await waitFor(() => screen.getByText('Write the first fitting note.'));
    click('New fitting');
    await waitFor(() => screen.getByRole('heading', { name: 'Fitting 1' }));
    expect((screen.getByRole('button', { name: 'Read note' }) as HTMLButtonElement).disabled).toBe(true);
    const box = screen.getByRole('textbox', { name: 'Fitting 1' });
    fireEvent.input(box, { target: { value: 'Shorten left leg 2 cm. Customer is picky.' } });
    expect(screen.getByText('41 / 2000')).toBeTruthy();
    click('Add lines by hand');
    await waitFor(() => screen.getByRole('heading', { name: 'Review lines' }));
    expect(screen.getAllByTestId('boxed')).toHaveLength(2);
    expect((screen.getByRole('button', { name: 'Confirm lines' }) as HTMLButtonElement).disabled).toBe(true);
    // The second sentence is a remark.
    fireEvent.click(within(screen.getAllByTestId('boxed')[1]).getByRole('button', { name: 'It is a remark' }));
    // The first sentence gets a line by hand.
    fireEvent.click(within(screen.getAllByTestId('boxed')[0]).getByRole('button', { name: 'Add line' }));
    await waitFor(() => screen.getByRole('dialog', { name: 'Line' }));
    fireEvent.change(screen.getByLabelText('Part'), { target: { value: 'leg_hem' } });
    fireEvent.change(screen.getByLabelText('Do'), { target: { value: 'shorten' } });
    click('Save');
    expect(screen.getByText('Type the amount')).toBeTruthy();
    expect(screen.getByText('Pick a side')).toBeTruthy();
    fireEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Left' }));
    fireEvent.input(screen.getByLabelText('Amount'), { target: { value: '2' } });
    fireEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'cm' }));
    click('Save');
    await waitFor(() => expect(screen.queryByRole('dialog')).toBeNull());
    expect(screen.getByText('1 line. 0 pins left. 0 dropped.')).toBeTruthy();
    expect(screen.queryAllByTestId('boxed')).toHaveLength(0);
    click('Confirm lines');
    await waitFor(() => expect(repo.fittings(tk.id)[0].status).toBe('confirmed'));
    await waitFor(() => expect(screen.getByText('Shorten the left leg hem by 2 cm.')).toBeTruthy());
    expectCounted(app, 'lines_confirm_start');
    expectCounted(app, 'lines_confirm_end');
    expect(repo.ticket(tk.id)!.remarks).toEqual(['Customer is picky.']);
    expect(screen.getByTestId('garment-map').querySelectorAll('circle').length).toBe(1);
  });
  it('a red pin chip answers the pin: a missing side gets Left', async () => {
    const { repo, work, app } = await boot('/queue', withTicket);
    const tk = repo.tickets()[0];
    let f = work.newFitting(tk, 'Shorten leg 2 cm.');
    const c = f.review.clauses[0];
    f = work.putLine(f, { part: 'leg_hem', op: 'shorten', side: 'none', amount: 2, unit: 'cm', basis: 'unstated', quoteStart: c.start, quoteEnd: c.end });
    await work.saveFitting(tk, f);
    window.location.hash = `/t/${tk.id}/review/${f.id}`;
    await waitFor(() => screen.getByText('Which side?'));
    expect(screen.getByText('1 line. 1 pin left. 0 dropped.')).toBeTruthy();
    click('Left');
    await waitFor(() => expect(screen.getByText('1 line. 0 pins left. 0 dropped.')).toBeTruthy());
    expect(repo.fittings(tk.id)[0].lines[0].side).toBe('left');
    expectCounted(app, 'pin_shown');
    expectCounted(app, 'pin_answered');
  });
  it('Remove strikes the line out and keeps it in the record', async () => {
    const { repo, work } = await boot('/queue', withTicket);
    const tk = repo.tickets()[0];
    let f = work.newFitting(tk, '');
    f = work.putLine(f, { part: 'waist', op: 'take_in', side: 'none', amount: 1, unit: 'cm', basis: 'unstated' });
    await work.saveFitting(tk, f);
    window.location.hash = `/t/${tk.id}/review/${f.id}`;
    await waitFor(() => screen.getByTestId('line-card'));
    click('Remove');
    await waitFor(() => expect(screen.getByTestId('line-card').classList.contains('struck')).toBe(true));
    expect(repo.fittings(tk.id)[0].lines[0].status).toBe('rejected');
  });
  it('Back on a note with text asks Keep or Discard; Discard removes the draft', async () => {
    const { repo, work } = await boot('/queue', withTicket);
    const tk = repo.tickets()[0];
    const f = work.newFitting(tk, '');
    await work.saveFitting(tk, f);
    window.location.hash = `/t/${tk.id}/note/${f.id}`;
    await waitFor(() => screen.getByRole('heading', { name: 'Fitting 1' }));
    fireEvent.input(screen.getByRole('textbox', { name: 'Fitting 1' }), { target: { value: 'Take in waist 1 cm.' } });
    click('Back');
    await waitFor(() => screen.getByRole('dialog', { name: 'Keep this note?' }));
    click('Discard');
    await waitFor(() => expect(repo.fittings(tk.id)).toHaveLength(0));
  });
  it('the note stops at 2000 characters and says to split it', async () => {
    const { repo, work } = await boot('/queue', withTicket);
    const tk = repo.tickets()[0];
    const f = work.newFitting(tk, '');
    await work.saveFitting(tk, f);
    window.location.hash = `/t/${tk.id}/note/${f.id}`;
    await waitFor(() => screen.getByRole('heading', { name: 'Fitting 1' }));
    fireEvent.input(screen.getByRole('textbox', { name: 'Fitting 1' }), { target: { value: 'a'.repeat(2100) } });
    expect(screen.getByText('Split a very long note into two fittings.')).toBeTruthy();
    expect(screen.getByText('2000 / 2000')).toBeTruthy();
  });
  it('no model and no signal: the who line says to add lines by hand', async () => {
    const { repo, work } = await boot('/queue', withTicket, { online: false });
    const tk = repo.tickets()[0];
    const f = work.newFitting(tk, '');
    await work.saveFitting(tk, f);
    window.location.hash = `/t/${tk.id}/note/${f.id}`;
    await waitFor(() => expect(screen.getByText('No model and no signal. Add lines by hand.')).toBeTruthy());
  });
});

it('offers the downloadable model for a private fitting note', async () => {
  const { app, repo, work } = await boot('/queue', withTicket, { online: false });
  const ticket = repo.tickets()[0];
  const fitting = work.newFitting(ticket, '');
  await work.saveFitting(ticket, fitting);
  app.gate.value = { kind: 'canDownload' };
  window.location.hash = `/t/${ticket.id}/note/${fitting.id}`;
  await waitFor(() => expect(screen.getByRole('button', { name: 'Get the model' })).toBeTruthy());
});
