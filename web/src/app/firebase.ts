// Firebase for the web app: quiet anonymous sign in, App Check, Firestore sync of the device store, Link Google,
// and Delete my data (16.A8). With no config in the build the app runs on the device only.
import { initKit, type Kit } from '@kit/index';
import { connectAuthEmulator, signOut } from 'firebase/auth';
import { collection, connectFirestoreEmulator, deleteDoc, doc, getDocs, increment, setDoc, Timestamp, updateDoc } from 'firebase/firestore';
import { effect } from '@preact/signals';
import { createSync, type Remote } from '../data/sync';
import { createFirebaseBackend } from '@kit/index';
import { startAi, DEFAULTS } from '../ai/setup';
import { oneAtATime, signedInFirst } from '../ai/signedInFirst';
import type { App } from './app';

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
      (globalThis as { __chalkUid?: string }).__chalkUid = uid; // read by the e2e sign in check
      sync = createSync(app.repo, remote, uid, (c) => { app.sync.value = c; }, stamp);
      // Usage counts (4h): names and whole counts only, merged into this month's document with increment.
      app.usage.setWriter((month, incs) => setDoc(doc(kit.db, `shops/${uid}/usage/${month}`),
        { schemaVersion: 1, month, platform: 'web', counts: Object.fromEntries(Object.entries(incs).map(([k, n]) => [k, increment(n)])) }, { merge: true }));
      if (app.repo.shop()) sync.start();
      else { const un = app.repo.subscribe(() => { if (app.repo.shop() && sync) { un(); sync.start(); } }); }
    } finally {
      starting = false;
      if (!signedIn && again && app.online.value) void begin();
    }
  }
  effect(() => { if (app.online.value) void begin(); });
  // Model calls: AI Logic needs the anonymous sign in first (signed in users mode); a read starts from a tap.
  if (env.VITE_TEST_MODEL !== '1') startAi(app, { backend: signedInFirst(createFirebaseBackend(kit.ai), { currentUser: () => kit.currentUser(), online: () => app.online.value, signIn: quietSignIn }), source: kit.remoteSource(DEFAULTS) });

  function linkCounted() {
    app.usage.count('link_start');
    void kit.linkGoogle().then((r) => { if (r.linked) app.usage.count('link_end'); else app.usage.count('link_fail'); })
      .catch(() => { app.usage.count('link_fail'); });
  }
  app.account.value = {
    link: () => linkCounted(),
    useExisting: () => linkCounted(),
  };

  app.deleteAll = async () => {
    app.usage.count('delete_start');
    try { await deleteEverything(); } catch (e) { app.usage.count('delete_fail'); throw e; }
  };
  async function deleteEverything() {
    const uid = kit.currentUser()?.uid;
    app.usage.setWriter(null);
    sync?.stop();
    sync = null;
    if (uid && app.online.value) {
      const at = Timestamp.now();
      await setDoc(doc(kit.db, `accountDeletions/${uid}`), { schemaVersion: 1, state: 'deleting', startedAt: at });
      const base = `shops/${uid}`;
      for (const tk of app.repo.tickets()) {
        for (const f of app.repo.fittings(tk.id)) await deleteDoc(doc(kit.db, `${base}/tickets/${tk.id}/fittings/${f.id}`));
        for (const v of app.repo.versions(tk.id)) await deleteDoc(doc(kit.db, `${base}/tickets/${tk.id}/versions/${v.id}`));
        await deleteDoc(doc(kit.db, `${base}/tickets/${tk.id}`));
      }
      for (const p of app.repo.priceRows()) await deleteDoc(doc(kit.db, `${base}/priceRows/${p.id}`));
      for (const m of (await getDocs(collection(kit.db, `${base}/usage`))).docs) await deleteDoc(m.ref);
      await deleteDoc(doc(kit.db, base));
      await updateDoc(doc(kit.db, `accountDeletions/${uid}`), { state: 'deleted', finishedAt: Timestamp.now() });
    }
    await app.repo.clear();
    await signOut(kit.auth).catch(() => undefined);
    app.sync.value = { kind: 'notYet' };
    app.usage.count('delete_end');
  }
  return kit;
}
