import { expect, it } from 'vitest';
import { fireEvent, screen, waitFor } from '@testing-library/preact';
import { boot } from './helpers';

it('does not ask Which words after editing the only skirt hem line', async () => {
  const note = 'Shorten hem 6 cm.';
  let tid = '', fid = '';
  const { repo } = await boot('/queue', async (work) => {
    const ticket = await work.newTicket({ garment: 'skirt', label: '', dueDate: '2026-11-24', rush: false });
    const fitting = work.newFitting(ticket, note);
    const draft = work.putLine(fitting, {
      part: 'leg_hem', op: 'shorten', side: 'none', amount: 6, unit: 'cm', basis: 'unstated',
      quoteStart: 0, quoteEnd: note.length - 1,
    });
    draft.lines[0] = { ...draft.lines[0], origin: 'device', sourceClauseIds: [fitting.review.clauses[0].id] };
    await work.saveFitting(ticket, { ...draft, readBy: 'device' });
    tid = ticket.id;
    fid = fitting.id;
  });

  window.location.hash = `/t/${tid}/review/${fid}`;
  fireEvent.click(await screen.findByRole('button', { name: 'Edit' }));
  fireEvent.change(screen.getByRole('combobox', { name: 'Part' }), { target: { value: 'hem' } });
  fireEvent.click(screen.getByRole('button', { name: 'Save' }));

  await waitFor(() => expect(screen.queryByRole('combobox', { name: 'Part' })).toBeNull());
  const fitting = repo.fittings(tid)[0];
  expect(fitting.lines.map((line) => line.part)).toEqual(['hem']);
  expect(screen.queryByText('Which words?')).toBeNull();
  expect(fitting.lines[0].sourceClauseIds).toEqual([fitting.review.clauses[0].id]);
  expect(fitting.review.clauses[0].lineIds).toEqual([fitting.lines[0].id]);
});
