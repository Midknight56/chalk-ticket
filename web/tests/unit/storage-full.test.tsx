// Spec 16.A15 "Storage quota": "This device cannot save more data. Export a backup or free space." The edit stays in
// memory (so it can still go into a backup), and the app offers the backup.
import { describe, expect, it } from 'vitest';
import { fireEvent, screen, waitFor } from '@testing-library/preact';
import { createMemoryStore } from '@kit/index';
import { boot } from './helpers';
import { t } from '../../src/strings';

/** A store that fills up when [full] is set: every write then fails as a browser's quota does. */
function fillable() {
  const mem = createMemoryStore();
  const o = { full: false, kv: { ...mem, async set(k: string, v: unknown) { if (o.full) throw new DOMException('The quota has been exceeded.', 'QuotaExceededError'); return mem.set(k, v); } } };
  return o;
}

describe('the device is full (spec 16.A15)', { timeout: 20_000 }, () => {
  it('a save that hits the quota keeps the edit in memory and marks the store full', async () => {
    const s = fillable();
    const b = await boot('/queue', undefined, { kv: s.kv as never });
    expect(b.repo.storageFull()).toBe(false);
    s.full = true;
    await b.repo.saveShop({ ...b.repo.shop()!, deviceOnly: true });
    expect(b.repo.shop()?.deviceOnly).toBe(true);
    expect(b.repo.storageFull()).toBe(true);
  });

  it('any other write error still fails the save', async () => {
    const mem = createMemoryStore();
    const o = { broken: false };
    const kv = { ...mem, async set(k: string, v: unknown) { if (o.broken) throw new Error('disk gone'); return mem.set(k, v); } };
    const b = await boot('/queue', undefined, { kv: kv as never });
    o.broken = true;
    await expect(b.repo.saveShop({ ...b.repo.shop()!, deviceOnly: true })).rejects.toThrow('disk gone');
    expect(b.repo.storageFull()).toBe(false);
    expect(b.repo.shop()?.deviceOnly).not.toBe(true);
  });

  it('the app says so on every screen and offers the backup', async () => {
    const s = fillable();
    const b = await boot('/queue', undefined, { kv: s.kv as never });
    expect(screen.queryByText(t('err.storage'))).toBeNull();
    s.full = true;
    await b.work.updateShop({ deviceOnly: true });
    expect(b.repo.shop()?.deviceOnly).toBe(true);
    const alert = await waitFor(() => screen.getByText(t('err.storage')));
    expect(alert.closest('[role="alert"]')).toBeTruthy();
    fireEvent.click(screen.getByRole('button', { name: t('s15.backup') }));
    await waitFor(() => expect(window.location.hash).toBe('#/settings'));
  });
});

describe('a failed save is never silent (spec line 4034)', { timeout: 20_000 }, () => {
  it('shows err.notSaved above every screen until a save works', async () => {
    const mem = createMemoryStore();
    const o = { broken: false };
    const kv = { ...mem, async set(k: string, v: unknown) { if (o.broken) throw new Error('disk gone'); return mem.set(k, v); } };
    const b = await boot('/queue', undefined, { kv: kv as never });
    expect(screen.queryByText(t('err.notSaved'))).toBeNull();
    o.broken = true;
    await b.work.updateShop({ deviceOnly: true }).catch(() => undefined);
    const band = await waitFor(() => screen.getByText(t('err.notSaved')));
    expect(band.closest('[role="alert"]')).toBeTruthy();
    expect(b.repo.saveFailed()).toBe(true);
    o.broken = false;
    await b.work.updateShop({ deviceOnly: true });
    await waitFor(() => expect(screen.queryByText(t('err.notSaved'))).toBeNull());
  });
});
