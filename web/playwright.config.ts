// End to end runs: headless Chromium against the dev server on a free port, with the Auth and Firestore emulators.
// Muted, no window. The emulators use the demo project, so nothing here reaches the live project.
import { execFileSync } from 'node:child_process';
import { defineConfig, devices } from '@playwright/test';
import { delimiter, join } from 'node:path';

// The Firestore emulator needs Java 21: JAVA21_HOME names it, else the java on PATH is used.
const java = process.env.JAVA21_HOME;
// A free port of this run's own, so two apps' browser tests can run at once. It is kept in E2E_PORT, so Playwright's
// worker processes (which load this file again) use the same port. Set E2E_PORT to choose one.
process.env.E2E_PORT ||= execFileSync(process.execPath, ['-e',
  "const s=require('net').createServer().listen(0,'127.0.0.1',()=>{process.stdout.write(String(s.address().port));s.close()})"],
{ encoding: 'utf8' });
const PORT = Number(process.env.E2E_PORT);

export default defineConfig({
  testDir: 'tests/e2e',
  // Stops a direct `npx playwright test` while a game is up (exit 3 NOT RUN: game up). Kit file, runs once.
  globalSetup: '../tools/gates/playwright_guard.mjs',
  timeout: 60_000,
  workers: 1,
  reporter: [['list']],
  outputDir: 'test-results',
  use: {
    baseURL: `http://127.0.0.1:${PORT}`,
    headless: true,
    launchOptions: { args: ['--mute-audio'] },
    trace: 'retain-on-failure',
  },
  projects: [
    { name: 'phone', use: { ...devices['Pixel 7'], browserName: 'chromium' } },
    { name: 'desktop', use: { viewport: { width: 1280, height: 800 }, browserName: 'chromium' } },
  ],
  webServer: [
    {
      command: 'npx --no-install firebase --config ../firebase.json emulators:start --only auth,firestore --project demo-chalk-ticket',
      url: 'http://127.0.0.1:8083',
      reuseExistingServer: true,
      timeout: 120_000,
      env: java ? { JAVA_HOME: java, PATH: join(java, 'bin') + delimiter + (process.env.PATH ?? process.env.Path ?? '') } : {},
    },
    {
      command: `npx --no-install vite --port ${PORT} --strictPort --host 127.0.0.1`,
      url: `http://127.0.0.1:${PORT}`,
      reuseExistingServer: false,
      timeout: 60_000,
      env: {
        VITE_FB_API_KEY: 'demo-key', VITE_FB_PROJECT_ID: 'demo-chalk-ticket', VITE_FB_APP_ID: '1:1:web:1',
        VITE_FB_AUTH_DOMAIN: 'demo-chalk-ticket.firebaseapp.com', VITE_APPCHECK_DEBUG_TOKEN: '', VITE_USE_EMULATORS: '1',
        // The scripted model (window.__fakeModel): an e2e run never reaches a real model.
        VITE_TEST_MODEL: '1',
      },
    },
  ],
});
