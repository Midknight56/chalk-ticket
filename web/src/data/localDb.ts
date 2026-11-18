// The local workspace (spec C 16): IndexedDB database `chalk-local`, store `workspace`, keyed `<record kind>/<record id>`.
// Builds before 18 Nov 2026 used `chalk-ticket` / `records`: those records move over once, never over a newer record,
// and the old database is then removed.
import { createIdbStore, type KeyValueStore } from '@kit/index';

export const LOCAL_DB = 'chalk-local';
export const LOCAL_STORE = 'workspace';
const OLD_DB = 'chalk-ticket';
const OLD_STORE = 'records';

function done<T>(req: IDBRequest<T>): Promise<T> {
  return new Promise((resolve, reject) => { req.onsuccess = () => resolve(req.result); req.onerror = () => reject(req.error); });
}

async function readOld(idb: IDBFactory): Promise<Map<string, unknown> | null> {
  const all = typeof idb.databases === 'function' ? await idb.databases() : null;
  if (!all || !all.some((d) => d.name === OLD_DB)) return null;
  const db = await new Promise<IDBDatabase>((resolve, reject) => {
    const req = idb.open(OLD_DB);
    req.onsuccess = () => resolve(req.result);
    req.onerror = () => reject(req.error);
  });
  try {
    if (!db.objectStoreNames.contains(OLD_STORE)) return new Map();
    const tx = db.transaction(OLD_STORE, 'readonly');
    const store = tx.objectStore(OLD_STORE);
    const [keys, values] = await Promise.all([done(store.getAllKeys()), done(store.getAll())]);
    return new Map(keys.map((k, i) => [String(k), values[i]]));
  } finally {
    db.close();
  }
}

export async function openLocalStore(
  idb: IDBFactory = globalThis.indexedDB,
  makeStore: (idb: IDBFactory) => KeyValueStore = (x) => createIdbStore(LOCAL_DB, LOCAL_STORE, x),
): Promise<KeyValueStore> {
  const store = makeStore(idb);
  const old = await readOld(idb);
  if (old) {
    const have = new Set(await store.keys());
    for (const [k, v] of old) if (!have.has(k)) await store.set(k, v);
    // The old database goes only when every moved record reads back the same. A tab closed before this point leaves
    // it whole, and the next load moves what is left (a record already here is never written over).
    for (const [k, v] of old) {
      if (have.has(k)) continue;
      if (JSON.stringify(await store.get(k)) !== JSON.stringify(v)) throw new Error(`the moved record ${k} did not read back the same`);
    }
    // An old tab may still hold the old database open: the delete then finishes when it closes. The records are
    // already here, and a second move never writes over them, so the start does not wait for it.
    await new Promise<void>((resolve) => {
      const req = idb.deleteDatabase(OLD_DB);
      req.onsuccess = req.onerror = req.onblocked = () => resolve();
    });
  }
  return store;
}
