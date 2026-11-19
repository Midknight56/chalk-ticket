// The layout gate seeds route after route into the same browser storage. A route's extra rows must not leak into the
// next route: after "approve, price tie", __chalkSeed('approve') must leave one waist price, so approval is not blocked.
import { describe, expect, it } from 'vitest';
import { createMemoryStore } from '@kit/index';
import { createRepo } from '../../src/data/repo';
import { createWork } from '../../src/data/work';
import { makeApp } from '../../src/app/app';
import { installSeed } from '../../src/dev/seed';

describe('dev seed between routes', () => {
  it('approve after approveTie has no tie row left', async () => {
    const repo = await createRepo(createMemoryStore());
    const work = createWork(repo, { now: () => new Date('2026-11-17T16:00:00.000Z') });
    const app = makeApp(repo, work, { online: true });
    installSeed(app);
    const run = (globalThis as unknown as { __chalkSeed: (s: string) => Promise<unknown> }).__chalkSeed;
    await run('approveTie');
    expect(repo.priceRows().filter((r) => r.part === 'waist').map((r) => r.label).sort()).toEqual(['Take in waist', 'Waist, quick']);
    await run('approve');
    expect(repo.priceRows().filter((r) => r.part === 'waist').map((r) => r.label)).toEqual(['Take in waist']);
  });
});
