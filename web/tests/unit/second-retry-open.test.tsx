// A second reading left waiting after a yes on What goes up (a busy or silent model, a spent free limit) is asked again
// when its ticket opens. Opening a ticket never shows the sheet by itself: before, a reading that never got a yes
// popped What goes up over the ticket and covered its buttons.
import { beforeEach, describe, expect, it } from 'vitest';
import { screen, waitFor } from '@testing-library/preact';
import { createFakeBackend, type FakeStep } from '@kit/testing';
import { boot } from './helpers';
import { startAi } from '../../src/ai/setup';

const SAME = JSON.stringify({ lines: [{ part: 'waist', op: 'take_in', side: 'none', amount: 2, unit: 'cm', basis: 'unstated', quote: 'Take in waist 2 cm' }] });
const busy: FakeStep = { error: { status: 503, message: 'busy' } };
/** One try on each of the three models of the second chain. */
const allBusy: FakeStep[] = [busy, busy, busy];
const good: FakeStep = { text: SAME, source: 'cloud' };
const pause = () => new Promise((ok) => setTimeout(ok, 150));

async function rig(o: { steps: FakeStep[]; answer?: 'send' | 'not_now'; cloudLater?: boolean }) {
  let tid = '';
  const b = await boot('/queue', async (work, repo) => {
    const tk = await work.newTicket({ garment: 'trousers', label: '', dueDate: '2026-11-20', rush: false });
    const f0 = work.newFitting(tk, 'Take in waist 2 cm.');
    const c0 = f0.review.clauses[0]!;
    await work.saveFitting(tk, work.putLine(f0, { part: 'waist', op: 'take_in', side: 'none', amount: 2, unit: 'cm', basis: 'unstated', quoteStart: c0.start, quoteEnd: c0.end - 1 }));
    await work.confirm(repo.ticket(tk.id)!, repo.fittings(tk.id)[0]!);
    tid = tk.id;
  });
  const backend = createFakeBackend();
  backend.setDeviceState('unavailable');
  backend.answer('Take in waist', o.steps);
  let arrive = () => {};
  const fetched = o.cloudLater ? new Promise<boolean>((ok) => { arrive = () => ok(true); }) : Promise.resolve(true);
  const asked = { count: 0 };
  b.app.consent.subscribe((c) => { if (c) { asked.count++; c.answer(o.answer ?? 'send'); } });
  const fid = b.repo.fittings(tid)[0]!.id;
  /** As the app starts: a new run of the model code on the same saved state. */
  const start = () => startAi(b.app, { backend, source: { fetchAndActivate: () => fetched, getString: (k: string) => (k === 'cloud_enabled' ? 'true' : undefined), hasFetched: () => true } });
  const { hooks } = start();
  if (!o.cloudLater) await waitFor(() => expect(b.app.cloudAllowed.value).toBe(true));
  const status = () => b.repo.fittings(tid)[0]!.secondReader.status;
  const open = () => { window.location.hash = `/t/${tid}`; };
  const approve = () => { window.location.hash = `/t/${tid}/approve`; };
  const confirmLines = () => hooks.afterConfirm!(tid, fid);
  return { ...b, backend, asked, status, open, approve, start, confirmLines, arrive: () => arrive() };
}

describe('a waiting second reading and the ticket screen', () => {
  beforeEach(() => localStorage.clear());

  it('a reading that never got a yes shows no sheet and sends nothing', async () => {
    const r = await rig({ steps: [good] });
    r.open();
    await pause();
    expect(r.asked.count).toBe(0);
    expect(r.backend.calls.length).toBe(0);
    expect(r.status()).toBe('waiting');
  });

  it('a busy reading is asked again on open, with no second sheet', async () => {
    const r = await rig({ steps: [...allBusy, good] });
    r.confirmLines();
    await waitFor(() => expect(r.backend.calls.length).toBe(3));
    await pause();
    expect(r.status()).toBe('waiting');
    r.open();
    await waitFor(() => expect(r.status()).toBe('agreed'));
    expect(r.asked.count).toBe(1);
  });

  it('after a restart, the yes still holds: asked again when the cloud setting arrives on the open ticket', async () => {
    const r = await rig({ steps: [...allBusy, good] });
    r.confirmLines();
    await waitFor(() => expect(r.backend.calls.length).toBe(3));
    await pause();
    r.app.cloudAllowed.value = false;
    r.open();
    await pause();
    expect(r.backend.calls.length).toBe(3);
    r.start();
    await waitFor(() => expect(r.status()).toBe('agreed'));
    expect(r.asked.count).toBe(1);
  });

  it('asks nothing after Not this time', async () => {
    const r = await rig({ steps: [good], answer: 'not_now' });
    r.confirmLines();
    await waitFor(() => expect(r.asked.count).toBe(1));
    await pause();
    r.open();
    await pause();
    expect(r.asked.count).toBe(1);
    expect(r.backend.calls.length).toBe(0);
    r.app.account.value = { email: null };
    r.approve();
    const line = await screen.findByTestId('second-reader');
    expect(line.textContent).toBe('Second reader: not asked');
  });

  it('asks nothing for a reading that already came in', async () => {
    const r = await rig({ steps: [good] });
    r.confirmLines();
    await waitFor(() => expect(r.status()).toBe('agreed'));
    r.open();
    await pause();
    expect(r.backend.calls.length).toBe(1);
  });
});
