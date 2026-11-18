// The backup file is one shape on every platform (spec C 4g, shared/schemas/backup.schema.json). The web code makes
// shared/fixtures/backup/web-backup.json from the test build's sample shop; Android and iPhone open it. Android's own
// file, shared/fixtures/backup/android-backup.json, opens here. WRITE_BACKUP_FIXTURE=1 writes the web file again.
import { describe, expect, it } from 'vitest';
import { readFileSync, writeFileSync, mkdirSync, existsSync } from 'node:fs';
import { resolve } from 'node:path';
import { createMemoryStore } from '@kit/index';
import { createRepo } from '../../src/data/repo';
import { createWork } from '../../src/data/work';
import { makeApp } from '../../src/app/app';
import { seed } from '../../src/dev/seed';
import { guard } from '../../src/data/schemas';
import { makeBackup, mergeBackup, readBackup } from '../../src/data/backup';

const dir = resolve(__dirname, '../../../shared/fixtures/backup');
const NOW = '2026-11-17T16:00:00.000Z';

async function sampleShop() {
  let k = 0;
  const repo = await createRepo(createMemoryStore());
  const work = createWork(repo, { now: () => new Date(NOW), pickNumber: () => (k++ * 7) % 31 });
  await work.startShop({ unit: 'cm', currency: 'USD' });
  await seed(makeApp(repo, work, { online: true }));
  return repo;
}

async function emptyRepo() {
  return createRepo(createMemoryStore());
}

describe('the shared backup file', () => {
  it('web writes the schema shape, and the committed web fixture is what the web code makes', async () => {
    const repo = await sampleShop();
    const b = makeBackup(repo, true, NOW);
    expect(guard.check('backup.schema.json', b).ok).toBe(true);
    expect(b.tickets.length).toBeGreaterThanOrEqual(4);
    expect(b.customers.length).toBeGreaterThanOrEqual(1);
    const text = JSON.stringify(b, null, 1) + '\n';
    if (process.env.WRITE_BACKUP_FIXTURE === '1') {
      mkdirSync(dir, { recursive: true });
      writeFileSync(resolve(dir, 'web-backup.json'), text, 'utf8');
    }
    const committed = JSON.parse(readFileSync(resolve(dir, 'web-backup.json'), 'utf8'));
    expect(guard.check('backup.schema.json', committed).ok).toBe(true);
    // Ids are new each run, so the two files are compared by what each ticket holds.
    type T = { ticket: { garment: string; label: string; state: string }; fittings: unknown[]; versions: unknown[] };
    const shape = (ts: T[]) => ts.map((x) => `${x.ticket.garment}|${x.ticket.label}|${x.ticket.state}|${x.fittings.length}|${x.versions.length}`).sort();
    expect(shape(committed.tickets)).toEqual(shape(b.tickets as unknown as T[]));
  });

  it('web opens the backup Android writes: every record fits and merges', async () => {
    const path = resolve(dir, 'android-backup.json');
    expect(existsSync(path)).toBe(true);
    const text = readFileSync(path, 'utf8');
    const r = readBackup(text);
    expect(r.ok).toBe(true);
    if (!r.ok) return;
    expect(guard.check('backup.schema.json', r.backup).ok).toBe(true);
    const repo = await emptyRepo();
    const c = await mergeBackup(repo, r.backup);
    expect(c.invalid).toBe(0);
    expect(c.added).toBe(r.backup.tickets.length);
    expect(repo.shop()?.shopId).toBe(r.backup.shop.shopId);
    for (const x of r.backup.tickets) {
      expect(repo.fittings(x.ticket.id).length).toBe(x.fittings.length);
      expect(repo.versions(x.ticket.id).length).toBe(x.versions.length);
    }
    expect(repo.customers().length).toBe(r.backup.customers.length);
  });
});
