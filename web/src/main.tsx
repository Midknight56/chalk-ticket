// Starts the app: palette, device store, actions, then the screens. Firebase and the model calls attach after.
import { render } from 'preact';
import { createIdbStore } from '@kit/index';
import { createRepo } from './data/repo';
import { createWork } from './data/work';
import { makeApp } from './app/app';
import { Root } from './app/Root';
import { applyPalette } from './ui/tokens';
import { startFirebase } from './app/firebase';
import './ui/theme.css';

async function start() {
  applyPalette();
  const repo = await createRepo(createIdbStore('chalk-ticket', 'records'));
  const work = createWork(repo);
  const app = makeApp(repo, work);
  startFirebase(app, import.meta.env as never);
  if (import.meta.env.VITE_TEST_MODEL === '1') {
    // Test builds only: the scripted model, so e2e runs never reach a real model.
    const { startTestModel } = await import('./ai/testModel');
    startTestModel(app);
  }
  render(<Root />, document.getElementById('app')!);
}

void start();
