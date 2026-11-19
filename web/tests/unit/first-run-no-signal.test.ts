// R-19 (spec 4148): a first run with no signal and no user id works: a shop starts, a ticket is made and approved.
// Nothing signs in, no shops/{uid} path is made, and nothing is written to an account. The Android twin is
// FirstRunNoSignalTest.
import { describe, expect, it, vi } from 'vitest';

const fb = vi.hoisted(() => ({ setDoc: vi.fn(async () => undefined), deleteDoc: vi.fn(async () => undefined), updateDoc: vi.fn(async () => undefined), signIn: vi.fn(async () => 'signed_in' as const), paths: [] as string[] }));

vi.mock('firebase/firestore', async (orig) => ({
  ...(await orig<object>()),
  connectFirestoreEmulator: () => undefined,
  doc: (_db: unknown, path: string) => { fb.paths.push(path); return { path }; },
  collection: (_db: unknown, path: string) => { fb.paths.push(path); return { path }; },
  setDoc: fb.setDoc, deleteDoc: fb.deleteDoc, updateDoc: fb.updateDoc,
}));
vi.mock('firebase/auth', async (orig) => ({ ...(await orig<object>()), onAuthStateChanged: () => () => undefined, connectAuthEmulator: () => undefined }));
vi.mock('@kit/index', async (orig) => ({
  ...(await orig<object>()),
  initKit: () => ({
    auth: {}, db: {}, ai: {}, remoteSource: { fetchAndActivate: async () => false, getString: () => undefined, hasFetched: () => false },
    currentUser: () => null, signInQuietly: fb.signIn, linkGoogle: async () => ({ linked: false, reason: 'cancelled' }),
  }),
}));

describe('R-19 a first run with no signal and no user id', () => {
  it('works, signs in to nothing and writes nothing to an account', async () => {
    const { createMemoryStore } = await import('@kit/index');
    const { createRepo } = await import('../../src/data/repo');
    const { createWork } = await import('../../src/data/work');
    const { makeApp } = await import('../../src/app/app');
    const { startFirebase } = await import('../../src/app/firebase');
    localStorage.clear();
    const repo = await createRepo(createMemoryStore());
    const work = createWork(repo, { now: () => new Date('2026-11-17T16:00:00.000Z'), pickNumber: () => 9 });
    const app = makeApp(repo, work, { online: false });
    const kit = startFirebase(app, { VITE_FB_API_KEY: 'k', VITE_FB_PROJECT_ID: 'p', VITE_FB_APP_ID: 'a', VITE_TEST_MODEL: '1' });
    expect(kit).not.toBeNull();

    await work.startShop({ unit: 'cm', currency: 'USD' });
    let tk = await work.newTicket({ garment: 'trousers', label: 'Navy suit', dueDate: '2026-11-24', rush: false });
    let f = work.newFitting(tk, 'Take in waist 2 cm.');
    const c = f.review.clauses[0]!;
    f = work.putLine(f, { part: 'waist', op: 'take_in', side: 'none', amount: 2, unit: 'cm', basis: 'total', quoteStart: c.start, quoteEnd: c.end });
    await work.confirm(tk, f);
    tk = repo.ticket(tk.id)!;
    await work.approve(tk, work.approvalDraft(tk), { agreed: true });
    await new Promise((r) => setTimeout(r, 50));

    expect(repo.ticket(tk.id)?.currentVersionId).toBeTruthy(); // the shop works with no account
    expect(fb.signIn).not.toHaveBeenCalled();
    expect(fb.setDoc).not.toHaveBeenCalled();
    expect(fb.deleteDoc).not.toHaveBeenCalled();
    expect(fb.updateDoc).not.toHaveBeenCalled();
    expect(fb.paths.filter((p) => p.startsWith('shops/'))).toEqual([]);
    expect((globalThis as { __chalkUid?: string }).__chalkUid).toBeUndefined();
    expect(app.sync.value.kind).toBe('notYet');
  });
});
