// Data safety at start: the device store is read before anything else. If that read fails, the page says so
// (err.load) and the app does not start, so nothing can be written over the saved records.
import { render } from 'preact';
import { t } from '../strings';
import type { Repo } from '../data/repo';

export function LoadFailed() {
  return <div class="shell"><main class="main"><div class="page"><p role="alert" class="err">{t('err.load')}</p></div></main></div>;
}

/** Opens the device store. On a read failure it shows LoadFailed in [el] and returns null. */
export async function openOrShowError(open: () => Promise<Repo>, el: HTMLElement): Promise<Repo | null> {
  try {
    return await open();
  } catch {
    render(<LoadFailed />, el);
    return null;
  }
}
