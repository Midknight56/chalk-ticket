// R-23 (spec 4152: "Sign out, then another user signs in on same device. First user's local data is not visible to
// the second user."). The records on a device belong to one signed in user. When another user signs in, the first
// user's records are parked on this device and the screens start empty; nothing of theirs is written to the new
// account. When the first user signs in again everything comes back and their waiting records go to their own
// account. The Android twin is OwnerSwitchTest.
import { describe, expect, it, vi } from 'vitest';

const fb = vi.hoisted(() => ({ uid: null as string | null, writes: [] as string[] }));

vi.mock('firebase/firestore', async (orig) => ({
  ...(await orig<object>()),
  connectFirestoreEmulator: () => undefined,
  doc: (_db: unknown, path: string) => ({ path }),
  collection: (_db: unknown, path: string) => ({ path }),
  setDoc: async (ref: { path: string }) => { fb.writes.push(ref.path); },
  deleteDoc: async (ref: { path: string }) => { fb.writes.push(`del ${ref.path}`); },
  updateDoc: async (ref: { path: string }) => { fb.writes.push(ref.path); },
}));
vi.mock('firebase/auth', async (orig) => ({ ...(await orig<object>()), onAuthStateChanged: () => () => undefined, connectAuthEmulator: () => undefined, signOut: async () => { fb.uid = null; } }));
vi.mock('@kit/index', async (orig) => ({
  ...(await orig<object>()),
  initKit: () => ({
    auth: {}, db: {}, ai: {}, remoteSource: { fetchAndActivate: async () => false, getString: () => undefined, hasFetched: () => false },
    currentUser: () => (fb.uid ? { uid: fb.uid, providerData: [] } : null),
    signInQuietly: async () => (fb.uid ? 'signed_in' : 'failed'), linkGoogle: async () => ({ linked: false, reason: 'cancelled' }),
  }),
}));

const settle = () => new Promise((r) => setTimeout(r, 30));

describe('R-23 one owner per device', () => {
  it('a second user sees nothing of the first, writes nothing of theirs, and the first gets everything back', async () => {
    const { createMemoryStore } = await import('@kit/index');
    const { createRepo } = await import('../../src/data/repo');
    const { createWork } = await import('../../src/data/work');
    const { makeApp } = await import('../../src/app/app');
    const { startFirebase } = await import('../../src/app/firebase');
    localStorage.clear();
    let num = 0;
    const repo = await createRepo(createMemoryStore());
    const work = createWork(repo, { now: () => new Date('2026-11-17T16:00:00.000Z'), pickNumber: () => ++num });
    const app = makeApp(repo, work, { online: false });
    startFirebase(app, { VITE_FB_API_KEY: 'k', VITE_FB_PROJECT_ID: 'p', VITE_FB_APP_ID: 'a', VITE_TEST_MODEL: '1' });
    const signIn = async (uid: string) => { fb.uid = uid; app.online.value = true; await settle(); };
    const away = async () => { app.online.value = false; await app.signOut!(); await settle(); };

    // User A: a shop and a ticket, synced to A's account.
    await work.startShop({ unit: 'cm', currency: 'USD' });
    const a1 = await work.newTicket({ garment: 'coat', label: 'Grey coat', dueDate: '2026-11-25', rush: false, customer: { name: 'Dana Reyes' } });
    await signIn('userA');
    expect(repo.owner()).toBe('userA');
    expect(fb.writes).toContain(`shops/userA/tickets/${a1.id}`);
    await away();
    // Made while signed out: waits for A.
    const a2 = await work.newTicket({ garment: 'skirt', label: 'Blue skirt', dueDate: '2026-11-26', rush: false });

    // User B signs in on the same device.
    fb.writes.length = 0;
    await signIn('userB');
    expect(repo.owner()).toBe('userB');
    expect(repo.shop()).toBeNull();
    expect(repo.tickets()).toEqual([]);
    expect(repo.customers()).toEqual([]);
    expect(fb.writes.filter((p) => p.includes(a1.id) || p.includes(a2.id) || p.startsWith('shops/userA'))).toEqual([]);
    expect(fb.writes.filter((p) => p.startsWith('shops/userB'))).toEqual([]); // B has no shop yet: nothing goes up
    await away();

    // A comes back: everything returns and the waiting ticket goes to A's own account.
    fb.writes.length = 0;
    await signIn('userA');
    expect(repo.owner()).toBe('userA');
    expect(repo.tickets().map((t) => t.label).sort()).toEqual(['Blue skirt', 'Grey coat']);
    expect(repo.customers().map((c) => c.name)).toEqual(['Dana Reyes']);
    expect(fb.writes).toContain(`shops/userA/tickets/${a2.id}`);
    expect(fb.writes.filter((p) => p.startsWith('shops/userB'))).toEqual([]);
  });
});
