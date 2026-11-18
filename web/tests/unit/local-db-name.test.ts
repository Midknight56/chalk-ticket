// Spec C 16 (the local workspace): web keeps its records in IndexedDB database `chalk-local`, store `workspace`, keyed
// `<record kind>/<record id>`. Records saved under the old name (`chalk-ticket` / `records`) move over once.
import { describe, expect, it } from 'vitest';
import { IDBFactory } from 'fake-indexeddb';
import { createIdbStore } from '@kit/index';
import { openLocalStore, LOCAL_DB, LOCAL_STORE } from '../../src/data/localDb';

/** Records saved by an old build: written, then the connection closed, as when that tab is gone. */
async function plantOld(idb: IDBFactory, rows: Record<string, unknown>): Promise<void> {
  const db = await new Promise<IDBDatabase>((resolve, reject) => {
    const req = idb.open('chalk-ticket', 1);
    req.onupgradeneeded = () => req.result.createObjectStore('records');
    req.onsuccess = () => resolve(req.result);
    req.onerror = () => reject(req.error);
  });
  const tx = db.transaction('records', 'readwrite');
  for (const [k, v] of Object.entries(rows)) tx.objectStore('records').put(v, k);
  await new Promise((resolve) => { tx.oncomplete = resolve; });
  db.close();
}

async function names(idb: IDBFactory): Promise<string[]> {
  return (await idb.databases()).map((d) => d.name!).sort();
}

describe('the local workspace database', () => {
  it('is chalk-local, store workspace, as the spec names it', async () => {
    expect([LOCAL_DB, LOCAL_STORE]).toEqual(['chalk-local', 'workspace']);
    const idb = new IDBFactory();
    const store = await openLocalStore(idb);
    await store.set('ticket/t1', { id: 't1' });
    expect(await names(idb)).toEqual(['chalk-local']);
    expect(await createIdbStore('chalk-local', 'workspace', idb).get('ticket/t1')).toEqual({ id: 't1' });
  });

  it('moves records saved under the old name once, then removes the old database', async () => {
    const idb = new IDBFactory();
    await plantOld(idb, { shop: { name: 'Stone' }, 'ticket/t1': { id: 't1' } });
    const store = await openLocalStore(idb);
    expect((await store.keys()).sort()).toEqual(['shop', 'ticket/t1']);
    expect(await store.get('shop')).toEqual({ name: 'Stone' });
    expect(await names(idb)).toEqual(['chalk-local']);
  });

  it('never writes old records over newer ones', async () => {
    const idb = new IDBFactory();
    await createIdbStore('chalk-local', 'workspace', idb).set('shop', { name: 'New' });
    await plantOld(idb, { shop: { name: 'Old' } });
    const store = await openLocalStore(idb);
    expect(await store.get('shop')).toEqual({ name: 'New' });
  });
});
