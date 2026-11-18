// S6 "Read again" (16.A1 step 12): the new lines wait beside the old ones until "Use new lines"; lines the tailor
// added, edited, confirmed or removed are never overwritten.
import { describe, expect, it, vi } from 'vitest';
import { fireEvent, screen } from '@testing-library/preact';
import { act } from 'preact/test-utils';
import { boot } from './helpers';
import { t } from '../../src/strings';
import { useNewLines, type ReadResult } from '../../src/ai/read';
import type { FittingRec } from '../../src/data/types';
import type { Line } from '@shared/logic/types';

const line = (id: string, over: Partial<Line> = {}): Line => ({
  id, part: 'waist', op: 'take_in', side: 'both', amount: 2, unit: 'cm', basis: 'unstated', quote: 'Take in waist 2 cm',
  quoteStart: 0, quoteEnd: 18, status: 'proposed', origin: 'cloud', sourceClauseIds: ['c1'], ...over,
} as Line);

describe('useNewLines', () => {
  it('replaces only untouched model proposals; keeps by hand, edited, confirmed and removed lines and the clause marks', () => {
    const f = {
      id: 'f1', lines: [line('old'), line('mine', { origin: 'manual' }), line('fixed', { status: 'edited' }), line('gone', { status: 'rejected' })],
      review: { noteDigest: 'd', clauses: [{ id: 'c1', start: 0, end: 18, decision: 'work_shown', lineIds: ['old', 'mine', 'fixed', 'gone'] }] },
      dropped: [{ quote: 'old drop', reason: 'no_quote' }], readBy: 'cloud',
    } as unknown as FittingRec;
    const r: ReadResult = { lines: [line('new')], dropped: [], readBy: 'cloud', models: [], next: null };
    const out = useNewLines(f, r, '2026-11-18T10:00:00.000Z');
    expect(out.lines.map((l) => l.id)).toEqual(['mine', 'fixed', 'gone', 'new']);
    expect(out.review.clauses[0]).toMatchObject({ decision: 'work_shown', lineIds: ['mine', 'fixed', 'gone', 'new'] });
    expect(out.dropped).toEqual([]);
  });
});

describe('S6 Read again in the app', () => {
  it('keeps the old lines until Use new lines, then shows the new ones', async () => {
    const { createFakeBackend } = await import('@kit/testing');
    const { startAi } = await import('../../src/ai/setup');
    localStorage.clear();
    let tid = '', fid = '';
    const b = await boot('/', async (w) => {
      const tk = await w.newTicket({ garment: 'trousers', label: '', dueDate: '2026-11-20', rush: false });
      const f = w.newFitting(tk, 'Take in waist 2 cm.');
      await w.saveFitting(tk, f);
      tid = tk.id; fid = f.id;
    });
    const backend = createFakeBackend();
    backend.setDeviceState('unavailable');
    const answer = (amount: number) => ({ text: JSON.stringify({ lines: [{ part: 'waist', op: 'take_in', side: 'both', amount, unit: 'cm', basis: 'unstated', quote: 'Take in waist 2 cm' }] }) });
    backend.answer(/./, [answer(2), answer(2)]);
    const setup = startAi(b.app, { backend, source: { fetchAndActivate: async () => true, getString: (k: string) => (k === 'cloud_enabled' ? 'true' : undefined), hasFetched: () => true }, languageModel: undefined });
    await vi.waitFor(() => expect(b.app.cloudAllowed.value).toBe(true));
    b.app.consent.subscribe((c) => c?.answer('send'));
    const amounts = () => b.repo.fittings(tid).find((x) => x.id === fid)!.lines.map((l) => l.amount);
    const ids = () => b.repo.fittings(tid).find((x) => x.id === fid)!.lines.map((l) => l.id);
    setup.hooks.startRead(tid, fid);
    await vi.waitFor(() => expect(amounts()).toEqual([2]), { timeout: 3000 });
    const first = ids();
    await act(async () => { b.app.go(`/t/${tid}/review/${fid}`); });
    await act(async () => { fireEvent.click(screen.getByRole('button', { name: t('s6.readAgain') })); });
    const use = await screen.findByRole('button', { name: t('s6.useNew') }, { timeout: 3000 });
    expect(ids()).toEqual(first);
    await act(async () => { fireEvent.click(use); });
    await vi.waitFor(() => expect(ids()).toHaveLength(1));
    expect(ids()).not.toEqual(first);
    expect(amounts()).toEqual([2]);
    expect(screen.queryByRole('button', { name: t('s6.useNew') })).toBeNull();
  });
});
