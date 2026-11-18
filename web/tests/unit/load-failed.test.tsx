// Data safety on web: when the device store cannot be read at start, the page says so (err.load) instead of staying
// blank, and nothing is written to the store.
import { describe, expect, it, vi } from 'vitest';
import { createMemoryStore } from '@kit/index';
import { createRepo } from '../../src/data/repo';
import { openOrShowError } from '../../src/app/openStore';
import { t } from '../../src/strings';

describe('a device store that cannot be read', () => {
  it('shows err.load and writes nothing', async () => {
    const mem = createMemoryStore();
    const set = vi.fn(mem.set.bind(mem));
    const broken = { ...mem, set, keys: async () => { throw new Error('IndexedDB read failed'); } };
    const el = document.createElement('div');
    const repo = await openOrShowError(() => createRepo(broken as never), el);
    expect(repo).toBeNull();
    expect(el.querySelector('[role=alert]')?.textContent).toBe(t('err.load'));
    expect(set).not.toHaveBeenCalled();
  });

  it('a store that reads opens as before', async () => {
    const el = document.createElement('div');
    const repo = await openOrShowError(() => createRepo(createMemoryStore()), el);
    expect(repo).not.toBeNull();
    expect(el.textContent).toBe('');
  });
});
