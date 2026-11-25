// Test builds only (VITE_TEST_MODEL=1): the kit's scripted model, with the cloud on, exposed as window.__fakeModel
// so an e2e run can queue answers. Never in a release build.
import { createFakeBackend } from '@kit/testing';
import { startAi } from './setup';
import type { App } from '../app/app';

export function startTestModel(app: App) {
  const backend = createFakeBackend();
  (globalThis as { __fakeModel?: unknown }).__fakeModel = backend;
  const setup = startAi(app, {
    backend,
    source: { fetchAndActivate: async () => true, getString: (k) => (k === 'cloud_enabled' ? 'true' : undefined), hasFetched: () => true },
    languageModel: backend.languageModel,
  });
  (globalThis as { __chalkGate?: unknown }).__chalkGate = setup.gate;
  // A browser with no built in model (no LanguageModel at all): the scripted model cannot take that state itself.
  (globalThis as { __chalkNoApi?: unknown }).__chalkNoApi = () => { app.gate.value = { kind: 'missing', reason: 'noApi' }; };
}
