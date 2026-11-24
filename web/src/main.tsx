// Starts the app: palette, device store, actions, then the screens. Firebase and the model calls attach after.
import { render } from 'preact';
import { createRepo } from './data/repo';
import { openLocalStore } from './data/localDb';
import { createWork } from './data/work';
import { makeApp } from './app/app';
import { Root } from './app/Root';
import { applyPalette } from './ui/tokens';
import { openOrShowError } from './app/openStore';
import { startFirebase } from './app/firebase';
import { startServiceWorker } from './app/sw';
import './ui/theme.css';
import './ui/tapGuard';

async function start() {
  applyPalette();
  const repo = await openOrShowError(async () => createRepo(await openLocalStore()), document.getElementById('app')!);
  if (!repo) return;
  const work = createWork(repo);
  const app = makeApp(repo, work);
  // Named values only, each read as import.meta.env.NAME: the whole env object would copy every VITE_ value into the bundle.
  startFirebase(app, {
    VITE_FB_API_KEY: import.meta.env.VITE_FB_API_KEY, VITE_FB_AUTH_DOMAIN: import.meta.env.VITE_FB_AUTH_DOMAIN, VITE_FB_PROJECT_ID: import.meta.env.VITE_FB_PROJECT_ID,
    VITE_FB_STORAGE_BUCKET: import.meta.env.VITE_FB_STORAGE_BUCKET, VITE_FB_MESSAGING_SENDER_ID: import.meta.env.VITE_FB_MESSAGING_SENDER_ID,
    VITE_FB_APP_ID: import.meta.env.VITE_FB_APP_ID, VITE_RECAPTCHA_ENTERPRISE_SITE_KEY: import.meta.env.VITE_RECAPTCHA_ENTERPRISE_SITE_KEY,
    VITE_USE_EMULATORS: import.meta.env.VITE_USE_EMULATORS, VITE_TEST_MODEL: import.meta.env.VITE_TEST_MODEL, DEV: import.meta.env.DEV,
    // A dev build only: the release build folds this to undefined and drops the token.
    VITE_APPCHECK_DEBUG_TOKEN: import.meta.env.DEV ? import.meta.env.VITE_APPCHECK_DEBUG_TOKEN : undefined,
  });
  if (import.meta.env.VITE_TEST_MODEL === '1') {
    // Test builds only: the scripted model, so e2e runs never reach a real model.
    const { startTestModel } = await import('./ai/testModel');
    startTestModel(app);
    const { installSeed } = await import('./dev/seed');
    installSeed(app);
  }
  render(<Root />, document.getElementById('app')!);
  // Not in the dev server: its files change on every edit. Both built kinds (release and test) save the shell.
  if (!import.meta.env.DEV) void startServiceWorker(navigator, app.online);
}

void start();
