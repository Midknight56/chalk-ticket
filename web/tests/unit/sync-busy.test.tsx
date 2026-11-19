// Spec 16.A15 "Service quota": "Account sync is busy. Work is saved on this device." The outbox stays (the write goes
// up again later) and the backup stays open.
import { describe, expect, it } from 'vitest';
import { render, screen } from '@testing-library/preact';
import { createMemoryStore } from '@kit/index';
import { createRepo } from '../../src/data/repo';
import { createWork } from '../../src/data/work';
import { createSync, type Remote } from '../../src/data/sync';
import type { SyncChip } from '../../src/app/app';
import { SyncChipView } from '../../src/ui/parts';
import { t } from '../../src/strings';
import { boot } from './helpers';

const NOW = '2026-11-17T16:00:00.000Z';

describe('account sync is busy (spec 16.A15)', () => {
  it('a quota refusal says busy, keeps the record waiting, and sends it once the service takes writes again', async () => {
    let k = 0;
    const repo = await createRepo(createMemoryStore());
    const work = createWork(repo, { now: () => new Date(NOW), pickNumber: () => (k++ * 7) % 31 });
    await work.startShop({ unit: 'cm', currency: 'USD' });
    const o = { busy: true };
    const docs = new Map<string, unknown>();
    const remote: Remote = {
      async set(path, data) {
        if (o.busy) throw Object.assign(new Error('Quota exceeded.'), { code: 'resource-exhausted', name: 'FirebaseError' });
        docs.set(path, data);
      },
      async remove(path) { docs.delete(path); },
    };
    const chips: SyncChip[] = [];
    const sync = createSync(repo, remote, 'u1', (c) => chips.push(c));
    await sync.pushAll().catch(() => undefined);
    expect(chips.at(-1)).toEqual({ kind: 'busy' });
    expect(docs.size).toBe(0);
    o.busy = false;
    await sync.pushAll();
    expect(docs.has('shops/u1')).toBe(true);
    expect(chips.at(-1)).toEqual({ kind: 'allSaved' });
  });

  it('any other refusal is not called busy', async () => {
    let k = 0;
    const repo = await createRepo(createMemoryStore());
    const work = createWork(repo, { now: () => new Date(NOW), pickNumber: () => (k++ * 7) % 31 });
    await work.startShop({ unit: 'cm', currency: 'USD' });
    const remote: Remote = { async set() { throw Object.assign(new Error('no'), { code: 'permission-denied' }); }, async remove() {} };
    const chips: SyncChip[] = [];
    await createSync(repo, remote, 'u1', (c) => chips.push(c)).pushAll().catch(() => undefined);
    expect(chips.some((c) => c.kind === 'busy')).toBe(false);
  });

  it('the chip stays short and a band says the spec words with the backup button', async () => {
    render(<SyncChipView s={{ kind: 'busy' }} />);
    expect(screen.getByText(t('chip.sync.notYet'))).toBeTruthy();
    document.body.innerHTML = '';
    const b = await boot('/queue');
    expect(screen.queryByText(t('err.serviceQuota'))).toBeNull();
    b.app.sync.value = { kind: 'busy' };
    const band = await screen.findByTestId('sync-busy');
    expect(band.textContent).toContain(t('err.serviceQuota'));
    expect(band.textContent).toContain(t('s15.backup'));
  });
});
