// Data safety at start: the device store is read before anything else. If that read fails, the page says so
// (err.load) and the app does not start, so nothing can be written over the saved records.
import { render } from 'preact';
import { t } from '../strings';
import type { Repo } from '../data/repo';

/** A4 (spec S2 Error, line 137): S2's error, with Try again. */
export function LoadFailed({ onRetry }: { onRetry: () => void }) {
  return (
    <div class="shell"><main class="main"><div class="page">
      <h1>{t('s2.title')}</h1>
      <p role="alert" class="err">{t('s2.error')}</p>
      <button type="button" class="btn main" onClick={onRetry}>{t('common.tryAgain')}</button>
    </div></main></div>
  );
}

/**
 * Opens the device store. On a read failure it shows LoadFailed in [el] and waits: Try again reads the store again, and
 * the store opens only once it reads, so nothing is written over the saved records before then.
 */
export async function openOrShowError(open: () => Promise<Repo>, el: HTMLElement): Promise<Repo> {
  for (;;) {
    try {
      const repo = await open();
      render(null, el);
      return repo;
    } catch {
      await new Promise<void>((resolve) => render(<LoadFailed onRetry={resolve} />, el));
    }
  }
}
