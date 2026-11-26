// Sets up the model calls: Remote Config, the router with the read features, the device model gate,
// the What goes up sheet, and the S0 state and model chip. The cloud stays off until a fresh fetch says so.
import { effect } from '@preact/signals';
import {
  createKitConfig, createPreview, createRouter, createWebGate, createMemoryStore, createLocalStorageStore, newId, createLedger, createKvLedgerStore,
  type AiBackend, type GateState, type KitConfig, type ModelGate, type PreviewDecision, type RemoteSource,
} from '@kit/index';
import { modelGuard as guard } from '../data/schemas';
import { FEATURES } from './read';
import { PRICE_FEATURES } from './prices';
import { COPY_FEATURES } from './copy';
import { createAiHooks, type Hooks } from './hooks';
import { createSheetAsk } from './sheet';
import type { App, GateView } from '../app/app';
import { ledgerViewOf } from './ledger';
import { ledgerView } from '../screens/S14Ledger';

export const ALLOWED = ['gemini-3.5-flash-lite', 'gemini-4-hydrogen', 'gemini-3.8-flash'];
export const DEFAULTS = {
  cloud_enabled: false, second_reader_enabled: true,
  // As shared/rules/models.allow.json and the live template (web-defaults.test.ts).
  model_read_cloud: 'gemini-3.5-flash-lite', model_second_reader: 'gemini-4-hydrogen,gemini-3.5-flash-lite', model_long: 'gemini-3.5-flash-lite',
  model_copy: 'gemini-3.5-flash-lite', model_step_down: 'gemini-3.5-flash-lite,gemini-4-hydrogen,gemini-3.8-flash',
  android_model_option: 'PREVIEW', copy_languages: 'es,fr',
};
const LIST_KEYS = ['model_read_cloud', 'model_second_reader', 'model_long', 'model_copy', 'model_step_down'];

/** The read chain starts with model_read_cloud and steps down the list on a 429. The second reader never uses the
 *  first reader's model while another is left (spec 5e). When model_second_reader also names that model, it is the
 *  last resort: asked after every other one, and the app says it is a repeat reading with the same model. */
export function withChains(c: KitConfig): KitConfig {
  const uniq = (xs: string[]) => [...new Set(xs)];
  return {
    ...c,
    modelList(key) {
      const down = c.modelList('model_step_down');
      if (key === 'read_chain') return uniq([...c.modelList('model_read_cloud'), ...down]);
      if (key === 'long_chain') return uniq([...c.modelList('model_long'), ...down]);
      if (key === 'copy_chain') return uniq([...c.modelList('model_copy'), ...down]);
      if (key === 'second_chain') {
        const first = c.modelList('model_read_cloud')[0];
        const second = c.modelList('model_second_reader');
        const rest = uniq([...second, ...down]).filter((m) => m !== first);
        if (!rest.length) return [first];
        return second.includes(first) ? [...rest, first] : rest;
      }
      return c.modelList(key);
    },
    cloudEnabled: () => c.cloudEnabled(),
    bool: (k) => c.bool(k), string: (k) => c.string(k), number: (k) => c.number(k),
  };
}

export function gateView(s: GateState): GateView {
  switch (s.kind) {
    case 'available': return { kind: 'ready' };
    case 'downloadable': return { kind: 'canDownload' };
    case 'downloading': return { kind: 'downloading', pct: Math.round(s.progress * 100) };
    case 'unavailable': return { kind: 'missing', reason: 'hardware' };
    case 'no_api': return { kind: 'missing', reason: 'noApi' };
    case 'error': return s.reason === 'check_failed' ? { kind: 'error', reason: s.reason } : { kind: 'error' };
  }
}

export interface AiSetup { hooks: Hooks; gate: ModelGate; config: KitConfig; preview: ReturnType<typeof createPreview> }

/** 16.A7, R-16: only C7 (the customer copy, fixed text the code builds) may remember a yes; every other yes is a receipt for one payload. */
export const canRememberFeature = (feature: string) => feature === 'c7_copy';

export function startAi(app: App, o: { backend: AiBackend; source?: RemoteSource; languageModel?: unknown; testing?: boolean; account?: () => string | null }): AiSetup {
  // A fetch that answered in this run: only then is "cloud off" a fact about the region.
  let answered = false;
  const from = o.source;
  const source: RemoteSource | undefined = from && {
    fetchAndActivate: async () => { const fresh = await from.fetchAndActivate(); answered = true; return fresh; },
    getString: (k) => from.getString(k),
    hasFetched: () => from.hasFetched(),
  };
  const base = createKitConfig({ defaults: DEFAULTS, allowList: ALLOWED, modelListKeys: LIST_KEYS, ...(source ? { source } : {}) });
  const config = withChains(base);
  const chainOf: Record<string, string> = { c5_second: 'second_chain', c6_prices: 'long_chain', c7_copy: 'copy_chain' };
  const features = [...FEATURES, ...PRICE_FEATURES, ...COPY_FEATURES].map((f) => ({ ...f, modelListKey: chainOf[f.id] ?? 'read_chain' }));
  let router: ReturnType<typeof createRouter> | null = null;
  const gate = createWebGate({
    init: (p) => router!.initializeDeviceModel(p),
    ...('languageModel' in o ? { languageModel: o.languageModel as never } : {}),
  });
  let store;
  let previewRef: { setDontAsk(f: string, on: boolean): Promise<void> } | null = null;
  try { store = createLocalStorageStore('chalk-ticket.preview'); } catch { store = createMemoryStore(); }
  // Second readings that may not show the sheet (a ticket was only opened): their text is here while they run.
  const quiet = new Set<string>();
  const sheetAsk = createSheetAsk(app, () => gate.current().kind === 'available', (f) => previewRef?.setDontAsk(f, true));
  const preview = createPreview({
    store,
    // The kit asks only where no yes is held for the exact text, so a quiet reading goes up only with that yes.
    ask: (d) => (quiet.has(d.text) ? Promise.resolve('not_now' as const) : sheetAsk(d)),
    canRemember: canRememberFeature,
    // The signed in uid is part of each receipt, so another account is asked again.
    account: () => o.account?.() ?? null,
  });
  previewRef = preview;
  let ledgerKv;
  try { ledgerKv = createLocalStorageStore('chalk-ticket.ledger'); } catch { ledgerKv = createMemoryStore(); }
  const base0 = createLedger({ store: createKvLedgerStore(ledgerKv) });
  const waitingNow = () => {
    let reads = 0, prices = 0;
    try { reads = JSON.parse(localStorage.getItem('chalk-ticket.readQueue') ?? '[]').length; prices = localStorage.getItem('chalk-ticket.priceQueue') ? 1 : 0; } catch { /* storage off */ }
    const second = app.repo.tickets().reduce((n, tk) => n + app.repo.fittings(tk.id).filter((f) => f.status === 'confirmed' && f.secondReader.status === 'waiting').length, 0);
    return { read: reads, second, prices, copy: 0 };
  };
  const refreshLedger = () => { void ledgerViewOf(base0, waitingNow()).then((v) => { ledgerView.value = v; }).catch(() => undefined); };
  const ledger = { ...base0, async record(row: Parameters<typeof base0.record>[0]) { const e = await base0.record(row); refreshLedger(); return e; } };
  // The router knows the signal, so PREFER_IN_CLOUD stays on a ready device model with no signal.
  const signal = {
    online: () => app.online.value,
    subscribe: (cb: (on: boolean) => void) => app.online.subscribe(cb),
    inFront: () => typeof document === 'undefined' || document.visibilityState !== 'hidden',
    onFront: (cb: () => void) => {
      if (typeof document === 'undefined') return () => undefined;
      const h = () => { if (document.visibilityState !== 'hidden') cb(); };
      document.addEventListener('visibilitychange', h);
      return () => document.removeEventListener('visibilitychange', h);
    },
  };
  router = createRouter({ backend: o.backend, config, gate, features, guard, preview, ledger, signal });
  refreshLedger();
  app.rev.subscribe(() => refreshLedger());
  const hooks = createAiHooks(app, router, gate, { newId: () => newId(), config, quiet, account: o.account, onQueueChange: refreshLedger });

  const show = (s: GateState) => { app.gate.value = gateView(s); };
  show(gate.current());
  gate.subscribe(show);
  void gate.refresh().then(show).catch(() => undefined);

  const fetchConfig = async () => {
    await base.fetch().catch(() => false);
    app.cloudAllowed.value = base.cloudEnabled();
    app.cloudKnown.value = answered;
    app.cloudModels.value = base.modelList('model_step_down');
  };
  app.cloudModels.value = base.modelList('model_step_down');
  if (app.online.value) void fetchConfig();
  app.online.subscribe((on) => { if (on && !app.cloudAllowed.value) void fetchConfig(); });

  effect(() => {
    const g = app.gate.value;
    void app.rev.value;
    const shop = app.repo.shop();
    app.model.value = g.kind === 'ready' ? { kind: 'ready' } : g.kind === 'downloading' ? { kind: 'downloading', pct: g.pct }
      : shop?.deviceOnly ? { kind: 'deviceOnly' } : app.cloudAllowed.value && app.online.value ? { kind: 'cloudOnly' } : { kind: 'none' };
  });
  app.ai.value = hooks;
  return { hooks, gate, config, preview };
}
