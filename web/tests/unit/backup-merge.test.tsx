// T-26 (spec 9b, 4g): Save then open on an empty account: every record equal. A ticket newer on the device stays;
// newer in the file replaces it; a version is never replaced. A file with app "other": "This is not a Chalk Ticket backup."
import { describe, expect, it } from 'vitest';
import { fireEvent, screen, waitFor } from '@testing-library/preact';
import { createMemoryStore } from '@kit/index';
import { createRepo } from '../../src/data/repo';
import { createWork } from '../../src/data/work';
import { makeApp } from '../../src/app/app';
import { seed } from '../../src/dev/seed';
import { makeBackup, mergeBackup, readBackup, type Backup } from '../../src/data/backup';
import { boot } from './helpers';
import { t } from '../../src/strings';

const NOW = '2026-11-17T16:00:00.000Z';
const later = (iso: string) => new Date(Date.parse(iso) + 60_000).toISOString();
const earlier = (iso: string) => new Date(Date.parse(iso) - 60_000).toISOString();

async function sampleShop() {
  let k = 0;
  const repo = await createRepo(createMemoryStore());
  const work = createWork(repo, { now: () => new Date(NOW), pickNumber: () => (k++ * 7) % 31 });
  await work.startShop({ unit: 'cm', currency: 'USD' });
  await seed(makeApp(repo, work, { online: true }));
  return repo;
}

/** A copy of the file through its text, as a person would open it. */
const reopen = (b: Backup) => { const r = readBackup(JSON.stringify(b)); if (!r.ok) throw new Error(r.reason); return r.backup; };
const withVersions = (b: Backup) => b.tickets.find((x) => x.versions.length)!;

describe('T-26 backup', () => {
  it('save then open on an empty account: every record equal', async () => {
    const from = await sampleShop();
    const b = reopen(makeBackup(from, true, NOW));
    const to = await createRepo(createMemoryStore());
    const c = await mergeBackup(to, b);
    expect(c.invalid).toBe(0);
    expect(to.shop()).toEqual(from.shop());
    expect(to.tickets().length).toBe(from.tickets().length);
    for (const tk of from.tickets()) {
      expect(to.ticket(tk.id)).toEqual(tk);
      expect(to.fittings(tk.id)).toEqual(from.fittings(tk.id));
      expect(to.versions(tk.id)).toEqual(from.versions(tk.id));
    }
    expect(to.priceRows()).toEqual(from.priceRows());
    expect(to.customers()).toEqual(from.customers());
  });

  it('a ticket newer on the device stays; newer in the file replaces it', async () => {
    const repo = await sampleShop();
    const [a, b] = repo.tickets();
    const file = reopen(makeBackup(repo, false, NOW));
    const fa = file.tickets.find((x) => x.ticket.id === a.id)!;
    const fb = file.tickets.find((x) => x.ticket.id === b.id)!;
    fa.ticket = { ...fa.ticket, label: 'From the file, older', updatedAt: earlier(a.updatedAt) };
    fb.ticket = { ...fb.ticket, label: 'From the file, newer', updatedAt: later(b.updatedAt) };
    const c = await mergeBackup(repo, file);
    expect(repo.ticket(a.id)!.label).toBe(a.label);
    expect(repo.ticket(b.id)!.label).toBe('From the file, newer');
    expect(c.conflict).toBe(1);
  });

  it('a version is never replaced, even by a newer copy in the file', async () => {
    const repo = await sampleShop();
    const file = reopen(makeBackup(repo, false, NOW));
    const x = withVersions(file);
    const mine = repo.versions(x.ticket.id);
    x.versions = x.versions.map((v) => ({ ...v, approvalDigest: 'f'.repeat(64), updatedAt: later(NOW) }));
    await mergeBackup(repo, file);
    expect(repo.versions(x.ticket.id)).toEqual(mine);
  });

  it('a file with app "other" is refused, and S15 says "This is not a Chalk Ticket backup."', async () => {
    const repo = await sampleShop();
    const other = { ...makeBackup(repo, false, NOW), app: 'other' };
    expect(readBackup(JSON.stringify(other)).ok).toBe(false);
    await boot('/settings');
    const input = screen.getByLabelText(t('s15.openBackup')) as HTMLInputElement;
    const file = new File([JSON.stringify(other)], 'other.json', { type: 'application/json' });
    Object.defineProperty(input, 'files', { value: [file] });
    fireEvent.change(input);
    await waitFor(() => expect(screen.getByText('This is not a Chalk Ticket backup.')).toBeTruthy());
  });
});
