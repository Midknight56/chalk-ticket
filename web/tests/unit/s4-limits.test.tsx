// Spec C S4 build list (CH-PARITY "Build on web and Android"): Renumber (R17), the work changed sheet (16.A2 "New
// fitting after work starts"), the linked ticket at 20 fittings and 50 versions (16.A15 S4 and S9), and the
// incomplete cache block (16.A15 S4/S6).
import { describe, expect, it } from 'vitest';
import { fireEvent, screen } from '@testing-library/preact';
import { act } from 'preact/test-utils';
import { boot } from './helpers';
import { t } from '../../src/strings';
import type { Work } from '../../src/data/work';
import type { Repo } from '../../src/data/repo';
import type { Ticket } from '../../src/data/types';

/** A ticket with `n` confirmed fittings, each one line. */
async function fitted(work: Work, repo: Repo, n: number, label = 'Navy suit'): Promise<Ticket> {
  let tk = await work.newTicket({ garment: 'trousers', label, dueDate: '2026-11-24', rush: false });
  for (let i = 0; i < n; i++) {
    let f = work.newFitting(tk, `Shorten left leg ${i + 1} cm.`);
    const c = f.review.clauses[0]!;
    f = work.putLine(f, { part: 'leg_hem', op: 'shorten', side: 'left', amount: i + 1, unit: 'cm', basis: 'total', quoteStart: c.start, quoteEnd: c.end });
    tk = await work.confirm(tk, f);
  }
  return repo.ticket(tk.id)!;
}

/** Approves the ticket once, then adds copies of that version up to `n` versions. */
async function approved(work: Work, repo: Repo, n: number): Promise<Ticket> {
  let tk = await fitted(work, repo, 1);
  await work.setCut(tk, work.stateLines(tk.id)[0]!, 'turn_up');
  tk = repo.ticket(tk.id)!;
  const v = await work.approve(tk, work.approvalDraft(tk), { agreed: true });
  for (let i = 2; i <= n; i++) await repo.addVersion(tk.id, { ...v, id: `${v.id.slice(0, 20)}${String(i).padStart(6, '0')}`, n: i });
  return repo.ticket(tk.id)!;
}

const click = async (name: string) => {
  await act(async () => { fireEvent.click(screen.getByRole('button', { name })); await new Promise((r) => setTimeout(r, 30)); });
};

describe('S4 Renumber (rule R17)', () => {
  it('shows only on the later of two open tickets with the same number, and draws a new number', async () => {
    let first = '', later = '';
    const b = await boot('/', async (work, repo) => {
      const a = await work.newTicket({ garment: 'trousers', label: 'A', dueDate: '2026-11-24', rush: false, number: '7K3Q' });
      const c = await work.newTicket({ garment: 'jacket', label: 'B', dueDate: '2026-11-25', rush: false, number: '7K3Q' });
      await repo.saveTicket({ ...c, createdAt: new Date(Date.parse(a.createdAt) + 60_000).toISOString() }); // made a minute later
      first = a.id; later = c.id;
    });
    await act(async () => { b.app.go(`/t/${first}`); });
    await click(t('s4.moreActions'));
    expect(screen.queryByRole('button', { name: t('s4.menu.renumber') })).toBeNull();
    await act(async () => { b.app.go(`/t/${later}`); });
    await click(t('s4.moreActions'));
    await click(t('s4.menu.renumber'));
    const n = b.repo.ticket(later)!.number;
    expect(n).not.toBe('7K3Q');
    expect(n).toMatch(/^[0-9BCDFGHJKMNPQRSTVWXYZ]{4}$/);
    expect(b.repo.ticket(first)!.number).toBe('7K3Q');
  });
});

describe('S4 New fitting after work starts (16.A2)', () => {
  async function inWork() {
    let id = '';
    const b = await boot('/', async (work, repo) => {
      const tk = await approved(work, repo, 1);
      await work.setState(tk, 'in_work');
      id = tk.id;
    });
    await act(async () => { b.app.go(`/t/${id}`); });
    await click(t('s4.newFitting'));
    expect(screen.getByText(t('s4.workChanged.ask'))).toBeTruthy();
    return { b, id };
  }

  it('"No work done" makes a revision on this ticket and stales the old work order', async () => {
    const { b, id } = await inWork();
    await click(t('s4.workChanged.no'));
    expect(b.repo.fittings(id).filter((f) => f.status === 'draft')).toHaveLength(1);
    expect(b.repo.ticket(id)!.stale).toBe(true);
    expect(window.location.hash).toContain(`/t/${id}/note/`);
  });

  it('"Garment has changed" starts a linked ticket with the intake fields and customer only', async () => {
    const { b, id } = await inWork();
    const before = b.repo.tickets().length;
    await click(t('s4.workChanged.yes'));
    const linked = b.repo.tickets().find((x) => x.previousTicketId === id)!;
    expect(b.repo.tickets()).toHaveLength(before + 1);
    expect(linked.garment).toBe('trousers');
    expect(b.repo.fittings(linked.id)).toHaveLength(0);
    expect(b.repo.fittings(id).filter((f) => f.status === 'draft')).toHaveLength(0);
    expect(b.repo.ticket(id)!.stale).toBe(false);
  });
});

describe('S4 and S9 caps (16.A15)', () => {
  it('at 20 confirmed fittings New fitting becomes "Continue on a linked ticket"', async () => {
    let id = '';
    const b = await boot('/', async (work, repo) => { id = (await fitted(work, repo, 20)).id; });
    await act(async () => { b.app.go(`/t/${id}`); });
    expect(screen.queryByRole('button', { name: t('s4.newFitting') })).toBeNull();
    await click(t('s4.linkedFull'));
    expect(b.repo.tickets().some((x) => x.previousTicketId === id)).toBe(true);
  });

  it('at 50 versions approval stops and S9 offers "Continue on a linked ticket"', async () => {
    let id = '';
    const b = await boot('/', async (work, repo) => {
      const tk = await approved(work, repo, 50);
      await fitted(work, repo, 0);
      let f = work.newFitting(tk, 'Shorten left leg 3 cm.');
      const c = f.review.clauses[0]!;
      f = work.putLine(f, { part: 'leg_hem', op: 'shorten', side: 'left', amount: 3, unit: 'cm', basis: 'total', quoteStart: c.start, quoteEnd: c.end });
      await work.confirm(repo.ticket(tk.id)!, f);
      id = tk.id;
    });
    expect(b.work.approvalBlock(b.repo.ticket(id)!)).toBe(t('s4.linkedFull'));
    await act(async () => { b.app.go(`/t/${id}/approve`); });
    await click(t('s4.linkedFull'));
    expect(b.repo.tickets().some((x) => x.previousTicketId === id)).toBe(true);
  });
});

describe('S4/S6 incomplete cache (16.A15)', () => {
  it('a ticket whose fittings are not all on this device says so and cannot be approved', async () => {
    let id = '';
    const b = await boot('/', async (work, repo) => {
      const tk = await fitted(work, repo, 1);
      await repo.saveTicket({ ...tk, fittingCount: 2 }); // the summary arrived; one fitting did not yet
      id = tk.id;
    });
    await act(async () => { b.app.go(`/t/${id}`); });
    expect(screen.getByText(t('s4.notCached'))).toBeTruthy();
    expect((screen.getByRole('button', { name: t('s4.approve') }) as HTMLButtonElement).disabled).toBe(true);
    expect(b.work.approvalBlock(b.repo.ticket(id)!)).toBe(t('s4.notCached'));
  });
});
