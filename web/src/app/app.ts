// The running app: the device store, the actions, and the few live values every screen reads.
import type { LinkFlow } from '../data/accountShop';
import { effect, signal, type Signal } from '@preact/signals';
import type { Repo } from '../data/repo';
import type { LocalCache } from '@kit/index';
import type { Work } from '../data/work';
import { createUsage, type Usage } from '../data/usage';

export type ModelChip = { kind: 'ready' } | { kind: 'downloading'; pct?: number } | { kind: 'cloudOnly' } | { kind: 'deviceOnly' } | { kind: 'none' };
/** What S0 shows: the device model's state on this browser. */
export type GateView =
  | { kind: 'ready' } | { kind: 'canDownload' } | { kind: 'downloading'; pct?: number }
  | { kind: 'missing'; reason: 'noApi' | 'hardware' } | { kind: 'error'; reason?: 'check_failed' };
/** busy: the account refused a write for its service quota (spec 16.A15); the record waits on the device. */
export type SyncChip = { kind: 'allSaved' } | { kind: 'waiting'; n: number } | { kind: 'notYet' } | { kind: 'busy' };

/** The model calls, set up after start (section 5). Null until then: the app works by hand. */
export interface AiHooks {
  /** Starts reading a saved draft fitting; lines arrive in the store. `cloud`: "Use the cloud for this note" (5c). */
  startRead(ticketId: string, fittingId: string, opts?: { cloud?: boolean }): void;
  /** Saves a read job that runs when signal returns. */
  queueRead(ticketId: string, fittingId: string): Promise<void>;
  /** Run queued work once the signed-in account owns this shop. */
  resumeWaiting?(): void;
  /** True when the last read stopped at 12 chunks and more remain (S6 "Read the rest", spec 6c step 4). */
  rest?(fittingId: string): boolean;
  /** Reads the next 12 chunks onto the draft. */
  readRest?(ticketId: string, fittingId: string): void;
  /** The reading in progress, if any, for S6. */
  progress(fittingId: string): { part: number; of: number } | null;
  refresh?(): void;
  stop(fittingId: string): void;
  /** "Read again" on a fitting that has model lines: the new reading waits here until "Use new lines" (16.A1 step 12). */
  proposal?(fittingId: string): { lines: number } | null;
  /** "Use new lines": puts the waiting reading on the draft (useNewLines). */
  useNew?(ticketId: string, fittingId: string): Promise<void>;
  /** Spec C 3747: queued reads that found the draft changed by hand; returned when an answer came back. S14 lists them. */
  superseded?(): Superseded[];
  /** S14 "Remove" on a superseded read. */
  dropSuperseded?(fittingId: string): void;
  /** A string key for the last read failure of this fitting, or null. */
  error?(fittingId: string): string | null;
  /** After Confirm lines: the second reader (C5) when it is on. */
  afterConfirm?(ticketId: string, fittingId: string): void;
  /** S4 is open: a second reading still waiting is asked again, only where its yes on What goes up is already held. */
  ticketOpened?(ticketId: string): void;
  /** C6: reads a pasted price list in the cloud (S13). */
  readPrices?(text: string): Promise<import('../ai/prices').PriceImport>;
  /** C6 with no signal: keeps the masked list and reads it when signal returns. */
  queuePrices?(text: string): void;
  /** Rows a queued list found after signal returned, taken once by S13. */
  takeFoundPrices?(): import('../ai/prices').PriceImport | null;
  /** C7: the customer copy explanation in Spanish or French (S18). */
  makeCopy?(sentences: string[], lang: 'es' | 'fr'): Promise<import('../ai/copy').CopyResult>;
  /** "Get the model": starts the download on this tap (S0). */
  download(): void;
}

export interface Superseded { ticketId: string; fittingId: string; at: string; returned: boolean }

export interface App {
  repo: Repo;
  work: Work;
  /** Bumped after every store write, so screens read fresh records. */
  rev: Signal<number>;
  online: Signal<boolean>;
  model: Signal<ModelChip>;
  sync: Signal<SyncChip>;
  route: Signal<string>;
  /** Cloud steps offered here (Remote Config cloud_enabled for this region). */
  cloudAllowed: Signal<boolean>;
  /** The settings were fetched in this run, so a false cloudAllowed means "not in this region". Before that it is not known. */
  cloudKnown: Signal<boolean>;
  ai: Signal<AiHooks | null>;
  /** "Search all tickets" with signal: adds the account's matching tickets this device lacks. Set once Firebase starts. */
  searchAccount?: (search: string) => Promise<void>;
  /** Versions approved with no signal, not yet checked against other devices (16.A9 step 7). This browser only. */
  offlineApprovals: Signal<string[]>;
  /** After an approval: remembers it when there is no signal now. */
  noteApproval(versionId: string): void;
  gate: Signal<GateView>;
  /** Google link and "Use an existing shop" (16.A8). Null until Firebase starts. */
  /** Link Google and the "This account has a shop" choice; null with no Firebase in the build. */
  link: Signal<LinkFlow | null>;
  /** Signed in: the Google address once linked (null while the account is anonymous). Null when not signed in. */
  account: Signal<{ email: string | null } | null>;
  /** "Sign out" (spec 3501): stops sync and its listeners, then signs out. This device keeps its copy. */
  signOut(): Promise<void>;
  /** The live cloud model names (Remote Config model_step_down), for S15's read only row. */
  cloudModels: Signal<string[]>;
  /** The last text sent to the cloud, for S17's read only form. */
  lastPayload: Signal<{ text: string; at: string } | null>;
  /** The What goes up sheet waiting for an answer (16.A7): consent is bound to this exact text. */
  /** [repair]: the repair template a cloud read may send after the same text (spec line 3439), shown on the sheet. */
  consent: Signal<{ text: string; repair?: string; fallback?: boolean; canRemember?: boolean; answer(x: 'send' | 'not_now' | 'private', dontShow?: boolean): void } | null>;
  /** Usage counts (4h): names only, held here, written by Firebase once signed in. */
  usage: Usage;
  /** "Delete my data": every record here, and the account's copy once sync runs (16.A8). */
  deleteAll(): Promise<void>;
  go(path: string, replace?: boolean): void;
  back(fallback?: string): void;
}

let app: App | null = null;

const OFFLINE_KEY = 'chalk-ticket.offlineApprovals';
function readOffline(win: Window): string[] {
  try { const v = JSON.parse(win.localStorage.getItem(OFFLINE_KEY) ?? '[]'); return Array.isArray(v) ? v.filter((x) => typeof x === 'string') : []; } catch { return []; }
}

export function makeApp(repo: Repo, work: Work, o: { online?: boolean; win?: Window } = {}): App {
  const win = o.win ?? window;
  const read = () => win.location.hash.replace(/^#/, '') || '/';
  const route = signal(read());
  const stack: string[] = [];
  const rev = signal(0);
  repo.subscribe(() => { rev.value++; });
  win.addEventListener('hashchange', () => { route.value = read(); });
  const a: App = {
    repo, work, rev, route,
    online: signal(o.online ?? win.navigator.onLine),
    model: signal<ModelChip>({ kind: 'none' }),
    sync: signal<SyncChip>({ kind: 'notYet' }),
    cloudAllowed: signal(false),
    cloudKnown: signal(false),
    ai: signal<AiHooks | null>(null),
    offlineApprovals: signal<string[]>(readOffline(win)),
    noteApproval(versionId) {
      if (a.online.value) return;
      a.offlineApprovals.value = [...a.offlineApprovals.value, versionId];
      try { win.localStorage.setItem(OFFLINE_KEY, JSON.stringify(a.offlineApprovals.value)); } catch { /* storage off: the line lasts this visit */ }
    },
    gate: signal<GateView>({ kind: 'missing', reason: 'noApi' }),
    link: signal<LinkFlow | null>(null),
    account: signal<{ email: string | null } | null>(null),
    async signOut() { /* no Firebase in this build */ },
    cloudModels: signal<string[]>([]),
    lastPayload: signal<{ text: string; at: string } | null>(null),
    consent: signal<{ text: string; repair?: string; fallback?: boolean; canRemember?: boolean; answer(x: 'send' | 'not_now' | 'private', dontShow?: boolean): void } | null>(null),
    usage: createUsage({ enabled: () => repo.shop()?.shareUsage !== false, strict: import.meta.env.MODE !== 'production' }),
    async deleteAll() { await countedDelete(a.usage, () => wipeThisDevice(repo))(); },
    go(path, replace = false) {
      if (!replace && route.value !== path) stack.push(route.value);
      // A new screen starts at its top: the page kept the last screen's scroll place.
      if (route.value !== path) win.scrollTo?.(0, 0);
      if (replace) win.location.replace(`#${path}`); else win.location.hash = path;
      route.value = path;
    },
    back(fallback = '/queue') {
      const to = stack.pop() ?? fallback;
      if (route.value !== to) win.scrollTo?.(0, 0);
      win.location.replace(`#${to}`);
      route.value = to;
    },
  };
  // Once this device has saved everything to the account with signal, its offline approvals have been checked.
  effect(() => {
    if (!a.online.value || a.sync.value.kind !== 'allSaved' || a.offlineApprovals.peek().length === 0) return;
    a.offlineApprovals.value = [];
    try { win.localStorage.removeItem(OFFLINE_KEY); } catch { /* storage off */ }
  });
  win.addEventListener('online', () => { a.online.value = true; });
  win.addEventListener('offline', () => { a.online.value = false; });
  app?.usage.stop();
  app = a;
  return a;
}

/** Every key the app keeps in this browser's local storage starts with this. */
export const STORAGE_PREFIX = 'chalk-ticket';
/** C11 (spec 4232): set after Delete my data finished, so the first screen says so until a new shop starts. */
export const DELETED_KEY = 'chalk-ticket.deleted';
function readDeleted(): boolean { try { return globalThis.localStorage?.getItem(DELETED_KEY) === '1'; } catch { return false; } }
/** The first screen watches this, so the words show even when the wipe brought that screen up first. */
export const deletedNotice = signal(readDeleted());
export function noteDeleted(): void {
  try { globalThis.localStorage?.setItem(DELETED_KEY, '1'); } catch { /* private mode: the words still show this time */ }
  deletedNotice.value = true;
}
export function clearDeleted(): void {
  try { globalThis.localStorage?.removeItem(DELETED_KEY); } catch { /* nothing to clear */ }
  deletedNotice.value = false;
}

/**
 * Delete my data, the device part: every record (IndexedDB), then every key of the app in local storage (the waiting
 * read and price list, the payload log and "do not ask" ticks, the ledger, archives, the delete receipt). Keys of
 * other apps on the same site stay. Then the kit's Firestore offline cache, when a cloud build passes it.
 */
export async function wipeThisDevice(repo: Pick<Repo, 'clear'>, storage: Storage | undefined = globalThis.localStorage, cache?: LocalCache): Promise<void> {
  await repo.clear();
  if (!storage) return;
  const mine: string[] = [];
  for (let i = 0; i < storage.length; i++) {
    const k = storage.key(i);
    if (k && k.startsWith(STORAGE_PREFIX)) mine.push(k);
  }
  for (const k of mine) storage.removeItem(k);
  if (cache) await cache.clearLocalCache();
}

/** Delete my data, counted (4h): start, then end once every step finished, or fail. Firebase builds pass their steps. */
export function countedDelete(usage: Usage, steps: () => Promise<void>): () => Promise<void> {
  return async () => {
    usage.count('delete_start');
    try { await steps(); } catch (e) { usage.count('delete_fail'); throw e; }
    usage.count('delete_end');
  };
}

/** Print or PDF: the browser's print, counted (4h). */
/** True when the print dialog opened. A browser cannot tell whether paper came out (spec 16.A15 "Print cancel"). */
export function printPage(a: App): boolean {
  a.usage.count('print_start');
  // R-50 (spec 4179): window.print() returns the same way after a print and after a cancel, so web never counts
  // print_end (printed); Android counts it from the print job's own outcome.
  try { window.print(); return true; } catch { a.usage.count('print_fail'); return false; }
}

export function useApp(): App {
  if (!app) throw new Error('app not started');
  void app.rev.value;
  return app;
}

/** Matches "/t/:id/x" against a path; returns the params or null. */
export function match(pattern: string, path: string): Record<string, string> | null {
  const p = pattern.split('/');
  const s = path.split('?')[0].split('/');
  if (p.length !== s.length) return null;
  const out: Record<string, string> = {};
  for (let i = 0; i < p.length; i++) {
    if (p[i].startsWith(':')) out[p[i].slice(1)] = decodeURIComponent(s[i]);
    else if (p[i] !== s[i]) return null;
  }
  return out;
}
