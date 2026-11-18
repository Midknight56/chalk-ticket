// The test build's sample records are made through the real actions and pass the store guard.
import { describe, expect, it } from 'vitest';
import { createMemoryStore } from '@kit/index';
import { createRepo } from '../../src/data/repo';
import { createWork } from '../../src/data/work';
import { makeApp } from '../../src/app/app';
import { seed, pathFor } from '../../src/dev/seed';

describe('seed', () => {
  it('makes every state the screens need', async () => {
    let k = 0;
    const repo = await createRepo(createMemoryStore());
    const work = createWork(repo, { now: () => new Date('2026-11-17T16:00:00.000Z'), pickNumber: () => (k++ * 7) % 31 });
    await work.startShop({ unit: 'cm', currency: 'USD' });
    const app = makeApp(repo, work, { online: true });
    const s = await seed(app);
    expect(s.approved.state).toBe('approved');
    expect(work.isOutOfDate(s.outOfDate)).toBe(true);
    expect(s.draftFitting.status).toBe('draft');
    expect(work.pins(s.draft, s.draftFitting).red).toBeGreaterThan(0);
    expect(s.ready.state).toBe('ready');
    expect(work.queue('all').length).toBe(4);
    expect(work.history('').length).toBeGreaterThanOrEqual(1);
    expect(pathFor(s, 'paper')).toBe(`/t/${s.approved.id}/v/${s.versionId}`);
  });
});
