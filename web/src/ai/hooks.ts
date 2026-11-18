// The app's model hooks: start, stop and show a read; queue one for when signal returns; get the device model.
import { signal } from '@preact/signals';
import { HybridError, type KitConfig, type ModelGate, type Router } from '@kit/index';
import { sentenceFor } from '@shared/logic/sentences';
import { readNote, mergeRead, secondRead } from './read';
import { importPriceList, type PriceImport } from './prices';
import { makeCopy } from './copy';
import { mask } from '@shared/logic/mask';
import { currencyDigits } from '@shared/logic/price';
import type { AiHooks, App } from '../app/app';

const QUEUE_KEY = 'chalk-ticket.readQueue';
const PRICE_KEY = 'chalk-ticket.priceQueue';

export interface Hooks extends AiHooks {
  /** A string key for the last read failure of this fitting, or null. */
  error(fittingId: string): string | null;
}

export function errorKey(e: unknown): string {
  const kind = e instanceof HybridError ? e.kind : '';
  if (kind === 'rate_limited' || kind === 'server_busy') return 'err.quota';
  if (kind === 'offline') return 's6.waitingCloud';
  return 's6.readFailed';
}

export function createAiHooks(app: App, router: Router, gate: ModelGate, o: { newId: () => string; now?: () => string; config?: KitConfig }): Hooks {
  const now = o.now ?? (() => new Date().toISOString());
  const progress = signal<Record<string, { part: number; of: number }>>({});
  const errors = signal<Record<string, string>>({});
  const running = new Map<string, AbortController>();

  const setP = (fid: string, v: { part: number; of: number } | null) => {
    const next = { ...progress.value };
    if (v) next[fid] = v; else delete next[fid];
    progress.value = next;
  };
  const setE = (fid: string, v: string | null) => {
    const next = { ...errors.value };
    if (v) next[fid] = v; else delete next[fid];
    errors.value = next;
  };
  const readQueue = (): [string, string][] => { try { return JSON.parse(localStorage.getItem(QUEUE_KEY) ?? '[]'); } catch { return []; } };
  const writeQueue = (q: [string, string][]) => { try { localStorage.setItem(QUEUE_KEY, JSON.stringify(q)); } catch { /* storage off: the read waits for a tap */ } };

  async function run(tid: string, fid: string) {
    const tk = app.repo.ticket(tid);
    const f = tk && app.repo.fittings(tid).find((x) => x.id === fid);
    if (!tk || !f || f.status !== 'draft' || !f.noteText.trim() || running.has(fid)) return;
    const deviceReady = gate.current().kind === 'available';
    if (!deviceReady && (!app.cloudAllowed.value || app.repo.shop()?.deviceOnly)) return;
    const ctl = new AbortController();
    running.set(fid, ctl);
    setE(fid, null);
    try {
      const earlier = app.work.stateLines(tid).map((l) => sentenceFor(l));
      const r = await readNote(router, {
        note: f.noteText, clauses: f.review.clauses, garment: tk.garment, earlier, deviceReady, newId: o.newId,
        signal: ctl.signal, onProgress: (part, of) => setP(fid, { part, of }),
      });
      // Merge onto the newest copy: the person may have added a line while the model read.
      const latest = app.repo.fittings(tid).find((x) => x.id === fid);
      if (latest && latest.status === 'draft' && !ctl.signal.aborted) await app.work.saveFitting(tk, mergeRead(latest, r, now()));
    } catch (e) {
      if (!ctl.signal.aborted) setE(fid, errorKey(e));
    } finally {
      running.delete(fid);
      setP(fid, null);
    }
  }

  const second = new Set<string>();
  async function runSecond(tid: string, fid: string) {
    const tk = app.repo.ticket(tid);
    const f = tk && app.repo.fittings(tid).find((x) => x.id === fid);
    const shop = app.repo.shop();
    if (!tk || !f || f.status !== 'confirmed' || f.secondReader.status !== 'waiting' || second.has(fid)) return;
    if (!shop?.secondReader || shop.deviceOnly || !app.cloudAllowed.value || !app.online.value) return;
    if (o.config && !o.config.bool('second_reader_enabled')) return;
    second.add(fid);
    try {
      const firstModel = f.readBy === 'cloud' || f.readBy === 'mixed' ? o.config?.modelList('read_chain')[0] ?? null : null;
      const earlier = app.work.stateLines(tid, f.seq - 1).map((l) => sentenceFor(l));
      const sr = await secondRead(router, { f, garment: tk.garment, earlier, firstModel, newId: o.newId, now: now() });
      const latest = app.repo.fittings(tid).find((x) => x.id === fid)!;
      if (JSON.stringify(sr) !== JSON.stringify(latest.secondReader)) await app.work.saveFitting(tk, { ...latest, secondReader: sr });
    } finally { second.delete(fid); }
  }

  // C6. Only the masked list is kept while it waits (spec 5f).
  const found = signal<PriceImport | null>(null);
  const digits = () => currencyDigits(app.repo.shop()?.currency ?? 'USD');
  const readPrices = (text: string) => importPriceList(router, text, { digits: digits(), newId: o.newId });
  const queuePrices = (text: string) => { try { localStorage.setItem(PRICE_KEY, mask(text.slice(0, 20000))); } catch { /* storage off */ } };

  const hooks: Hooks = {
    readPrices, queuePrices,
    makeCopy: (sentences, lang) => makeCopy(router, sentences, lang, {
      deviceOnly: !!app.repo.shop()?.deviceOnly || !app.cloudAllowed.value, deviceReady: gate.current().kind === 'available',
    }),
    takeFoundPrices() { const f = found.value; found.value = null; return f; },
    afterConfirm(tid, fid) { void runSecond(tid, fid); },
    startRead(tid, fid) { void run(tid, fid); },
    async queueRead(tid, fid) {
      const q = readQueue().filter(([, f]) => f !== fid);
      writeQueue([...q, [tid, fid]]);
    },
    progress: (fid) => progress.value[fid] ?? null,
    error: (fid) => errors.value[fid] ?? null,
    stop(fid) { running.get(fid)?.abort(); },
    download() { void gate.get().catch(() => undefined); },
  };

  // Queued reads run when signal returns, while the app is open.
  app.online.subscribe((on) => {
    if (!on) return;
    const q = readQueue();
    writeQueue([]);
    for (const [tid, fid] of q) void run(tid, fid);
    // A price list that waited for signal.
    let waiting: string | null = null;
    try { waiting = localStorage.getItem(PRICE_KEY); } catch { /* storage off */ }
    if (waiting && app.cloudAllowed.value && !app.repo.shop()?.deviceOnly) {
      try { localStorage.removeItem(PRICE_KEY); } catch { /* storage off */ }
      void readPrices(waiting).then((r) => { if (r.waiting) queuePrices(waiting!); if (r.rows.length) found.value = r; }).catch(() => queuePrices(waiting!));
    }
    // Second readers that waited for signal.
    for (const tk of app.repo.tickets()) for (const f of app.repo.fittings(tk.id)) if (f.status === 'confirmed' && f.secondReader.status === 'waiting') void runSecond(tk.id, f.id);
  });
  return hooks;
}
