// R-10 (spec 16.A17, line 4139): the label, due date, garment or ticket number changed after approval. The old paper
// keeps its snapshot; the current work needs a new approval: the ticket goes out of date with its own words, and the
// approved paper can no longer be printed as the current ticket.
import { describe, expect, it } from 'vitest';
import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { screen, waitFor } from '@testing-library/preact';
import { boot } from './helpers';
import { seed } from '../../src/dev/seed';
import { t } from '../../src/strings';

async function start() {
  let s!: Awaited<ReturnType<typeof seed>>;
  const b = await boot('/queue', async (work, repo) => { s = await seed({ work, repo }); });
  return { ...b, s };
}

describe('R-10 details changed after approval', { timeout: 20_000 }, () => {
  it('a new label on an approved ticket needs a new approval; the version keeps its snapshot', async () => {
    const { work, repo, s } = await start();
    const before = repo.ticket(s.approved.id)!;
    expect(before.stale).toBe(false);
    const v = repo.versions(before.id).find((x) => x.id === before.currentVersionId)!;
    const snap = { ...v.ticketSnapshot };
    await work.editTicket(before, { label: 'Hem for the wedding' });
    const after = repo.ticket(before.id)!;
    expect(after.label).toBe('Hem for the wedding');
    expect(after.stale).toBe(true);
    expect(after.state).toBe('fitted');
    expect(repo.versions(before.id).find((x) => x.id === v.id)!.ticketSnapshot).toEqual(snap);
  });

  it('a new due date and a new number each need a new approval too', async () => {
    const { work, repo, s } = await start();
    await work.editTicket(repo.ticket(s.approved.id)!, { dueDate: '2026-12-24' });
    expect(repo.ticket(s.approved.id)!.stale).toBe(true);
    const b2 = await start();
    await b2.work.setState(b2.repo.ticket(b2.s.approved.id)!, 'in_work');
    const inWork = b2.repo.ticket(b2.s.approved.id)!;
    expect(inWork.stale).toBe(false);
    // Renumber (the one way a number changes) saves through afterDetails; the test number picker cannot make a
    // second free number here, so the rule is checked with the new number directly.
    const next = b2.work.afterDetails(inWork, { ...inWork, number: 'K7Q2' });
    expect(next.stale).toBe(true);
    expect(next.state).toBe('fitted');
    const src = readFileSync(join(process.cwd(), 'src/data/work.ts'), 'utf8');
    expect(src).toContain('return save(work.afterDetails(tk, { ...tk, number: work.freeNumber() }));');
  });

  it('saving the same details changes nothing, and a draft ticket has no approval to lose', async () => {
    const { work, repo, s } = await start();
    const tk = repo.ticket(s.approved.id)!;
    await work.editTicket(tk, { garment: tk.garment, label: tk.label, dueDate: tk.dueDate, rush: tk.rush });
    expect(repo.ticket(tk.id)!.stale).toBe(false);
    expect(repo.ticket(tk.id)!.state).toBe('approved');
    await work.editTicket(repo.ticket(s.draft.id)!, { label: 'New words' });
    expect(repo.ticket(s.draft.id)!.stale).toBe(false);
  });

  it('the ticket says its details changed and offers Approve; the old paper cannot print as current', async () => {
    const { work, repo, s } = await start();
    await work.editTicket(repo.ticket(s.approved.id)!, { label: 'Hem for the wedding' });
    window.location.hash = `/t/${s.approved.id}`;
    await waitFor(() => screen.getByText(t('s4.detailsChanged')));
    expect(screen.queryByText(t('pin.R13'))).toBeNull();
    const vid = repo.ticket(s.approved.id)!.currentVersionId!;
    window.location.hash = `/t/${s.approved.id}/v/${vid}`;
    await waitFor(() => screen.getByText(t('s10.outOfDate')));
    expect((screen.getByRole('button', { name: t('common.print') }) as HTMLButtonElement).disabled).toBe(true);
  });
});
