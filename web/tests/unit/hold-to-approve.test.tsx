// T-48 (spec 9a, S9 controls): "Hold to approve" is a press held for 1.2 seconds. Let go at 1.0 s: no version.
// Held 1.2 s: exactly one version, even when the press fires twice.
import { afterEach, describe, expect, it, vi } from 'vitest';
import { fireEvent, screen } from '@testing-library/preact';
import { act } from 'preact/test-utils';
import { boot } from './helpers';
import { t } from '../../src/strings';

async function atApprove() {
  let id = '';
  const b = await boot('/', async (work, repo) => {
    const tk = await work.newTicket({ garment: 'trousers', label: 'Navy suit', dueDate: '2026-11-24', rush: false });
    let f = work.newFitting(tk, 'Shorten left leg 2 cm.');
    const c = f.review.clauses[0]!;
    f = work.putLine(f, { part: 'leg_hem', op: 'shorten', side: 'left', amount: 2, unit: 'cm', basis: 'total', quoteStart: c.start, quoteEnd: c.end });
    await work.confirm(tk, f);
    await work.setCut(repo.ticket(tk.id)!, work.stateLines(tk.id)[0]!, 'turn_up');
    id = tk.id;
  });
  await act(async () => { b.app.go(`/t/${id}/approve`); });
  // Only the frame clock is faked; the app's own timers and promises stay real.
  vi.useFakeTimers({ toFake: ['requestAnimationFrame', 'cancelAnimationFrame', 'performance'] });
  vi.advanceTimersByTime(60_000); // a page clock as a real one reads, not 0
  const hold = screen.getByRole('button', { name: t('s9.hold') });
  const run = async (ms: number) => act(async () => { vi.advanceTimersByTime(ms); await new Promise((r) => setTimeout(r, 30)); });
  return { b, id, hold, run, versions: () => b.repo.versions(id).length };
}

afterEach(() => vi.useRealTimers());

describe('T-48 hold to approve', { timeout: 20_000 }, () => {
  it('let go at 1.0 s: no version', async () => {
    const { hold, run, versions } = await atApprove();
    fireEvent.pointerDown(hold);
    await run(1000);
    fireEvent.pointerUp(hold);
    await run(1000);
    expect(versions()).toBe(0);
  });

  it('held 1.2 s: exactly one version', async () => {
    const { hold, run, versions } = await atApprove();
    fireEvent.pointerDown(hold);
    await run(1250);
    fireEvent.pointerUp(hold);
    await run(100);
    expect(versions()).toBe(1);
  });

  it('a press that fires twice, held 1.2 s: still exactly one version', async () => {
    const { hold, run, versions } = await atApprove();
    fireEvent.pointerDown(hold);
    fireEvent.pointerDown(hold);
    fireEvent.keyDown(hold, { key: ' ' });
    await run(1250);
    fireEvent.pointerUp(hold);
    await run(100);
    expect(versions()).toBe(1);
  });
});
