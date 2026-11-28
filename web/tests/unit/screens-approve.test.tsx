// S9 approve: the second reader's differences, Keep mine, and Fix in a new fitting (spec 5e).
import { describe, expect, it } from 'vitest';
import { fireEvent, screen, waitFor } from '@testing-library/preact';
import { boot } from './helpers';
import { seed } from '../../src/dev/seed';
import { t } from '../../src/strings';

const DIFF = { id: '01JDZZZZZZZZZZZZZZZZZZZZZ1', kind: 'meaning', key: 'waist', text: 'meaning', quote: 'Take in waist 0.5 cm more', kept: false };

async function differs(o: { sameModel?: boolean } = {}) {
  let tid = '', fid = '';
  const b = await boot('/queue', async (work, repo) => {
    const s = await seed({ work, repo });
    const tk = repo.ticket(s.outOfDate.id)!;
    const last = repo.fittings(tk.id).filter((f) => f.status === 'confirmed').pop()!;
    await work.saveFitting(tk, { ...last, secondReader: { status: 'differs', model: 'gemini-4-hydrogen', at: '2026-11-17T16:00:00.000Z', diffs: [DIFF], ...o } });
    tid = tk.id; fid = last.id;
  });
  const tk = b.repo.ticket(tid)!;
  window.location.hash = `/t/${tk.id}/approve`;
  await waitFor(() => expect(screen.getByTestId('second-reader')).toBeTruthy());
  return { ...b, tk, fid };
}

describe('S9 second reader', { timeout: 20_000 }, () => {
  it('shows each difference with its quote; a meaning difference blocks approval until Keep mine', async () => {
    const { repo, tk, fid } = await differs();
    expect(screen.getByTestId('second-reader').textContent).toBe('Second reader differs: see 1');
    expect(screen.getByTestId('sr-diff').textContent).toContain('Take in waist 0.5 cm more');
    expect(screen.getByTestId('approve-block')).toBeTruthy();
    fireEvent.click(screen.getByRole('button', { name: 'Keep mine' }));
    await waitFor(() => expect(screen.queryByTestId('approve-block')).toBeNull());
    const sr = repo.fittings(tk.id).find((f) => f.id === fid)!.secondReader;
    expect(sr.diffs[0].kept).toBe(true);
    expect(sr.kept).toBe(true);
  });
  it('Fix in a new fitting opens a note that starts with the source quote', async () => {
    const { repo, tk } = await differs();
    fireEvent.click(screen.getByRole('button', { name: 'Fix in a new fitting' }));
    await waitFor(() => expect(repo.fittings(tk.id).some((f) => f.status === 'draft')).toBe(true));
    expect(repo.fittings(tk.id).find((f) => f.status === 'draft')!.noteText).toBe('Take in waist 0.5 cm more');
    await waitFor(() => expect(window.location.hash).toContain('/note/'));
  });
  it('the same model is named as a repeat reading, not a second reader', async () => {
    await differs({ sameModel: true });
    expect(screen.getByText('Repeat reading with the same model.')).toBeTruthy();
  });
});

describe('S9 equal readings (16.A3)', { timeout: 20_000 }, () => {
  it('two equal complete readings say "Second reader matches these lines."', async () => {
    let tid = '';
    await boot('/queue', async (work, repo) => {
      const s = await seed({ work, repo });
      const tk = repo.ticket(s.outOfDate.id)!;
      const last = repo.fittings(tk.id).filter((f) => f.status === 'confirmed').pop()!;
      await work.saveFitting(tk, { ...last, secondReader: { status: 'agreed', model: 'gemini-4-hydrogen', at: '2026-11-17T16:00:00.000Z', diffs: [] } });
      tid = tk.id;
    });
    window.location.hash = `/t/${tid}/approve`;
    await waitFor(() => expect(screen.getByTestId('second-reader').textContent).toContain(t('s9.sr.matches')));
  });
});

// With signal, a reading that has not come in is waiting for the cloud (a busy model, a spent free limit), not for
// signal. "Waiting for signal" is only true with no signal.
describe('S9 a waiting second reading', { timeout: 20_000 }, () => {
  async function waiting(online: boolean, queued = true) {
    let tid = '';
    const b = await boot('/queue', async (work, repo) => {
      const s = await seed({ work, repo });
      const tk = repo.ticket(s.outOfDate.id)!;
      const last = repo.fittings(tk.id).filter((f) => f.status === 'confirmed').pop()!;
      await work.saveFitting(tk, { ...last, secondReader: { status: 'waiting', ...(queued ? { at: '2026-11-17T16:00:00.000Z' } : {}), diffs: [] } });
      tid = tk.id;
    }, { online });
    window.location.hash = `/t/${tid}/approve`;
    await waitFor(() => expect(screen.getByTestId('second-reader')).toBeTruthy());
    return b;
  }
  const line = () => screen.getByTestId('second-reader').textContent;
  // The same words as the ticket, so the line says what waits.
  const CLOUD = 'Second reader: Waiting for the cloud';

  it('does not say the cloud is waiting before a reading is queued', async () => {
    const b = await waiting(true, false);
    b.app.account.value = { email: null };
    expect(line()).toBe('Second reader has not checked this version.');
  });

  it('with signal says the second reader is waiting for the cloud', async () => {
    const b = await waiting(true);
    expect(line()).toBe('Second reader: Still waiting for sign in.');
    b.app.account.value = { email: null };
    await waitFor(() => expect(line()).toBe(CLOUD));
  });
  it('with no signal says it is waiting for signal, and follows the signal', async () => {
    const b = await waiting(false);
    expect(line()).toBe('Second reader is waiting for signal');
    b.app.online.value = true;
    b.app.account.value = { email: null };
    await waitFor(() => expect(line()).toBe(CLOUD));
    b.app.online.value = false;
    await waitFor(() => expect(line()).toBe('Second reader is waiting for signal'));
  });
});

