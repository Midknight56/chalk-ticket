// Starts the whole app on a memory store at a route, for screen tests.
import { render } from '@testing-library/preact';
import { createMemoryStore } from '@kit/index';
import { createRepo, type Repo } from '../../src/data/repo';
import { createWork, type Work } from '../../src/data/work';
import { makeApp } from '../../src/app/app';
import { Root } from '../../src/app/Root';

export const NOW = () => new Date('2026-11-17T16:00:00.000Z');

export async function boot(path = '/', setup?: (w: Work, repo: Repo) => Promise<void>, o: { shop?: boolean; online?: boolean; kv?: ReturnType<typeof createMemoryStore> } = {}) {
  window.location.hash = path;
  const repo = await createRepo(o.kv ?? createMemoryStore());
  let k = 0;
  const work = createWork(repo, { now: NOW, pickNumber: () => (k++ * 7) % 31 });
  if (o.shop !== false) await work.startShop({ unit: 'cm', currency: 'USD' });
  if (setup) await setup(work, repo);
  const app = makeApp(repo, work, { online: o.online ?? true });
  const view = render(<Root />);
  return { repo, work, app, ...view };
}

/**
 * A usage count check (spec 4h). Every events.json name needs at least one of these in a test that drives the real
 * act; events-paths.test.ts reads the test files and fails on a name with none.
 */
export function expectCounted(app: { usage: { pending(): Record<string, number> } }, name: string, n = 1) {
  const got = app.usage.pending()[name] ?? 0;
  if (got !== n) throw new Error(`usage count ${name}: expected ${n}, got ${got}`);
}
