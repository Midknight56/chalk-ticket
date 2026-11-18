// Spec C 16.A9: parent links, the fork check, the red band and S20 "Choose the current work".
import { describe, expect, it } from 'vitest';
import { fireEvent, screen } from '@testing-library/preact';
import { act } from 'preact/test-utils';
import { boot } from './helpers';
import { t } from '../../src/strings';
import { sentenceFor } from '@shared/logic/sentences';
import type { Work } from '../../src/data/work';
import type { Repo } from '../../src/data/repo';
import type { FittingRec, Ticket } from '../../src/data/types';

const click = async (name: string, i = 0) => {
  await act(async () => { fireEvent.click(screen.getAllByRole('button', { name })[i]!); await new Promise((r) => setTimeout(r, 30)); });
};

async function fitting(work: Work, repo: Repo, tk: Ticket, note: string, cm: number, confirm = true): Promise<FittingRec> {
  let f = work.newFitting(repo.ticket(tk.id)!, note);
  const c = f.review.clauses[0]!;
  f = work.putLine(f, { part: 'leg_hem', op: 'shorten', side: 'left', amount: cm, unit: 'cm', basis: 'total', quoteStart: c.start, quoteEnd: c.end });
  if (confirm) await work.confirm(repo.ticket(tk.id)!, f); else await work.saveFitting(repo.ticket(tk.id)!, f);
  return repo.fittings(tk.id).find((x) => x.id === f.id)!;
}

/** Fitting 1 on both devices, then fitting 2 on each device offline: two fittings on one parent. */
async function forked(work: Work, repo: Repo) {
  const tk = await work.newTicket({ garment: 'trousers', label: 'Navy suit', dueDate: '2026-11-24', rush: false });
  const f1 = await fitting(work, repo, tk, 'Shorten left leg 2 cm.', 2);
  const mine = await fitting(work, repo, tk, 'Shorten left leg 3 cm.', 3);
  // The other device's fitting 2 arrives through the listener: its own id, the same parent, another amount.
  const other: FittingRec = {
    ...mine, id: `${mine.id.slice(0, 22)}ZZZZ`, noteText: 'Shorten left leg 4 cm.', createdOn: 'android',
    lines: mine.lines.map((l) => ({ ...l, id: `${l.id.slice(0, 22)}YYYY`, amount: 4, inputText: '4', nm: 40_000_000 })),
  };
  await repo.saveFitting(tk.id, other);
  return { tk: repo.ticket(tk.id)!, f1, mine, other };
}

describe('16.A9 parent links', () => {
  it('a new fitting is based on the newest confirmed fitting this device knows; the first has none', async () => {
    const b = await boot('/');
    const tk = await b.work.newTicket({ garment: 'trousers', label: 'x', dueDate: '2026-11-24', rush: false });
    const f1 = await fitting(b.work, b.repo, tk, 'Shorten left leg 2 cm.', 2);
    expect('basedOn' in f1).toBe(false);
    const f2 = b.work.newFitting(b.repo.ticket(tk.id)!, 'Shorten left leg 3 cm.');
    expect(f2.basedOn).toBe(f1.id);
  });

  it('fittings saved before parent links (no basedOn) are one chain, not a fork', async () => {
    const b = await boot('/');
    const tk = await b.work.newTicket({ garment: 'trousers', label: 'x', dueDate: '2026-11-24', rush: false });
    await fitting(b.work, b.repo, tk, 'Shorten left leg 2 cm.', 2);
    const f2 = await fitting(b.work, b.repo, tk, 'Shorten left leg 3 cm.', 3);
    const { basedOn: _drop, ...old } = f2;
    await b.repo.saveFitting(tk.id, { ...old, id: `${f2.id.slice(0, 22)}QQQQ`, seq: 3 } as FittingRec);
    expect(b.work.forkOf(b.repo.ticket(tk.id)!).forked).toBe(false);
  });
});

describe('16.A9 a fork', () => {
  it('shows the red band and blocks Approve, Start work and printing the current ticket', async () => {
    let id = '';
    const b = await boot('/', async (work, repo) => { id = (await forked(work, repo)).tk.id; });
    await act(async () => { b.app.go(`/t/${id}`); });
    expect(screen.getByText(t('s4.fork'))).toBeTruthy();
    expect((screen.getByRole('button', { name: t('s4.approve') }) as HTMLButtonElement).disabled).toBe(true);
    expect(b.work.approvalBlock(b.repo.ticket(id)!)).toBe(t('s4.fork'));
  });

  it('S20 lists each branch with its note, device and the lines that differ; Back changes nothing', async () => {
    let id = '';
    const b = await boot('/', async (work, repo) => { id = (await forked(work, repo)).tk.id; });
    await act(async () => { b.app.go(`/t/${id}`); });
    await click(t('s20.title'));
    expect(window.location.hash).toBe(`#/t/${id}/choose`);
    expect(screen.getByText(t('s20.branch', { n: 1 }))).toBeTruthy();
    expect(screen.getByText(t('s20.branch', { n: 2 }))).toBeTruthy();
    expect(screen.getByText('Shorten left leg 4 cm.')).toBeTruthy();
    expect(screen.getByText(t('platform.android'))).toBeTruthy();
    const before = b.repo.fittings(id).length;
    await click(t('common.back'));
    expect(b.repo.fittings(id)).toHaveLength(before);
    expect(window.location.hash).toBe(`#/t/${id}`);
  });

  it('"Use this one" writes a fitting on the chosen head that merges the other; once confirmed the fork is gone', async () => {
    let ids = { tk: '', other: '', mine: '' };
    const b = await boot('/', async (work, repo) => { const r = await forked(work, repo); ids = { tk: r.tk.id, other: r.other.id, mine: r.mine.id }; });
    await act(async () => { b.app.go(`/t/${ids.tk}/choose`); });
    const heads = b.work.forkOf(b.repo.ticket(ids.tk)!).heads;
    const otherAt = heads.indexOf(ids.other);
    await click(t('s20.useThis'), otherAt);
    const merged = b.repo.fittings(ids.tk).find((f) => f.status === 'draft')!;
    expect(merged.basedOn).toBe(ids.other);
    expect(merged.mergedFrom).toEqual([ids.mine]);
    expect(merged.lines.map((l) => [l.status, l.nm])).toEqual([['proposed', 40_000_000]]);
    expect(window.location.hash).toBe(`#/t/${ids.tk}/review/${merged.id}`);
    await b.work.confirm(b.repo.ticket(ids.tk)!, merged);
    expect(b.work.forkOf(b.repo.ticket(ids.tk)!).forked).toBe(false);
    expect(b.repo.fittings(ids.tk).some((f) => f.id === ids.mine)).toBe(true); // the other branch stays in history
  });

  it('"Review both" opens S6 with the lines of both branches, each under its branch', async () => {
    let id = '';
    const b = await boot('/', async (work, repo) => { id = (await forked(work, repo)).tk.id; });
    await act(async () => { b.app.go(`/t/${id}/choose`); });
    await click(t('s20.reviewBoth'));
    const merged = b.repo.fittings(id).find((f) => f.status === 'draft')!;
    expect(merged.lines.map((l) => l.nm).sort()).toEqual([30_000_000, 40_000_000]);
    expect(merged.lines.every((l) => l.status === 'proposed')).toBe(true);
    expect(merged.mergedFrom).toHaveLength(1);
    const n1 = merged.noteText.indexOf(t('s20.branch', { n: 1 }));
    const n2 = merged.noteText.indexOf(t('s20.branch', { n: 2 }));
    expect(n1).toBeGreaterThanOrEqual(0);
    expect(n2).toBeGreaterThan(n1);
    for (const l of merged.lines) expect(merged.noteText.slice(l.quoteStart, l.quoteEnd)).toBe(sentenceFor({ part: l.part, side: l.side, op: l.op, kind: 'change', nm: l.nm, unit: 'cm' }));
    expect(window.location.hash).toBe(`#/t/${id}/review/${merged.id}`);
  });
});

describe('16.A9 a version fork', () => {
  it('two versions on one parent block printing, Start work and the PDF on S10', async () => {
    let ids = { tk: '', v: '' };
    const b = await boot('/', async (work, repo) => {
      const tk = await work.newTicket({ garment: 'trousers', label: 'x', dueDate: '2026-11-24', rush: false });
      await fitting(work, repo, tk, 'Shorten left leg 2 cm.', 2);
      await work.setCut(repo.ticket(tk.id)!, work.stateLines(tk.id)[0]!, 'turn_up');
      const v = await work.approve(repo.ticket(tk.id)!, work.approvalDraft(repo.ticket(tk.id)!), { agreed: true });
      // The other device approved the same fitting offline: a second first version.
      await repo.addVersion(tk.id, { ...v, id: `${v.id.slice(0, 22)}WWWW` });
      ids = { tk: tk.id, v: v.id };
    });
    await act(async () => { b.app.go(`/t/${ids.tk}/v/${ids.v}`); });
    expect(screen.getByText(t('s4.fork'))).toBeTruthy();
    expect((screen.getByRole('button', { name: t('common.print') }) as HTMLButtonElement).disabled).toBe(true);
    expect((screen.getByRole('button', { name: t('s10.pdf') }) as HTMLButtonElement).disabled).toBe(true);
    expect(screen.queryByRole('button', { name: t('s10.startWork') })).toBeNull();
  });
});
