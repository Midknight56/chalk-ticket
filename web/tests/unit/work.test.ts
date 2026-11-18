// The by hand product (build order step 5): every action a tailor takes with no model, on the device store.
import { beforeEach, describe, expect, it } from 'vitest';
import { createMemoryStore } from '@kit/index';
import { createRepo, type Repo } from '../../src/data/repo';
import { createWork, type Work } from '../../src/data/work';
import type { Ticket } from '../../src/data/types';

let repo: Repo;
let work: Work;
let n = 0;
const id = () => `01JD${String(++n).padStart(22, '0')}`;
const now = () => new Date('2026-11-17T21:00:00.000Z');

beforeEach(async () => {
  n = 0;
  repo = await createRepo(createMemoryStore());
  let k = 0;
  work = createWork(repo, { now, newId: id, pickNumber: () => (k++ * 7) % 31 });
  await work.startShop({ unit: 'cm', currency: 'USD' });
});

async function trousers(): Promise<Ticket> {
  return work.newTicket({ garment: 'trousers', label: 'Navy suit', dueDate: '2026-11-24', rush: false });
}

describe('shop and ticket', () => {
  it('starts a shop with the unit and money picked', () => {
    expect(repo.shop()).toMatchObject({ unit: 'cm', currency: 'USD', deviceOnly: false, deleting: false, shopName: '' });
  });
  it('a new ticket gets a free number, a draft state and a 7 day due date by default', async () => {
    const a = await trousers();
    expect(a.number).toMatch(/^[0-9A-Z]{4}$/);
    expect(a.state).toBe('draft');
    expect(work.defaultDue()).toBe('2026-11-24');
    const b = await work.newTicket({ garment: 'skirt', label: '', dueDate: '2026-11-30', rush: true, number: work.freeNumber() });
    expect(b.number).not.toBe(a.number);
  });
  it('the label is cut at 60 characters', async () => {
    const t = await work.newTicket({ garment: 'coat', label: 'x'.repeat(70), dueDate: '2026-11-24', rush: false });
    expect(t.label).toHaveLength(60);
  });
  it('customer fields stay on the device store, the ticket keeps only a reference', async () => {
    const t = await work.newTicket({ garment: 'dress', label: 'Blue', dueDate: '2026-11-24', rush: false, customer: { name: 'Ana Ruiz', phone: '902 555 0101' } });
    expect(t.customerRef).toHaveLength(26);
    expect(repo.customer(t.customerRef!)?.name).toBe('Ana Ruiz');
    expect(JSON.stringify(t)).not.toContain('Ana');
  });
});

describe('fitting by hand', () => {
  it('masks the customer name, phone and email in the note and cuts it into clauses', async () => {
    const t = await work.newTicket({ garment: 'trousers', label: '', dueDate: '2026-11-24', rush: false, customer: { name: 'Ana Ruiz' } });
    const f = work.newFitting(t, 'Ana Ruiz wants hem shorter. Call 902 555 0101. Shorten left leg 2 cm.');
    expect(f.noteText).not.toContain('Ana');
    expect(f.noteText).not.toContain('555');
    expect(f.review.clauses.length).toBeGreaterThanOrEqual(2);
    expect(f.seq).toBe(1);
    expect(f.readBy).toBe('none');
  });
  it('a line added from a boxed sentence covers it, and the fitting can be confirmed', async () => {
    const t = await trousers();
    let f = work.newFitting(t, 'Shorten left leg 2 cm.');
    expect(work.pins(t, f).canConfirm).toBe(false);
    const c = f.review.clauses[0];
    f = work.putLine(f, { part: 'leg_hem', op: 'shorten', side: 'left', amount: 2, unit: 'cm', basis: 'unstated', quoteStart: c.start, quoteEnd: c.end });
    expect(f.lines[0]).toMatchObject({ origin: 'manual', nm: 20_000_000, status: 'proposed' });
    const p = work.pins(t, f);
    expect(p.red).toBe(0);
    expect(p.canConfirm).toBe(true);
    await work.confirm(t, f);
    const after = repo.ticket(t.id)!;
    expect(after.state).toBe('fitted');
    expect(after.fittingCount).toBe(1);
    expect(repo.fittings(t.id)[0]).toMatchObject({ status: 'confirmed', readBy: 'manual' });
    expect(work.stateLines(t.id).map((l) => [l.part, l.side, l.nm])).toEqual([['leg_hem', 'left', 20_000_000]]);
  });
  it('a sentence marked as a remark is saved on the ticket and needs no line', async () => {
    const t = await trousers();
    let f = work.newFitting(t, 'Customer is picky.');
    f = work.markRemark(f, f.review.clauses[0].id);
    expect(work.pins(t, f).canConfirm).toBe(true);
    await work.confirm(t, f);
    expect(repo.ticket(t.id)!.remarks).toEqual(['Customer is picky.']);
  });
  it('confirm refuses while a red pin is open', async () => {
    const t = await trousers();
    const f = work.newFitting(t, 'Shorten left leg 2 cm.');
    await expect(work.confirm(t, f)).rejects.toThrow(/red pin/);
  });
  it('remove keeps the line, struck out as rejected', async () => {
    const t = await trousers();
    let f = work.newFitting(t, '');
    f = work.putLine(f, { part: 'waist', op: 'take_in', side: 'none', amount: 1, unit: 'cm', basis: 'unstated' });
    f = work.removeLine(f, f.lines[0].id);
    expect(f.lines[0].status).toBe('rejected');
  });
  it('edit changes the line and marks it edited', async () => {
    const t = await trousers();
    let f = work.newFitting(t, '');
    f = work.putLine(f, { part: 'waist', op: 'take_in', side: 'none', amount: 1, unit: 'cm', basis: 'unstated' });
    f = { ...f, lines: f.lines.map((l) => ({ ...l, status: 'confirmed' as const })) };
    f = work.putLine(f, { ...f.lines[0], amount: 1.5 });
    expect(f.lines[0]).toMatchObject({ status: 'edited', nm: 15_000_000 });
  });
});

async function fitted(note: string, line: Parameters<Work['putLine']>[1]): Promise<Ticket> {
  const t = await trousers();
  let f = work.newFitting(t, note);
  const c = f.review.clauses[0];
  f = work.putLine(f, { ...line, ...(c ? { quoteStart: c.start, quoteEnd: c.end } : {}) });
  await work.confirm(t, f);
  return repo.ticket(t.id)!;
}

describe('approve and paper', () => {
  it('a shorten line blocks approval until Cut or Turn up is chosen', async () => {
    const t = await fitted('Shorten left leg 2 cm.', { part: 'leg_hem', op: 'shorten', side: 'left', amount: 2, unit: 'cm', basis: 'unstated' });
    expect(work.approvalBlock(t)).toMatch(/Cut or Turn up/);
    const line = work.stateLines(t.id)[0];
    await work.setCut(t, line, 'cut');
    expect(work.approvalBlock(repo.ticket(t.id)!)).toBeNull();
  });
  it('approve writes a version once, with its code and digest, and the ticket head', async () => {
    await work.savePrice({ label: 'Hem', garment: 'trousers', part: 'leg_hem', op: 'shorten', priceMinor: 1500, chargeScope: 'each_side' });
    let t = await fitted('Shorten left leg 2 cm.', { part: 'leg_hem', op: 'shorten', side: 'left', amount: 2, unit: 'cm', basis: 'unstated' });
    await work.setCut(t, work.stateLines(t.id)[0], 'turn_up');
    t = repo.ticket(t.id)!;
    const draft = work.approvalDraft(t);
    expect(draft.lines[0]).toMatchObject({ cut: 'turn_up', priceMinor: 1500, part: 'leg_hem' });
    expect(draft.totals.totalMinor).toBe(1500);
    const v = await work.approve(t, draft, { agreed: true });
    expect(v.n).toBe(1);
    expect(v.code).toMatch(/^[0-9A-F]{4}$/);
    expect(v.approvalDigest).toMatch(/^[0-9a-f]{64}$/);
    expect(v.customerAgreedAt).toBeDefined();
    expect(v.ticketSnapshot).toMatchObject({ number: t.number, label: 'Navy suit' });
    expect(repo.ticket(t.id)).toMatchObject({ state: 'approved', currentVersion: 1, currentVersionId: v.id, stale: false, approvedFittingSeq: 1 });
  });
  it('a later fitting makes the approved ticket out of date (R13)', async () => {
    let t = await fitted('Take in waist 1 cm.', { part: 'waist', op: 'take_in', side: 'none', amount: 1, unit: 'cm', basis: 'unstated' });
    await work.approve(t, work.approvalDraft(t), { agreed: false });
    t = repo.ticket(t.id)!;
    let f = work.newFitting(t, 'Take in waist 1 cm more.');
    const c = f.review.clauses[0];
    f = work.putLine(f, { part: 'waist', op: 'take_in', side: 'none', amount: 1, unit: 'cm', basis: 'additional', quoteStart: c.start, quoteEnd: c.end });
    await work.confirm(t, f);
    t = repo.ticket(t.id)!;
    expect(t.stale).toBe(true);
    expect(work.isOutOfDate(t)).toBe(true);
    expect(t.state).toBe('fitted');
  });
  it('work states move in order and pickup stores the paid amount', async () => {
    let t = await fitted('Take in waist 1 cm.', { part: 'waist', op: 'take_in', side: 'none', amount: 1, unit: 'cm', basis: 'unstated' });
    await work.approve(t, work.approvalDraft(t), { agreed: false });
    await work.setState(repo.ticket(t.id)!, 'in_work');
    await work.setState(repo.ticket(t.id)!, 'ready');
    await work.pickUp(repo.ticket(t.id)!, 2500, 'Paid cash');
    t = repo.ticket(t.id)!;
    expect(t).toMatchObject({ state: 'picked_up', paidMinor: 2500 });
    expect(t.pickedUpAt).toBeDefined();
    expect(t.remarks).toContain('Paid cash');
  });
  it('pickup refuses an amount below 0', async () => {
    const t = await trousers();
    await expect(work.pickUp(t, -1, '')).rejects.toThrow(/0 or more/);
  });
  it('cancel marks the ticket cancelled', async () => {
    const t = await trousers();
    await work.setState(t, 'cancelled');
    expect(repo.ticket(t.id)!.state).toBe('cancelled');
  });
});

describe('queue filters', () => {
  it('sorts open tickets by due date and filters by state', async () => {
    const a = await work.newTicket({ garment: 'trousers', label: 'a', dueDate: '2026-11-30', rush: false });
    const b = await work.newTicket({ garment: 'skirt', label: 'b', dueDate: '2026-11-20', rush: false, number: work.freeNumber() });
    await work.setState(b, 'ready');
    expect(work.queue('all').map((t) => t.label)).toEqual(['b', 'a']);
    expect(work.queue('toRead').map((t) => t.label)).toEqual(['a']);
    expect(work.queue('ready').map((t) => t.label)).toEqual(['b']);
    await work.setState(repo.ticket(a.id)!, 'picked_up');
    expect(work.queue('all').map((t) => t.label)).toEqual(['b']);
    expect(work.history('').map((t) => t.label)).toEqual(['a']);
  });
});
