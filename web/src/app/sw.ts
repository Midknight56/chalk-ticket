// The page side of the service worker (spec 16.A15). The worker itself is built by web/sw-plugin.mjs.
// noShell: no saved copy of the app yet and no signal, so a reload would not load: say so honestly.
// updateReady: a new version is saved and waiting. It never turns on by itself, so it never interrupts an edit; the
// tailor taps "Update after saving" when the work is saved, and the page reloads once the new version takes over.
import { signal, type Signal } from '@preact/signals';

export const swState = {
  noShell: signal(false),
  updateReady: signal(false),
  apply: () => {},
  reset() { this.noShell.value = false; this.updateReady.value = false; this.apply = () => {}; },
};

export async function startServiceWorker(nav: Navigator, online: Signal<boolean>, reload: () => void = () => location.reload()) {
  const sw = nav.serviceWorker;
  if (!sw) return;
  let hadShell = !!sw.controller;
  const check = () => { swState.noShell.value = !hadShell && !online.value; };
  online.subscribe(check);
  check();
  let applying = false;
  sw.addEventListener('controllerchange', () => {
    // The first install taking control changes nothing on screen; only a tapped update reloads.
    if (applying) reload();
    hadShell = true;
    check();
  });
  let reg: ServiceWorkerRegistration;
  try { reg = await sw.register('/sw.js'); } catch { return; }
  const offer = () => {
    const w = reg.waiting;
    if (!w || !sw.controller) return; // no old version on screen: nothing to swap
    swState.apply = () => { applying = true; w.postMessage({ type: 'SKIP_WAITING' }); };
    swState.updateReady.value = true;
  };
  offer();
  reg.addEventListener('updatefound', () => {
    const n = reg.installing;
    n?.addEventListener('statechange', () => { if (n.state === 'installed') offer(); });
  });
}
