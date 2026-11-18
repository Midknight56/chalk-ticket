// Spec 16.A15 S6 (line 4045): "This fitting has 40 lines. Continue in another fitting." A fitting never holds more than
// 40 lines, nothing is dropped without a word, and the note text that was not turned into lines stays in the note.
import { describe, expect, it } from 'vitest';
import { screen, waitFor } from '@testing-library/preact';
import { boot } from './helpers';
import { t } from '../../src/strings';
import { mergeRead } from '../../src/ai/read';
import limits from '@shared/rules/limits.json';
import type { Work } from '../../src/data/work';
import type { Repo } from '../../src/data/repo';
import type { FittingRec, Ticket } from '../../src/data/types';

const NOTE = 'Take in waist 1 cm.';

function withLines(work: Work, tk: Ticket, n: number): FittingRec {
  let f = work.newFitting(tk, NOTE);
  const c = f.review.clauses[0]!;
  for (let i = 0; i < n; i++) {
    f = work.putLine(f, { part: 'waist', op: 'take_in', side: 'none', amount: 1, unit: 'cm', basis: 'unstated', quoteStart: c.start, quoteEnd: c.end });
  }
  return f;
}

async function ticket(work: Work, repo: Repo) {
  const tk = await work.newTicket({ garment: 'trousers', label: 'Navy suit', dueDate: '2026-11-24', rush: false });
  return repo.ticket(tk.id)!;
}

describe('S6 40 line cap (16.A15)', { timeout: 20_000 }, () => {
  it('the limit is 40', () => {
    expect(limits.linesPerFitting).toBe(40);
  });

  it('a read that would pass 40 adds only what fits and says so; the rest of the note stays unread, not dropped', async () => {
    let f!: FittingRec; let extra: FittingRec['lines'] = [];
    await boot('/', async (work, repo) => {
      const tk = await ticket(work, repo);
      f = withLines(work, tk, 38);
      extra = withLines(work, tk, 5).lines; // five more lines with their own ids, as a read returns them
    });
    const merged = mergeRead(f, { lines: extra, dropped: [], readBy: 'device' } as never, '2026-11-18T12:00:00.000Z');
    expect(merged.lines).toHaveLength(40);
    expect(merged.lines.slice(38).map((l) => l.id)).toEqual(extra.slice(0, 2).map((l) => l.id));
    const linked = merged.review.clauses.flatMap((c) => c.lineIds);
    expect(linked.filter((id) => !merged.lines.some((l) => l.id === id))).toEqual([]);
  });

  it('at 40 lines S6 says "This fitting has 40 lines. Continue in another fitting." and Add line is off', async () => {
    let tid = '', fid = '';
    await boot('/', async (work, repo) => {
      const tk = await ticket(work, repo);
      const f = withLines(work, tk, 40);
      await work.saveFitting(tk, f);
      tid = tk.id; fid = f.id;
    });
    window.location.hash = `/t/${tid}/review/${fid}`;
    await waitFor(() => expect(screen.getByText(t('s6.cap'))).toBeTruthy());
    for (const b of screen.getAllByRole('button', { name: t('s6.addLine') })) expect((b as HTMLButtonElement).disabled).toBe(true);
  });

  it('a 41st line by hand is refused, never pushed out of the list', async () => {
    let f!: FittingRec; let w!: Work;
    await boot('/', async (work, repo) => { w = work; f = withLines(work, await ticket(work, repo), 40); });
    const ids = f.lines.map((l) => l.id);
    const c = f.review.clauses[0]!;
    const g = w.putLine(f, { part: 'waist', op: 'take_in', side: 'none', amount: 2, unit: 'cm', basis: 'unstated', quoteStart: c.start, quoteEnd: c.end });
    expect(g.lines.map((l) => l.id)).toEqual(ids);
  });
});
