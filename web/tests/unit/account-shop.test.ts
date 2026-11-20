// Link Google when that Google account already has a shop (spec S15, line 3497): "This account has a shop. Open it,
// or move this device's tickets into it?" Every other failure shows a line. A cancelled picker changes nothing and says so.
import { describe, expect, it } from 'vitest';
import { createMemoryStore } from '@kit/index';
import { createRepo } from '../../src/data/repo';
import { createWork } from '../../src/data/work';
import { createLinkFlow, fromCloud, type LinkAnswer, type ShopTree } from '../../src/data/accountShop';

const NOW = () => new Date('2026-11-18T05:00:00.000Z');

async function guest() {
  const repo = await createRepo(createMemoryStore());
  let k = 0;
  const work = createWork(repo, { now: NOW, pickNumber: () => 3 + k++ });
  await work.startShop({ unit: 'cm', currency: 'USD' });
  const a = await work.newTicket({ garment: 'trousers', label: 'Guest A', dueDate: '2026-11-20', rush: false, customer: { name: 'Avery Stone' } });
  const b = await work.newTicket({ garment: 'jacket', label: 'Guest B', dueDate: '2026-11-21', rush: false });
  return { repo, work, a, b };
}

/** The other account's shop: one ticket of its own, and ticket A from this device with a fitting it made itself. */
async function accountTree(a: { id: string }): Promise<ShopTree> {
  const other = await createRepo(createMemoryStore());
  const w = createWork(other, { now: NOW, pickNumber: () => 9 });
  await w.startShop({ unit: 'in', currency: 'CAD' });
  const own = await w.newTicket({ garment: 'coat', label: 'Account coat', dueDate: '2026-11-22', rush: false });
  return {
    shop: other.shop(),
    tickets: [own, { ...own, id: a.id, label: 'Guest A in the account' }],
    fittings: { [own.id]: [], [a.id]: [{ ...w.newFitting(own, 'Hem 2 cm.'), id: '01JACCOUNTFITTING00000000A' }] },
    versions: {},
    priceRows: [],
  };
}

function rig(answer: LinkAnswer, tree: ShopTree | null, o: { signInFails?: boolean } = {}) {
  const log: string[] = [];
  const archived: string[] = [];
  return {
    log, archived,
    deps: (repo: Awaited<ReturnType<typeof createRepo>>) => ({
      repo,
      linkGoogle: async () => answer,
      signInWith: async () => (o.signInFails ? null : 'uid-account'),
      peekTree: async () => { log.push('peek'); return tree; },
      archive: async (json: string) => { archived.push(json); },
      stopSync: () => { log.push('stop sync'); },
      startSync: (uid: string) => { log.push(`start sync ${uid}`); },
      count: (name: string) => { log.push(name); },
    }),
  };
}

describe('Link Google: the answers the person sees', () => {
  // 20 Nov: a cancel showed nothing, so a Google window that closed on its own looked like a dead button. It says so now.
  it('linked: done; cancelled: nothing changes and the line says the sign in did not finish', async () => {
    const g = await guest();
    const ok = createLinkFlow(rig({ kind: 'linked' }, null).deps(g.repo));
    await ok.link();
    expect(ok.view.value).toEqual({ kind: 'done' });
    const r = rig({ kind: 'cancelled' }, null);
    const no = createLinkFlow(r.deps(g.repo));
    await no.link();
    expect(no.view.value).toEqual({ kind: 'cancelled' });
    expect(g.repo.tickets()).toHaveLength(2);
  });

  // 20 Nov, his Chrome: a pop-up blocker shut the Google window about 2 s after the click (kit reason blocked).
  it('a Google window the browser blocked says to allow popups and changes nothing', async () => {
    const g = await guest();
    const r = rig({ kind: 'blocked' }, null);
    const f = createLinkFlow(r.deps(g.repo));
    await f.link();
    expect(f.view.value).toEqual({ kind: 'blocked' });
    expect(r.log).toContain('link_fail');
    expect(g.repo.tickets()).toHaveLength(2);
  });

  it('any other failure shows the failed line', async () => {
    const g = await guest();
    const f = createLinkFlow(rig({ kind: 'failed' }, null).deps(g.repo));
    await f.link();
    expect(f.view.value).toEqual({ kind: 'failed' });
  });

  it('the account has a shop: the choice shows and nothing changes yet', async () => {
    const g = await guest();
    const r = rig({ kind: 'inUse', credential: 'cred' }, await accountTree(g.a));
    const f = createLinkFlow(r.deps(g.repo));
    await f.link();
    expect(f.view.value).toEqual({ kind: 'inUse' });
    expect(r.log).not.toContain('stop sync');
    expect(g.repo.tickets()).toHaveLength(2);
  });

  it('Open it: the guest tickets go to an archive file, the account shop loads, customers stay, sync follows the account', async () => {
    const g = await guest();
    const r = rig({ kind: 'inUse', credential: 'cred' }, await accountTree(g.a));
    const f = createLinkFlow(r.deps(g.repo));
    await f.link();
    await f.openIt();
    expect(f.view.value).toEqual({ kind: 'done' });
    expect(g.repo.tickets().map((t) => t.label).sort()).toEqual(['Account coat', 'Guest A in the account']);
    expect(g.repo.shop()!.unit).toBe('in');
    expect(g.repo.customers().map((c) => c.name)).toEqual(['Avery Stone']);
    expect(JSON.parse(r.archived[0]).tickets.map((t: { label: string }) => t.label).sort()).toEqual(['Guest A', 'Guest B']);
    expect(r.log.indexOf('stop sync')).toBeLessThan(r.log.indexOf('start sync uid-account'));
    expect(r.log).toContain('link_end');
  });

  it('Move tickets: a count first, then only new ticket ids move; a ticket in both keeps every fitting', async () => {
    const g = await guest();
    const fit = g.work.newFitting(g.a, 'Take in waist 2 cm.');
    await g.work.saveFitting(g.a, fit);
    const r = rig({ kind: 'inUse', credential: 'cred' }, await accountTree(g.a));
    const f = createLinkFlow(r.deps(g.repo));
    await f.link();
    f.move();
    expect(f.view.value).toEqual({ kind: 'movePreview', n: 2 });
    expect(r.log).not.toContain('stop sync');
    await f.confirmMove();
    expect(f.view.value).toEqual({ kind: 'done' });
    expect(g.repo.tickets().map((t) => t.label).sort()).toEqual(['Account coat', 'Guest A in the account', 'Guest B']);
    expect(g.repo.fittings(g.a.id).map((x) => x.id).sort()).toEqual(['01JACCOUNTFITTING00000000A', fit.id].sort());
    expect(r.archived).toHaveLength(1);
    expect(r.log).toContain('start sync uid-account');
  });

  it('cancel at the count changes nothing; a switch that fails keeps every guest ticket and says so', async () => {
    const g = await guest();
    const c = createLinkFlow(rig({ kind: 'inUse', credential: 'cred' }, null).deps(g.repo));
    await c.link();
    c.move();
    c.keep();
    expect(c.view.value).toEqual({ kind: 'inUse' });
    const r = rig({ kind: 'inUse', credential: 'cred' }, await accountTree(g.a), { signInFails: true });
    const f = createLinkFlow(r.deps(g.repo));
    await f.link();
    await f.openIt();
    expect(f.view.value).toEqual({ kind: 'openFailed' });
    expect(g.repo.tickets()).toHaveLength(2);
    expect(r.log).not.toContain('stop sync');
    expect(r.log).toContain('link_fail');
    const n = rig({ kind: 'inUse', credential: 'cred' }, null);
    const unread = createLinkFlow(n.deps(g.repo));
    await unread.link();
    await unread.confirmMove();
    expect(unread.view.value).toEqual({ kind: 'openFailed' });
    expect(g.repo.tickets()).toHaveLength(2);
  });

  it('cloud times come back as the ISO text the device store keeps', () => {
    const ts = { toDate: () => new Date('2026-11-18T05:00:00.000Z') };
    expect(fromCloud({ id: 'x', createdAt: ts, label: 'A' })).toEqual({ id: 'x', createdAt: '2026-11-18T05:00:00.000Z', label: 'A' });
  });
});
