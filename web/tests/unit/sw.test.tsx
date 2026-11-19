// Spec 16.A15 "Offline app reload" and "App update": the shell is saved for a reload with no signal, a first visit with
// no saved shell says so honestly, and an update never turns on by itself: the tailor taps "Update after saving".
import { describe, expect, it, vi } from 'vitest';
import { fireEvent, screen, waitFor } from '@testing-library/preact';
import { swSource } from '../../sw-plugin.mjs';
import { startServiceWorker, swState } from '../../src/app/sw';
import { t } from '../../src/strings';
import { boot } from './helpers';

describe('the service worker text (built at build time)', () => {
  const src = swSource(['index.html', 'assets/index-abc.js', 'assets/fraunces-latin-400.woff2', 'privacy.html', 'icon.svg'], 'v123');
  it('saves every built file under a cache named for this build', () => {
    expect(src).toContain('"chalk-v123"');
    for (const f of ['/', '/index.html', '/assets/index-abc.js', '/assets/fraunces-latin-400.woff2', '/privacy.html', '/icon.svg']) expect(src).toContain(JSON.stringify(f));
  });
  it('never turns a new version on by itself: only the page message does', () => {
    const install = src.slice(src.indexOf("addEventListener('install'"), src.indexOf("addEventListener('activate'"));
    expect(install).not.toContain('skipWaiting');
    expect(src).toMatch(/SKIP_WAITING[\s\S]*skipWaiting\(\)/);
  });
  it('answers a page load from the saved shell (any route), and leaves other sites alone', () => {
    expect(src).toContain("mode === 'navigate'");
    expect(src).toContain('self.location.origin');
  });
  it('matches a saved file whatever the request carries (a module script sends Origin; the saved copy has none)', () => {
    expect(src.match(/caches\.match\(/g)?.length).toBe(2);
    expect(src.match(/ignoreVary: true/g)?.length).toBe(2);
  });
});

function fakeNav(o: { online: boolean; controller: boolean; waiting?: boolean }) {
  const posted: unknown[] = [];
  const listeners: Record<string, (() => void)[]> = {};
  const waiting = o.waiting ? { postMessage: (m: unknown) => posted.push(m), state: 'installed' } : null;
  const reg = { waiting, installing: null, addEventListener: vi.fn() };
  const sw = {
    controller: o.controller ? {} : null,
    register: vi.fn(async () => reg),
    addEventListener: (k: string, f: () => void) => { (listeners[k] ??= []).push(f); },
  };
  return { nav: { onLine: o.online, serviceWorker: sw } as unknown as Navigator, posted, fire: (k: string) => listeners[k]?.forEach((f) => f()) };
}

describe('the page side', { timeout: 20_000 }, () => {
  it('a first visit with no saved shell and no signal says so', async () => {
    swState.reset();
    const f = fakeNav({ online: false, controller: false });
    const b = await boot('/queue', undefined, { online: false });
    await startServiceWorker(f.nav, b.app.online);
    expect(swState.noShell.value).toBe(true);
    expect((await screen.findByText(t('err.offlineFirstVisit'))).closest('[role="status"]')).toBeTruthy();
  });

  it('with a saved shell, no signal is fine: no band', async () => {
    swState.reset();
    const f = fakeNav({ online: false, controller: true });
    const b = await boot('/queue', undefined, { online: false });
    await startServiceWorker(f.nav, b.app.online);
    expect(swState.noShell.value).toBe(false);
    expect(screen.queryByText(t('err.offlineFirstVisit'))).toBeNull();
  });

  it('a waiting update is offered, not applied, and turns on only from the tap', async () => {
    swState.reset();
    const f = fakeNav({ online: true, controller: true, waiting: true });
    const b = await boot('/queue');
    const reload = vi.fn();
    await startServiceWorker(f.nav, b.app.online, reload);
    expect(f.posted).toEqual([]);
    fireEvent.click(await screen.findByRole('button', { name: t('update.afterSave') }));
    await waitFor(() => expect(f.posted).toEqual([{ type: 'SKIP_WAITING' }]));
    expect(reload).not.toHaveBeenCalled();
    f.fire('controllerchange');
    expect(reload).toHaveBeenCalledTimes(1);
  });

  it('the first install taking control does not reload the page', async () => {
    swState.reset();
    const f = fakeNav({ online: true, controller: false });
    const b = await boot('/queue');
    const reload = vi.fn();
    await startServiceWorker(f.nav, b.app.online, reload);
    f.fire('controllerchange');
    expect(reload).not.toHaveBeenCalled();
  });
});
