// Firebase for the web app: quiet anonymous sign in, App Check, Firestore sync of the device store, Link Google,
// and Delete my data (16.A8). With no config in the build the app runs on the device only.
import { initKit, type Kit } from '@kit/index';
import { deleteApp, initializeApp } from 'firebase/app';
import { connectAuthEmulator, getAuth, onAuthStateChanged, signInWithCredential, signOut, type AuthCredential, type User } from 'firebase/auth';
import { collection, connectFirestoreEmulator, deleteDoc, doc, getDoc, getDocs, getDocsFromServer, getFirestore, increment, setDoc, Timestamp, updateDoc, type Firestore } from 'firebase/firestore';
import { effect } from '@preact/signals';
import { createSync, type Remote } from '../data/sync';
import { createFirebaseBackend } from '@kit/index';
import { startAi, DEFAULTS } from '../ai/setup';
import { oneAtATime, signedInFirst } from '../ai/signedInFirst';
import { addMissing, createLinkFlow, fromCloud, type ShopTree } from '../data/accountShop';
import { eraseAccount, usageFields } from '../data/cloudDocs';
import type { FittingRec, PriceRow, Shop, Ticket, VersionRec } from '../data/types';

/** Where a kept shop goes: one localStorage key each (S15 Older shops). */
const ARCHIVE = 'chalk-ticket.archive.';
import { countedDelete, wipeThisDevice, type App } from './app';

export interface WebEnv {
  VITE_FB_API_KEY?: string; VITE_FB_AUTH_DOMAIN?: string; VITE_FB_PROJECT_ID?: string; VITE_FB_STORAGE_BUCKET?: string;
  VITE_FB_MESSAGING_SENDER_ID?: string; VITE_FB_APP_ID?: string; VITE_RECAPTCHA_ENTERPRISE_SITE_KEY?: string;
  VITE_APPCHECK_DEBUG_TOKEN?: string; VITE_USE_EMULATORS?: string; VITE_TEST_MODEL?: string; DEV?: boolean;
}

export function startFirebase(app: App, env: WebEnv): Kit | null {
  if (!env.VITE_FB_API_KEY || !env.VITE_FB_PROJECT_ID || !env.VITE_FB_APP_ID) return null;
  const kit = initKit({
    firebaseConfig: {
      apiKey: env.VITE_FB_API_KEY, authDomain: env.VITE_FB_AUTH_DOMAIN, projectId: env.VITE_FB_PROJECT_ID,
      storageBucket: env.VITE_FB_STORAGE_BUCKET, messagingSenderId: env.VITE_FB_MESSAGING_SENDER_ID, appId: env.VITE_FB_APP_ID,
    },
    recaptchaSiteKey: env.VITE_RECAPTCHA_ENTERPRISE_SITE_KEY || 'not-set',
    // A debug token only in a dev build; a release build never carries one.
    ...(env.DEV && env.VITE_APPCHECK_DEBUG_TOKEN ? { appCheckDebugToken: env.VITE_APPCHECK_DEBUG_TOKEN } : {}),
  });
  if (env.VITE_USE_EMULATORS === '1') {
    connectAuthEmulator(kit.auth, 'http://127.0.0.1:9103', { disableWarnings: true });
    connectFirestoreEmulator(kit.db, '127.0.0.1', 8083);
  }
  const remote: Remote = {
    set: (path, data) => setDoc(doc(kit.db, path), data),
    remove: (path) => deleteDoc(doc(kit.db, path)),
  };
  const stamp = (iso: string) => Timestamp.fromDate(new Date(iso));
  let sync: ReturnType<typeof createSync> | null = null;
  let starting = false;
  let again = false; // signal came back while a sign in was still running: try once more if that one fails
  // One quiet sign in at a time: the sync start and the model calls share it, so two anonymous users never appear.
  const quietSignIn = oneAtATime(() => kit.signInQuietly());

  /** Sync and usage counts for one signed in user. */
  function startSyncFor(uid: string) {
    (globalThis as { __chalkUid?: string }).__chalkUid = uid; // read by the e2e sign in check
    const s = createSync(app.repo, remote, uid, (c) => { app.sync.value = c; }, stamp);
    sync = s;
    // Usage counts (4h): names and whole counts only, merged into this month's document with increment.
    app.usage.setWriter((month, incs) => setDoc(doc(kit.db, `shops/${uid}/usage/${month}`), usageFields(month, incs, increment), { merge: true }));
    if (app.repo.shop()) s.start();
    else { const un = app.repo.subscribe(() => { if (app.repo.shop() && sync === s) { un(); s.start(); } }); }
  }

  async function begin() {
    if (sync) return;
    if (starting) { again = true; return; }
    starting = true;
    again = false;
    let signedIn = false;
    try {
      if ((await quietSignIn()) !== 'signed_in') return;
      signedIn = true;
      const uid = kit.currentUser()?.uid;
      if (!uid) return;
      // R-23 (spec 4152): another user's records are parked first, so nothing of theirs reaches this account.
      await app.repo.claimFor(uid);
      startSyncFor(uid);
      app.ai.value?.resumeWaiting?.();
    } finally {
      starting = false;
      if (!signedIn && again && app.online.value) void begin();
    }
  }
  effect(() => { if (app.online.value) void begin(); });
  // Model calls: AI Logic needs the anonymous sign in first (signed in users mode); a read starts from a tap.
  if (env.VITE_TEST_MODEL !== '1') startAi(app, { backend: signedInFirst(createFirebaseBackend(kit.ai), { currentUser: () => kit.currentUser(), online: () => app.online.value, signIn: quietSignIn }), source: kit.remoteSource(DEFAULTS), account: () => kit.currentUser()?.uid ?? null });

  // Link Google and the "This account has a shop" choice (S15, spec line 3497).
  async function readTree(db: Firestore, uid: string): Promise<ShopTree> {
    const base = `shops/${uid}`;
    const all = async <T,>(path: string) => (await getDocs(collection(db, path))).docs.map((d) => fromCloud<T>(d.data()));
    const shopDoc = await getDoc(doc(db, base));
    const tickets = await all<Ticket>(`${base}/tickets`);
    const fittings: ShopTree['fittings'] = {};
    const versions: ShopTree['versions'] = {};
    for (const t of tickets) {
      fittings[t.id] = await all<FittingRec>(`${base}/tickets/${t.id}/fittings`);
      versions[t.id] = await all<VersionRec>(`${base}/tickets/${t.id}/versions`);
    }
    return { shop: shopDoc.exists() ? fromCloud<Shop>(shopDoc.data()) : null, tickets, fittings, versions, priceRows: await all<PriceRow>(`${base}/priceRows`) };
  }
  // "Search all tickets" with signal (16.A15 S2): the account's matching tickets this device lacks come down.
  app.searchAccount = async (search) => {
    const uid = kit.currentUser()?.uid;
    if (!uid) return;
    const base = `shops/${uid}/tickets`;
    const all = async <T,>(path: string) => (await getDocs(collection(kit.db, path))).docs.map((d) => fromCloud<T>(d.data()));
    await addMissing(app.repo, search, {
      tickets: () => all<Ticket>(base),
      fittings: (id) => all<FittingRec>(`${base}/${id}/fittings`),
      versions: (id) => all<VersionRec>(`${base}/${id}/versions`),
    });
  };
  // S15 Account: the Google address once linked, and "Sign out" (spec line 3501: jobs pause, listeners stop).
  const accountOf = (u: User | null) => (u ? { email: u.providerData.find((p) => p.providerId === 'google.com')?.email ?? null } : null);
  onAuthStateChanged(kit.auth, (u) => { app.account.value = accountOf(u); });
  app.signOut = async () => {
    sync?.stop();
    sync = null;
    app.usage.setWriter(null);
    await signOut(kit.auth).catch(() => undefined);
    app.sync.value = { kind: 'notYet' };
    app.account.value = null;
  };
  app.link.value = createLinkFlow({
    repo: app.repo,
    async linkGoogle() {
      const r = await kit.linkGoogle();
      if (r.linked) { app.account.value = accountOf(kit.currentUser()); return { kind: 'linked' }; }
      if (r.reason === 'in_use' && r.credential) return { kind: 'inUse', credential: r.credential };
      return r.reason === 'cancelled' || r.reason === 'blocked' ? { kind: r.reason } : { kind: 'failed' };
    },
    signInWith: async (credential) => (await signInWithCredential(kit.auth, credential as AuthCredential)).user.uid,
    // A second app instance reads the other shop, so this sign in stays until the person's choice can go through.
    async peekTree(credential) {
      const side = initializeApp(kit.db.app.options, `inspect-${Date.now()}`);
      try {
        const sideAuth = getAuth(side);
        const sideDb = getFirestore(side);
        if (env.VITE_USE_EMULATORS === '1') { connectAuthEmulator(sideAuth, 'http://127.0.0.1:9103', { disableWarnings: true }); connectFirestoreEmulator(sideDb, '127.0.0.1', 8083); }
        const user = (await signInWithCredential(sideAuth, credential as AuthCredential)).user;
        return await readTree(sideDb, user.uid);
      } finally {
        void deleteApp(side).catch(() => undefined);
      }
    },
    // One key per kept shop (Older shops). Two keeps in the same millisecond get the next free number.
    async archive(json) {
      let ms = Date.now();
      while (localStorage.getItem(`chalk-ticket.archive.${ms}`) !== null) ms++;
      localStorage.setItem(`chalk-ticket.archive.${ms}`, json);
    },
    archives: () => Object.keys(localStorage).filter((k) => k.startsWith(ARCHIVE)).map((key) => ({ key, json: localStorage.getItem(key) ?? '' })),
    removeArchive: (key) => localStorage.removeItem(key),
    stopSync() { sync?.stop(); sync = null; },
    // The records were chosen for this account (Open it, Move tickets): they are its own now (R-23).
    startSync: (uid) => { void app.repo.setOwner(uid).catch(() => undefined); startSyncFor(uid); },
    count(name) {
      if (name === 'link_start') app.usage.count('link_start');
      else if (name === 'link_end') app.usage.count('link_end');
      else app.usage.count('link_fail');
    },
  });

  app.deleteAll = countedDelete(app.usage, deleteEverything);
  // Delete my data (16.A8): the cloud side first (cloudDocs.eraseAccount, the same steps as Android), and only when it
  // finished, this device. Signed in with no signal it stops: the screen offers Clear this device instead. A stop
  // throws with the sign in and this device's copy kept; the next try goes on from the saved step.
  async function deleteEverything() {
    const user = kit.currentUser();
    app.usage.setWriter(null);
    sync?.stop();
    sync = null;
    if (user) {
      if (!app.online.value) throw new Error('delete: needs signal');
      const key = `chalk-ticket.delete.${user.uid}`;
      await eraseAccount({
        list: async (c) => (await getDocsFromServer(collection(kit.db, c))).docs.map((d) => d.id),
        set: (p, d) => setDoc(doc(kit.db, p), d),
        update: (p, d) => updateDoc(doc(kit.db, p), d),
        remove: (p) => deleteDoc(doc(kit.db, p)),
        deleteUser: () => user.delete(),
        now: () => Timestamp.now(),
      }, app.repo, user.uid, {
        get: () => { try { return localStorage.getItem(key); } catch { return null; } },
        put: (v) => { try { if (v === null) localStorage.removeItem(key); else localStorage.setItem(key, v); } catch { /* the next try starts over */ } },
      });
    }
    await wipeThisDevice(app.repo, globalThis.localStorage, kit);
    // The cache clear starts a new Firestore: an emulator build points it at the emulator again, or it would reach the real project.
    if (env.VITE_USE_EMULATORS === '1') connectFirestoreEmulator(kit.db, '127.0.0.1', 8083);
    await signOut(kit.auth).catch(() => undefined);
    app.sync.value = { kind: 'notYet' };
  }
  return kit;
}
