// The ticket says what is true about the second reader. A version approved while the reading was still on its way
// records "waiting": the ticket said "not run" for it, which is false. Now it says the app's waiting words, and once the
// reading of that fitting comes in, what it found. A reading that failed says so; "not run" stays for a reader that is off.
import { describe, expect, it, vi } from 'vitest';
import { screen, waitFor } from '@testing-library/preact';
import { boot } from './helpers';
import { seed } from '../../src/dev/seed';
import { t } from '../../src/strings';
import { ticketData } from '../../src/print/ticketPrint';
import type { SecondReaderRec, VersionRec } from '../../src/data/types';

type Status = SecondReaderRec['status'];

async function paper(recorded: Status, now: Status = recorded, sameModel = false) {
  let s!: Awaited<ReturnType<typeof seed>>;
  const b = await boot('/queue', async (work, repo) => { s = await seed({ work, repo }); });
  const tk = b.repo.ticket(s.approved.id)!;
  const v: VersionRec = { ...b.repo.versions(tk.id).find((x) => x.id === tk.currentVersionId)!, secondReader: recorded };
  const fittings = b.repo.fittings(tk.id).map((f) => (f.id === v.fittingId ? { ...f, secondReader: { status: now, diffs: [], ...(sameModel ? { sameModel: true } : {}) } } : f));
  expect(fittings.some((f) => f.id === v.fittingId)).toBe(true);
  vi.spyOn(b.repo, 'fittings').mockImplementation((id: string) => (id === tk.id ? fittings : []));
  vi.spyOn(b.repo, 'versions').mockImplementation((id: string) => (id === tk.id ? [v] : []));
  window.location.hash = `/t/${tk.id}/v/${v.id}`;
  await waitFor(() => screen.getByRole('button', { name: t('common.print') }));
  return { line: ticketData(b.app, tk, v, { includeName: false, checked: v.approvedAt }).secondReader };
}

const state = (key: string) => t('s10.sr', { state: t(key) });

describe('the ticket tells the truth about the second reader', { timeout: 20_000 }, () => {
  const cases: [string, Status, Status, string][] = [
    ['is still on its way', 'waiting', 'waiting', state('s6.waitingCloud')],
    ['came in after the approval and agreed', 'waiting', 'agreed', state('s10.sr.agrees')],
    ['came in after the approval and differs', 'waiting', 'differs', state('s10.sr.differs')],
    ['came in after the approval and failed', 'waiting', 'failed', t('s9.sr.failed')],
    ['had failed at the approval', 'failed', 'failed', t('s9.sr.failed')],
    ['agreed at the approval', 'agreed', 'agreed', state('s10.sr.agrees')],
    ['is off', 'off', 'off', state('s10.sr.notRun')],
  ];
  it.each(cases)('a reader that %s', async (_, recorded, now, words) => {
    const { line } = await paper(recorded, now);
    // The printed page and the screen say the same words.
    expect(line).toBe(words);
    expect(screen.getByText(words)).toBeTruthy();
    vi.restoreAllMocks();
  });
  it.each([['agreed', 's10.sr.agrees'], ['differs', 's10.sr.differs']] as const)('a repeat reading with the same model that %s says so', async (status, key) => {
    const { line } = await paper('waiting', status, true);
    const words = `${state(key)}. ${t('s9.sr.sameModel')}`;
    expect(line).toBe(words);
    expect(screen.getByText(words)).toBeTruthy();
    vi.restoreAllMocks();
  });
});
