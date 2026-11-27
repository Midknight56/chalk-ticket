// The app's model hooks: start, stop and show a read; queue one for when signal returns; get the device model.
import { signal } from '@preact/signals';
import { HybridError, type KitConfig, type ModelGate, type Router } from '@kit/index';
import type { StateLine } from '@shared/logic/state';
import type { EarlierLine } from '@shared/logic/earlier';
import { readNote, mergeRead, secondRead, useNewLines, handVersion, type ReadResult } from './read';
import { importPriceList, type PriceImport } from './prices';
import { createCopyMemory, makeCopy } from './copy';
import { mask } from '@shared/logic/mask';
import { planRead, type GateState } from '@shared/logic/planRead';
import { currencyDigits } from '@shared/logic/price';
import type { AiHooks, App, Superseded } from '../app/app';
import { waitMessageKey } from '../ui/waitMessage';
import { WaitingForSignIn } from './signedInFirst';

/** The kit's gate kinds as the spec 5c gate states. */
const gateState = (k: string): GateState => (k === 'available' ? 'ready' : k === 'downloadable' ? 'can_download' : k === 'downloading' ? 'downloading' : 'missing');

const QUEUE_KEY = 'chalk-ticket.readQueue';
const PRICE_KEY = 'chalk-ticket.priceQueue';
/** Fittings whose read stopped at 12 chunks: fitting id to the next chunk (spec 6c step 4). This device only. */
const REST_KEY = 'chalk-ticket.readRest';
/** Queued reads that found the draft changed by hand (spec C 3747), for S14. This device only. */
const SUPERSEDED_KEY = 'chalk-ticket.superseded';
/** A queued read: ticket, fitting, and the draft's handVersion when it was queued (old entries have none). */
type Queued = [string, string, string?];

export interface Hooks extends AiHooks {
  /** A string key for the last read failure of this fitting, or null. */
  error(fittingId: string): string | null;
}

export function errorKey(e: unknown): string {
  const kind = e instanceof HybridError ? e.kind : '';
  if (kind === 'rate_limited' || kind === 'server_busy') return 'err.quota';
  if (kind === 'offline') return 's6.waitingCloud';
  if (kind === 'app_check') return 'err.appCheck_web';
  // Spec 5c "Other failures": each says its own sentence.
  if (kind === 'timeout') return 'err.timeout';
  if (kind === 'device_busy') return 'err.deviceBusy';
  if (kind === 'device_quota') return 'err.deviceQuota';
  if (kind === 'device_missing') return 'err.deviceMissing';
  return 's6.readFailed';
}

export function createAiHooks(app: App, router: Router, gate: ModelGate, o: {
  newId: () => string; now?: () => string; config?: KitConfig; quiet?: Set<string>;
  account?: () => string | null; onQueueChange?: () => void;
}): Hooks {
  const now = o.now ?? (() => new Date().toISOString());
  const progress = signal<Record<string, { part: number; of: number }>>({});
  const errors = signal<Record<string, string>>({});
  // A second reading of a fitting that already had model lines, kept off the draft until "Use new lines".
  const proposals = signal<Record<string, ReadResult>>({});
  const setProposal = (fid: string, r: ReadResult | null) => {
    const next = { ...proposals.value };
    if (r) next[fid] = r; else delete next[fid];
    proposals.value = next;
  };
  const running = new Map<string, AbortController>();
  // Spec line 1315: each earlier line goes up as `part op side amount unit` (shared/logic/earlier.ts).
  const earlierOf = (l: StateLine): EarlierLine => ({ part: l.part, op: l.op, side: l.side, ...(l.nm !== undefined ? { nm: l.nm } : {}) });
  const shopUnit = () => app.repo.shop()?.unit ?? 'cm';
  const loadRest = (): Record<string, number> => { try { return JSON.parse(localStorage.getItem(REST_KEY) ?? '{}'); } catch { return {}; } };
  const restOf = signal<Record<string, number>>(loadRest());
  const setRest = (fid: string, next: number | null) => {
    const m = { ...restOf.value };
    if (next === null) delete m[fid]; else m[fid] = next;
    restOf.value = m;
    try { localStorage.setItem(REST_KEY, JSON.stringify(m)); } catch { /* storage off: the offer lasts this visit */ }
  };
  const count429 = (e: unknown) => { if (e instanceof HybridError && e.kind === 'rate_limited') app.usage.count('cloud_429'); };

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
  const readQueue = (): Queued[] => { try { return JSON.parse(localStorage.getItem(QUEUE_KEY) ?? '[]'); } catch { return []; } };
  const loadSuperseded = (): Superseded[] => { try { return JSON.parse(localStorage.getItem(SUPERSEDED_KEY) ?? '[]'); } catch { return []; } };
  const supersededList = signal<Superseded[]>(loadSuperseded());
  const setSuperseded = (next: Superseded[]) => {
    supersededList.value = next;
    try { localStorage.setItem(SUPERSEDED_KEY, JSON.stringify(next)); } catch { /* storage off: the list lasts this visit */ }
  };
  const supersede = (ticketId: string, fittingId: string, returned: boolean) =>
    setSuperseded([...supersededList.value.filter((x) => x.fittingId !== fittingId), { ticketId, fittingId, at: now(), returned }]);
  const writeQueue = (q: Queued[]) => {
    try { localStorage.setItem(QUEUE_KEY, JSON.stringify(q)); } catch { /* storage off: the read waits for a tap */ }
    o.onQueueChange?.();
  };
  const ownsQueue = () => !o.account || app.repo.owner() === o.account();

  /**
   * `cloud`: "Use the cloud for this note" (spec 5c) skips the device model for this read. `queued`: the draft's
   * handVersion when this read was queued; a read that waited for signal passes it.
   */
  async function run(tid: string, fid: string, from = 0, cloud = false, queued?: string) {
    const tk = app.repo.ticket(tid);
    const f = tk && app.repo.fittings(tid).find((x) => x.id === fid);
    if (!tk || !f) return;
    // Spec C 3747: the tailor confirmed the draft while the read waited. It is superseded and sends nothing. A draft
    // edited by hand still reads once; its answer is offered apart ("Review returned lines") and never lands on it.
    if (queued !== undefined && f.status !== 'draft') { supersede(tid, fid, false); return; }
    if (f.status !== 'draft' || !f.noteText.trim() || running.has(fid)) return;
    // Spec 5c planRead (T-22). "Use the cloud for this note" plans as if no device model were here. The What goes up
    // answer is taken by the router at the call itself, so the plan here has no sheet yet.
    const g = cloud ? 'missing' : gateState(gate.current().kind);
    const plan = planRead({ gate: g, cloud: app.cloudAllowed.value && !app.repo.shop()?.deviceOnly, online: app.online.value, preview: 'none' });
    if (plan.kind === 'hand') {
      setE(fid, 'err.deviceMissing');
      return;
    }
    const deviceReady = plan.kind === 'call' && plan.shape === 'small';
    // No signal and no device model: the read waits for signal now. A cloud call would first wait about 40 s for an
    // App Check token (reCAPTCHA cannot load offline) and only then fail.
    if (plan.kind === 'queue') {
      writeQueue([...readQueue().filter(([, x]) => x !== fid), [tid, fid, queued ?? handVersion(f)]]);
      setE(fid, 's6.waitingCloud');
      return;
    }
    // "Read the rest" adds to this reading; only a new reading from the start waits as a proposal.
    const again = from === 0 && f.lines.some((l) => l.origin !== 'manual');
    const ctl = new AbortController();
    let waitingForSignIn = false;
    running.set(fid, ctl);
    setE(fid, null);
    app.usage.count('note_read_start');
    try {
      const earlier = app.work.stateLines(tid).map(earlierOf);
      const r = await readNote(router, {
        note: f.noteText, clauses: f.review.clauses, garment: tk.garment, earlier, unit: shopUnit(), deviceReady, newId: o.newId,
        signal: ctl.signal, from, onProgress: (part, of) => setP(fid, { part, of }), ...(plan.kind === 'call' ? { mode: plan.mode } : {}),
      });
      // Merge onto the newest copy: the person may have added a line while the model read.
      const latest = app.repo.fittings(tid).find((x) => x.id === fid);
      // Spec C 3747: changed by hand while the answer was on its way. The answer waits for "Use new lines" and never
      // lands on the tailor's work; S14 offers "Review returned lines".
      if (queued !== undefined && !ctl.signal.aborted && (!latest || latest.status !== 'draft' || handVersion(latest) !== queued)) {
        if (latest?.status === 'draft') setProposal(fid, r);
        supersede(tid, fid, true);
      } else if (latest && latest.status === 'draft' && !ctl.signal.aborted) {
        if (again) setProposal(fid, r); else await app.work.saveFitting(tk, mergeRead(latest, r, now()));
        setRest(fid, r.next);
      }
      app.usage.count('note_read_end');
    } catch (e) {
      // A cloud read that had started and lost signal: S6 says how many sentences were not read (spec S6 No signal).
      if (ctl.signal.aborted) return;
      if (e instanceof WaitingForSignIn) {
        waitingForSignIn = true;
        writeQueue([...readQueue().filter(([, x]) => x !== fid), [tid, fid, queued ?? handVersion(f)]]);
        setE(fid, 'wait.sign_in');
      } else {
        const lost = !deviceReady && e instanceof HybridError && e.kind === 'offline';
        setE(fid, lost ? 's6.signalLost' : errorKey(e));
        app.usage.count('note_read_fail');
        count429(e);
      }
    } finally {
      running.delete(fid);
      setP(fid, null);
      if (waitingForSignIn && app.account.value && ownsQueue()) resumeWaiting();
    }
  }

  const second = new Set<string>();
  // Spec 5c: a second reader refused by App Check stays saved (waiting) and is not tried again in this run of the app.
  const checkRefused = new Set<string>();
  // `quietly`: an opened ticket asks again without ever showing What goes up (o.quiet, which the sheet's ask reads).
  async function runSecond(tid: string, fid: string, quietly = false) {
    if (checkRefused.has(fid)) return;
    const tk = app.repo.ticket(tid);
    const f = tk && app.repo.fittings(tid).find((x) => x.id === fid);
    const shop = app.repo.shop();
    if (!tk || !f || f.status !== 'confirmed' || f.secondReader.status !== 'waiting' || second.has(fid)) return;
    if (!shop?.secondReader || shop.deviceOnly || !app.cloudAllowed.value || !app.online.value) return;
    if (o.config && !o.config.bool('second_reader_enabled')) return;
    if (quietly && !o.quiet) return;
    second.add(fid);
    if (!quietly) app.usage.count('second_read_start');
    try {
      const firstModel = f.readBy === 'cloud' || f.readBy === 'mixed' ? o.config?.modelList('read_chain')[0] ?? null : null;
      const earlier = app.work.stateLines(tid, f.seq - 1).map(earlierOf);
      const sr = await secondRead(router, {
        f, garment: tk.garment, earlier, unit: shopUnit(), firstModel, newId: o.newId, now: now(), ...(quietly ? { quiet: o.quiet! } : {}),
      });
      const latest = app.repo.fittings(tid).find((x) => x.id === fid)!;
      if (JSON.stringify(sr) !== JSON.stringify(latest.secondReader)) await app.work.saveFitting(tk, { ...latest, secondReader: sr });
      // 4h: end only for a finished reading; a reading left waiting (quota, signal, consent) is neither (as Android).
      // A quiet try counts only once it finishes: with no yes held it sends nothing, so it never started.
      if (quietly && sr.status !== 'waiting') app.usage.count('second_read_start');
      if (sr.status === 'failed') app.usage.count('second_read_fail');
      else if (sr.status === 'agreed' || sr.status === 'differs') app.usage.count('second_read_end');
    } catch (e) {
      if (e instanceof HybridError && e.kind === 'app_check') checkRefused.add(fid);
      app.usage.count('second_read_fail'); count429(e);
    } finally { second.delete(fid); }
  }

  // C6. Only the masked list is kept while it waits (spec 5f).
  const found = signal<PriceImport | null>(null);
  const digits = () => currencyDigits(app.repo.shop()?.currency ?? 'USD');
  const readPrices = async (text: string) => {
    // T-37: with Device model only on, the price list (a cloud read) is not read, whatever asks for it.
    if (app.repo.shop()?.deviceOnly || !app.cloudAllowed.value) return { rows: [], dropped: 0, failedBlocks: 0, waiting: false };
    app.usage.count('prices_import_start');
    // The price list is read in the cloud: with no signal it waits at once (no App Check token wait).
    if (!app.online.value) { app.usage.count('prices_import_fail'); return { rows: [], dropped: 0, failedBlocks: 0, waiting: true }; }
    try {
      const r = await importPriceList(router, text, { digits: digits(), newId: o.newId });
      if (r.waiting || (r.failedBlocks && !r.rows.length)) app.usage.count('prices_import_fail'); else app.usage.count('prices_import_end');
      return r;
    } catch (e) { app.usage.count('prices_import_fail'); count429(e); throw e; }
  };
  const queuePrices = (text: string) => {
    try { localStorage.setItem(PRICE_KEY, mask(text.slice(0, 20000))); } catch { /* storage off */ }
    o.onQueueChange?.();
  };

  const copyMemory = createCopyMemory(); // R-32: a copy cut off by signal goes on from its first batch not done
  const hooks: Hooks = {
    readPrices, queuePrices,
    resumeWaiting,
    async makeCopy(sentences, lang) {
      app.usage.count('copy_start');
      // No signal and no device model: needs signal now, with no cloud call. With a device model the router keeps it
      // on the device (it knows the signal).
      if (!app.online.value && gate.current().kind !== 'available') { app.usage.count('copy_fail'); return { status: 'needsSignal' }; }
      const r = await makeCopy(router, sentences, lang, {
        memory: copyMemory,
        deviceOnly: !!app.repo.shop()?.deviceOnly || !app.cloudAllowed.value, deviceReady: gate.current().kind === 'available',
      });
      if (r.status === 'ok') app.usage.count('copy_end'); else app.usage.count('copy_fail');
      return r;
    },
    takeFoundPrices() { const f = found.value; found.value = null; return f; },
    afterConfirm(tid, fid) { void runSecond(tid, fid); },
    ticketOpened(tid) { for (const f of app.repo.fittings(tid)) void runSecond(tid, f.id, true); },
    startRead(tid, fid, opts) { void run(tid, fid, 0, !!opts?.cloud); },
    rest: (fid) => restOf.value[fid] !== undefined,
    readRest(tid, fid) { void run(tid, fid, restOf.value[fid] ?? 0); },
    async queueRead(tid, fid) {
      const q = readQueue().filter(([, f]) => f !== fid);
      const f = app.repo.fittings(tid).find((x) => x.id === fid);
      writeQueue([...q, f ? [tid, fid, handVersion(f)] : [tid, fid]]);
    },
    superseded: () => supersededList.value,
    dropSuperseded(fid) { setSuperseded(supersededList.value.filter((x) => x.fittingId !== fid)); },
    progress: (fid) => progress.value[fid] ?? null,
    error: (fid) => {
      const key = errors.value[fid];
      return key === 'wait.sign_in' ? waitMessageKey(app) : key ?? null;
    },
    proposal: (fid) => (proposals.value[fid] ? { lines: proposals.value[fid].lines.length } : null),
    async useNew(tid, fid) {
      const tk = app.repo.ticket(tid);
      const latest = app.repo.fittings(tid).find((x) => x.id === fid);
      const r = proposals.value[fid];
      setProposal(fid, null);
      if (r) setSuperseded(supersededList.value.filter((x) => x.fittingId !== fid));
      if (tk && latest && latest.status === 'draft' && r) await app.work.saveFitting(tk, useNewLines(latest, r, now()));
    },
    stop(fid) { running.get(fid)?.abort(); },
    refresh() { void gate.refresh(); },
    download() {
      app.usage.count('model_get_start');
      void gate.get().then((g) => { if (g.kind === 'available') app.usage.count('model_get_end'); else app.usage.count('model_get_fail'); })
        .catch(() => { app.usage.count('model_get_fail'); });
    },
  };

  // Queued work can resume after the connection returns or a pending sign in finishes.
  function resumeWaiting() {
    if (!app.online.value) return;
    const q = readQueue();
    if (q.length) {
      writeQueue([]);
      for (const [tid, fid, v] of q) void run(tid, fid, 0, false, v ?? undefined);
    }
    // A price list that waited for signal.
    let waiting: string | null = null;
    try { waiting = localStorage.getItem(PRICE_KEY); } catch { /* storage off */ }
    if (waiting && app.cloudAllowed.value && !app.repo.shop()?.deviceOnly) {
      try { localStorage.removeItem(PRICE_KEY); } catch { /* storage off */ }
      o.onQueueChange?.();
      void readPrices(waiting).then((r) => { if (r.waiting) queuePrices(waiting!); if (r.rows.length) found.value = r; }).catch(() => queuePrices(waiting!));
    }
    // Second readers that waited for signal.
    for (const tk of app.repo.tickets()) for (const f of app.repo.fittings(tk.id)) if (f.status === 'confirmed' && f.secondReader.status === 'waiting') void runSecond(tk.id, f.id);
  }
  app.online.subscribe((on) => { if (on) resumeWaiting(); });
  app.account.subscribe((account) => { if (account && ownsQueue()) resumeWaiting(); });
  return hooks;
}
