import type { App } from '../app/app';

export function waitMessageKey(app: Pick<App, 'online' | 'account'>, signedInKey = 's6.waitingCloud', offlineKey = 'wait.signal') {
  if (!app.online.value) return offlineKey;
  return app.account.value ? signedInKey : 'wait.sign_in';
}
