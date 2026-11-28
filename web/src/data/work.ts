// Every action a tailor takes, on the device store. No model and no Firebase here: the AI calls and sync sit on top.
import { newId as kitId } from '@kit/index';
import enums from '@shared/rules/enums.json';
import limits from '@shared/rules/limits.json';
import { mask } from '@shared/logic/mask';
import { normalizeNote, splitClauses } from '@shared/logic/chunk';
import { sha256Hex, approvalDigest, versionCode } from '@shared/logic/digest';
import { pinsFor, type PinResult } from '@shared/logic/pins';
import { computeState, type StateLine } from '@shared/logic/state';
import { cutDigest, findForks, isStale, type ForkResult } from '@shared/logic/approve';
import { chooseCut } from '@shared/logic/answer';
import { matchRow, linePrice, totals as sumTotals, type Totals } from '@shared/logic/price';
import { nmOf, parseAmountField, type Unit } from '@shared/logic/units';
import { sentenceFor, whereOf } from '@shared/logic/sentences';
import { addDays, todayLocal } from '@shared/logic/dates';
import { duplicateNumbers, newNumber } from '@shared/logic/ticketNumber';
import type { Garment, Line } from '@shared/logic/types';
import { t } from '../strings';
import type { Repo } from './repo';
import type { FittingRec, PriceRow, Shop, Ticket, TicketState, VersionLine, VersionRec } from './types';

export type QueueFilter = 'toRead' | 'toApprove' | 'toSew' | 'ready' | 'all';
const OPEN = enums.OPEN_STATES as TicketState[];
const FILTER: Record<QueueFilter, TicketState[]> = {
  toRead: ['draft'], toApprove: ['fitted'], toSew: ['approved', 'in_work'], ready: ['ready'], all: OPEN,
};

export interface LineInput {
  id?: string;
  part: Line['part']; op: Line['op']; side: Line['side'];
  amount?: number; amountText?: string; unit: Line['unit']; basis: Line['basis'];
  quote?: string; quoteStart?: number; quoteEnd?: number; remark?: string;
  /** Taper only (16.A2): left out, an edit keeps the line's own values. */
  extent?: string; measurementScope?: Line['measurementScope'];
}

export interface ApprovalDraft { lines: VersionLine[]; totals: Totals; choose: Record<string, PriceRow[]> }

export interface WorkOptions { now?: () => Date; newId?: () => string; pickNumber?: () => number; platform?: 'web' }

/** startShop was asked for while a shop is already saved. Nothing was written. */
export class ShopExistsError extends Error {
  constructor() { super('a shop is already started'); this.name = 'ShopExistsError'; }
}

export function createWork(repo: Repo, o: WorkOptions = {}) {
  const now = o.now ?? (() => new Date());
  const id = o.newId ?? kitId;
  const stamp = () => now().toISOString();
  const today = () => todayLocal(now());
  const shop = (): Shop => { const s = repo.shop(); if (!s) throw new Error('no shop'); return s; };
  const unit = (): Unit => shop().unit;
  const save = async (tk: Ticket) => { await repo.saveTicket({ ...tk, updatedAt: stamp() }); return repo.ticket(tk.id)!; };

  function stateLines(ticketId: string, uptoSeq?: number): StateLine[] {
    return computeState(repo.fittings(ticketId), { shopUnit: unit(), uptoSeq }).lines;
  }

  function prepareNote(tk: Ticket, raw: string): string {
    const name = tk.customerRef ? repo.customer(tk.customerRef)?.name : undefined;
    return normalizeNote(mask(raw.slice(0, limits.noteMaxChars), name));
  }

  function cutOf(tk: Ticket, l: StateLine): 'cut' | 'turn_up' | null {
    if (l.nm === undefined) return null;
    const found = l.keys.map((k) => tk.cutChoices.find((c) => c.key === k && c.nm === l.nm && c.instructionDigest === cutDigest(k, l.op, l.nm!))?.choice);
    return found.length && found.every((c) => c && c === found[0]) ? found[0]! : null;
  }
  const needsCut = (l: StateLine) => l.op === 'shorten' && l.kind === 'change' && l.nm !== undefined;

  const work = {
    stamp,
    prepareNote,
    defaultDue: () => addDays(today(), 7),
    freeNumber: () => newNumber(new Set(repo.tickets().map((x) => x.number)), o.pickNumber),

    /**
     * First run only. It reads the store again first, so a second tab still on the first run screen finds the shop the
     * other tab saved and is refused, and the saved shop is never written over (20 Nov).
     */
    async startShop(p: { unit: Unit; currency: string }): Promise<Shop> {
      if (!repo.shop()) await repo.reload();
      if (repo.shop()) throw new ShopExistsError();
      const s: Shop = {
        schemaVersion: 1, shopId: id(), shopName: '', unit: p.unit, currency: p.currency, taxPct: 0, rushPct: 0,
        deviceOnly: false, secondReader: true, shareUsage: true, printName: false, deleting: false, createdAt: stamp(), updatedAt: stamp(),
      };
      await repo.saveShop(s);
      return s;
    },
    async updateShop(patch: Partial<Shop>): Promise<Shop> {
      const s = { ...shop(), ...patch, updatedAt: stamp() };
      await repo.saveShop(s);
      return s;
    },

    async newTicket(p: { garment: Garment; label: string; dueDate: string; rush: boolean; number?: string; customer?: { name: string; phone?: string; email?: string } }): Promise<Ticket> {
      let customerRef: string | undefined;
      if (p.customer && p.customer.name.trim()) {
        customerRef = id();
        await repo.saveCustomer({ id: customerRef, name: p.customer.name.trim().slice(0, 80), ...(p.customer.phone ? { phone: p.customer.phone } : {}), ...(p.customer.email ? { email: p.customer.email } : {}), createdAt: stamp(), updatedAt: stamp() });
      }
      const tk: Ticket = {
        schemaVersion: 1, id: id(), number: p.number ?? work.freeNumber(), garment: p.garment, label: p.label.slice(0, 60),
        dueDate: p.dueDate, rush: p.rush, state: 'draft', fittingCount: 0, currentVersion: 0, approvedFittingSeq: 0, stale: false,
        openPins: 0, remarks: [], allowances: [], cutChoices: [], ...(customerRef ? { customerRef } : {}),
        createdAt: stamp(), updatedAt: stamp(), createdOn: 'web',
      };
      await repo.saveTicket(tk);
      return tk;
    },
    /** "Start another fitting" on a closed ticket: a linked ticket for the garment as it is now (16.A2). */
    async linkedTicket(old: Ticket): Promise<Ticket> {
      const tk = await work.newTicket({ garment: old.garment, label: old.label, dueDate: work.defaultDue(), rush: false });
      return save({ ...tk, previousTicketId: old.id, ...(old.customerRef ? { customerRef: old.customerRef } : {}) });
    },
    /**
     * 16.A9 fork check on the confirmed fittings (and the versions). A fitting saved before parent links has no
     * `basedOn`: it counts as built on the fitting one seq before it, so old tickets are one chain.
     */
    forkOf(tk: Ticket): ForkResult {
      const fs = repo.fittings(tk.id).filter((f) => f.status === 'confirmed');
      const before = (seq: number) => fs.find((p) => p.seq === seq - 1)?.id;
      const r = findForks(fs.map((f) => {
        const basedOn = f.basedOn ?? (f.seq > 1 ? before(f.seq) : undefined);
        return { id: f.id, ...(basedOn ? { basedOn } : {}), ...(f.mergedFrom ? { mergedFrom: f.mergedFrom } : {}) };
      }));
      const vs = repo.versions(tk.id);
      const v = findForks(vs.map((x) => {
        const basedOn = x.basedOnVersion ?? (x.n > 1 ? vs.find((p) => p.n === x.n - 1)?.id : undefined);
        return { id: x.id, ...(basedOn ? { basedOn } : {}) };
      }));
      return { ...r, forked: r.forked || v.forked };
    },
    /** The state lines of one branch: its chain of fittings from the head back to the first. */
    branchLines(tk: Ticket, head: string): StateLine[] {
      const chain = new Set(work.forkOf(tk).branches[head] ?? []);
      return computeState(repo.fittings(tk.id).filter((f) => chain.has(f.id)), { shopUnit: unit() }).lines;
    },
    /**
     * S20 (16.A9 step 4). "Use this one" (`heads` = the chosen head) or "Review both" (`heads` = every head): a new
     * fitting whose `basedOn` is the first of `heads` and whose `mergedFrom` lists the other heads. Its note holds
     * each branch's current sentences (under "Branch n" when more than one), and its lines copy those state lines as
     * proposed, each quoting its sentence. Nothing adds automatically and nothing is deleted.
     */
    async mergeFitting(tk: Ticket, heads: string[]): Promise<FittingRec> {
      const fork = work.forkOf(tk);
      const groups = heads.map((h) => ({ n: fork.heads.indexOf(h) + 1, lines: work.branchLines(tk, h) }));
      const note = groups.map((g) => {
        const text = g.lines.map((l) => sentenceFor(l)).join(' ');
        return heads.length > 1 ? `${t('s20.branch', { n: g.n })}: ${text}` : text;
      }).join('\n');
      let f = work.newFitting(tk, note);
      f = { ...f, basedOn: heads[0]!, ...(fork.heads.length > 1 ? { mergedFrom: fork.heads.filter((h) => h !== heads[0]) } : {}) };
      let at = 0;
      for (const g of groups) {
        for (const l of g.lines) {
          const s = sentenceFor(l);
          const start = f.noteText.indexOf(s, at);
          if (start >= 0) at = start + s.length;
          const src = l.sourceLineIds.length === 1 ? repo.fittings(tk.id).flatMap((x) => x.lines).find((x) => x.id === l.sourceLineIds[0]) : undefined;
          const same = src && src.nm === l.nm && src.unit === l.unit;
          const amount = l.nm === undefined || l.unit === 'none' ? undefined : same && src.amount !== undefined ? src.amount : Number((l.nm / (l.unit === 'in' ? 25_400_000 : 10_000_000)).toFixed(4));
          f = work.putLine(f, {
            part: l.part, op: l.op, side: l.side, unit: l.unit === 'none' ? 'none' : l.unit, basis: 'total',
            ...(amount !== undefined ? { amount, amountText: same && src.inputText ? src.inputText : String(amount) } : {}),
            ...(start >= 0 ? { quoteStart: start, quoteEnd: start + s.length } : { quote: s }), ...(l.remark ? { remark: l.remark } : {}),
          });
        }
      }
      await work.saveFitting(tk, f);
      return repo.fittings(tk.id).find((x) => x.id === f.id)!;
    },
    /** True when the ticket summary counts fittings this device does not hold yet (16.A15 S4/S6). */
    notCached: (tk: Ticket) => repo.fittings(tk.id).length < tk.fittingCount,
    /** At 20 confirmed fittings the next fitting goes on a linked ticket (16.A2 Draft fitting). */
    fittingsFull: (tk: Ticket) => repo.fittings(tk.id).filter((f) => f.status === 'confirmed').length >= limits.fittingsPerTicket,
    /** Rule R17: an open ticket made later than another open ticket with the same number. */
    needsRenumber: (tk: Ticket) => duplicateNumbers(repo.tickets()).has(tk.id),
    /** "Renumber" (R17, 6i): a new number not on any ticket here; the next version's paper carries it. */
    async renumber(tk: Ticket): Promise<Ticket> { return save(work.afterDetails(tk, { ...tk, number: work.freeNumber() })); },
    /**
     * New fitting after work starts (16.A2), "No work done": a revision on this ticket. The old work order goes stale
     * and the ticket is fitted again, so the new fitting can be approved.
     */
    async reviseAfterWork(tk: Ticket): Promise<Ticket> { return save({ ...tk, state: 'fitted', stale: true }); },
    /** Sets, changes or clears the customer kept on this device for a ticket. */
    async setCustomer(tk: Ticket, c: { name: string; phone?: string; email?: string }): Promise<Ticket> {
      const name = c.name.trim();
      if (!name) {
        if (tk.customerRef) await repo.deleteCustomer(tk.customerRef);
        const { customerRef: _gone, ...rest } = tk;
        return save(rest as Ticket);
      }
      const cid = tk.customerRef ?? id();
      const old = repo.customer(cid);
      await repo.saveCustomer({ id: cid, name: name.slice(0, 80), ...(c.phone ? { phone: c.phone } : {}), ...(c.email ? { email: c.email } : {}), createdAt: old?.createdAt ?? stamp(), updatedAt: stamp() });
      return save({ ...tk, customerRef: cid });
    },
    /** Cloth there to let out, per part and side (R12). One record per part and side. */
    async setAllowance(tk: Ticket, al: { part: Line['part']; side: 'left' | 'right' | 'none'; amount: number; unit: 'cm' | 'in' }): Promise<Ticket> {
      const cur = repo.ticket(tk.id) ?? tk;
      const rest = cur.allowances.filter((x) => !(x.part === al.part && x.side === al.side));
      return save({ ...cur, allowances: [...rest, al].slice(0, 20) });
    },
    async editTicket(tk: Ticket, patch: Partial<Pick<Ticket, 'garment' | 'label' | 'dueDate' | 'rush'>>): Promise<Ticket> {
      return save(work.afterDetails(tk, { ...tk, ...patch, label: (patch.label ?? tk.label).slice(0, 60) }));
    },
    /** The approved version's snapshot no longer matches the ticket's number, garment, label, due date or rush. */
    detailsChanged(tk: Ticket): boolean {
      const v = tk.currentVersionId ? repo.versions(tk.id).find((x) => x.id === tk.currentVersionId) : undefined;
      if (!v) return false;
      const s = v.ticketSnapshot;
      return s.number !== tk.number || s.garment !== tk.garment || s.label !== tk.label || s.dueDate !== tk.dueDate || s.rush !== tk.rush;
    },
    /**
     * R-10 (16.A17): details changed after approval. The version keeps its snapshot; an approved ticket or one in work
     * goes out of date and back to fitted, so the current work needs a new approval. A ready, picked up or cancelled
     * ticket keeps its state (its work is done).
     */
    afterDetails(old: Ticket, next: Ticket): Ticket {
      if (next.stale || (old.state !== 'approved' && old.state !== 'in_work') || !work.detailsChanged(next)) return next;
      return { ...next, stale: true, state: 'fitted' };
    },

    /** A draft fitting with the masked note cut into clauses. Not saved. */
    newFitting(tk: Ticket, raw: string): FittingRec {
      // 16.A9: the newest confirmed fitting this device knows; left out when there is none (never null).
      const base = repo.fittings(tk.id).filter((x) => x.status === 'confirmed').pop();
      const f: FittingRec = {
        schemaVersion: 1, id: id(), seq: repo.fittings(tk.id).length + 1, ...(base ? { basedOn: base.id } : {}), noteText: '', readBy: 'none', status: 'draft', lines: [],
        remarks: [], dropped: [], removedKeys: [], asymOk: [], secondReader: { status: shop().secondReader && !shop().deviceOnly ? 'waiting' : 'off', diffs: [] }, // T-37: off with Device model only
        review: { noteDigest: '', clauses: [] }, createdOn: 'web', createdAt: stamp(), updatedAt: stamp(),
      };
      return work.setNote(tk, f, raw);
    },
    /** Masks and normalizes the note, then cuts it into clauses again. Lines are kept. */
    setNote(tk: Ticket, f: FittingRec, raw: string): FittingRec {
      const note = prepareNote(tk, raw);
      const clauses = splitClauses(note).map((c) => ({ id: id(), start: c.start, end: c.end, decision: 'pending' as const, lineIds: [] }));
      return { ...f, noteText: note, review: { noteDigest: sha256Hex(note), clauses } };
    },
    async saveFitting(tk: Ticket, f: FittingRec) { await repo.saveFitting(tk.id, { ...f, updatedAt: stamp() }); },
    async discardDraft(tk: Ticket, fittingId: string) { await repo.deleteDraftFitting(tk.id, fittingId); },
    /** The draft fitting still open on a ticket, if any. */
    draftOf: (ticketId: string) => repo.fittings(ticketId).find((f) => f.status === 'draft'),

    /** Adds a line by hand, or changes one (S7). */
    putLine(f: FittingRec, p: LineInput): FittingRec {
      const old = p.id ? f.lines.find((l) => l.id === p.id) : undefined;
      let nm: number | undefined;
      if (p.amount !== undefined && p.unit !== 'none') {
        const r = parseAmountField(p.amountText ?? String(p.amount));
        if (r.ok) nm = nmOf(r.value, p.unit).nm;
      }
      const start = p.quoteStart ?? old?.quoteStart ?? -1;
      const end = p.quoteEnd ?? old?.quoteEnd ?? -1;
      const line: Line = {
        id: old?.id ?? id(), part: p.part, op: p.op, side: p.side, unit: p.unit, basis: p.basis,
        quote: start >= 0 ? f.noteText.slice(start, end) : (p.quote ?? ''), quoteStart: start, quoteEnd: end,
        ...(old?.sourceClauseIds && start === old.quoteStart && end === old.quoteEnd ? { sourceClauseIds: old.sourceClauseIds } : {}),
        ...(p.amount !== undefined ? { amount: p.amount, inputText: p.amountText ?? String(p.amount), valueConfirmed: true } : {}),
        ...(nm !== undefined ? { nm } : {}), ...(p.remark ? { remark: p.remark.slice(0, 120) } : {}),
        // 16.A2: a taper keeps its extent and scope through an edit; another op has neither.
        ...(p.op === 'taper' && (p.extent ?? old?.extent) ? { extent: (p.extent ?? old!.extent)!.slice(0, 120) } : {}),
        ...(p.op === 'taper' && (p.measurementScope ?? old?.measurementScope) ? { measurementScope: p.measurementScope ?? old!.measurementScope } : {}),
        unitConfirmed: true, partConfirmed: true,
        status: old ? (old.status === 'proposed' ? 'proposed' : 'edited') : 'proposed',
        origin: old?.origin ?? 'manual',
      };
      // 16.A15 S6: at 40 lines a new line is refused (S6 turns "Add line" off and says so); none is pushed out.
      if (!old && f.lines.length >= limits.linesPerFitting) return f;
      const lines = old ? f.lines.map((l) => (l.id === old.id ? line : l)) : [...f.lines, line];
      const clauses = f.review.clauses.map((c) => (start >= 0 && start < c.end && c.start < end && c.decision === 'pending'
        ? { ...c, lineIds: [...new Set([...c.lineIds, line.id])] } : c));
      return { ...f, lines, review: { ...f.review, clauses } };
    },
    /**
     * "Add the instruction to the note" (16.A15 S7): a line with no note source gets its code built sentence at the
     * end of the note, as a new clause linked to the line. The earlier clauses and their marks stay as they are.
     */
    addToNote(f: FittingRec, lineId: string): FittingRec {
      const l = f.lines.find((x) => x.id === lineId);
      if (!l || l.quoteStart >= 0) return f;
      const sentence = sentenceFor({ part: l.part, side: l.side, op: l.op, kind: 'change', nm: l.nm, unit: l.unit });
      const sep = f.noteText && !/\s$/.test(f.noteText) ? ' ' : '';
      const start = f.noteText.length + sep.length;
      const end = start + sentence.length;
      if (end > limits.noteMaxChars) return f;
      const noteText = f.noteText + sep + sentence;
      const clause = { id: id(), start, end, decision: 'pending' as const, lineIds: [l.id] };
      const line = { ...l, quote: sentence, quoteStart: start, quoteEnd: end, sourceClauseIds: [clause.id] };
      return {
        ...f, noteText, lines: f.lines.map((x) => (x.id === l.id ? line : x)),
        review: { noteDigest: sha256Hex(noteText), clauses: [...f.review.clauses, clause] },
      };
    },
    removeLine(f: FittingRec, lineId: string): FittingRec {
      return { ...f, lines: f.lines.map((l) => (l.id === lineId ? { ...l, status: 'rejected' as const } : l)) };
    },
    markRemark(f: FittingRec, clauseId: string): FittingRec {
      const c = f.review.clauses.find((x) => x.id === clauseId);
      if (!c) return f;
      const text = f.noteText.slice(c.start, c.end).trim();
      return {
        ...f, remarks: [...f.remarks, text].slice(0, 20),
        review: { ...f.review, clauses: f.review.clauses.map((x) => (x.id === clauseId ? { ...x, decision: 'remark' as const } : x)) },
      };
    },

    pins(tk: Ticket, f: FittingRec): PinResult {
      const earlier = repo.fittings(tk.id).filter((x) => x.id !== f.id && x.seq < f.seq);
      return pinsFor({
        fitting: f, earlier, clauses: f.review.clauses, ticket: { garment: tk.garment, allowances: tk.allowances as never },
        shopUnit: unit(), secondReader: f.secondReader,
      });
    },

    /** Confirm lines (S6): every proposed line is confirmed, the fitting locks, the ticket moves to "To approve". */
    async confirm(tk: Ticket, f: FittingRec): Promise<Ticket> {
      if (!work.pins(tk, f).canConfirm) throw new Error('a red pin is open');
      const clauses = f.review.clauses.map((c) => (c.decision === 'pending'
        ? { ...c, decision: 'work_shown' as const, lineIds: f.lines.filter((l) => l.quoteStart >= 0 && l.quoteStart < c.end && c.start < l.quoteEnd).map((l) => l.id) }
        : c));
      const done: FittingRec = {
        ...f, status: 'confirmed', confirmedAt: stamp(), readBy: f.readBy === 'none' ? 'manual' : f.readBy,
        lines: f.lines.map((l) => (l.status === 'proposed' ? { ...l, status: 'confirmed' as const } : l)),
        review: { ...f.review, clauses },
      };
      await work.saveFitting(tk, done);
      const fittings = repo.fittings(tk.id);
      const head = repo.ticket(tk.id)!;
      return save({
        ...head, fittingCount: fittings.length, openPins: 0,
        remarks: [...head.remarks, ...done.remarks].slice(0, 20),
        stale: isStale(head.approvedFittingSeq, fittings),
        state: head.state === 'draft' || head.state === 'approved' ? 'fitted' : head.state,
      });
    },

    stateLines,
    isOutOfDate: (tk: Ticket) => isStale(tk.approvedFittingSeq, repo.fittings(tk.id)),
    cutOf,

    async setCut(tk: Ticket, l: StateLine, choice: 'cut' | 'turn_up'): Promise<Ticket> {
      if (l.nm === undefined) return tk;
      let c = tk.cutChoices;
      for (const k of l.keys) c = chooseCut(c, k, l.op, l.nm, choice);
      return save({ ...tk, cutChoices: c });
    },

    /** Why approval is blocked, in one line, or null. */
    approvalBlock(tk: Ticket): string | null {
      // 16.A15: the summary in the cache is no proof its fittings are here; at 50 versions the work goes on a linked ticket.
      if (work.notCached(tk)) return t('s4.notCached');
      if (work.forkOf(tk).forked) return t('s4.fork');
      if (repo.versions(tk.id).length >= limits.versionsPerTicket) return t('s4.linkedFull');
      const last = repo.fittings(tk.id).filter((f) => f.status === 'confirmed').pop();
      if (!last) return t('s4.empty');
      if (repo.fittings(tk.id).some((f) => f.status === 'draft' && f.seq > last.seq && f.lines.length)) return t('s9.blocked.pins');
      if (last.secondReader.status === 'differs' && last.secondReader.diffs.some((d) => d.kind === 'meaning' && !d.kept)) return t('s9.blocked.meaning');
      const l = stateLines(tk.id).find((x) => needsCut(x) && !cutOf(tk, x));
      return l ? t('s9.blocked.cut', { where: whereOf(l.part, l.side) }) : null;
    },

    /** The version lines, priced, with totals (S9). `prices` overrides a line's price by key. */
    approvalDraft(tk: Ticket, prices: Record<string, number> = {}): ApprovalDraft {
      const s = shop();
      // 16.A5: a row keeps its own currency; only rows in the shop's currency price a new version.
      const rows = repo.priceRows().filter((r) => !r.currency || r.currency === s.currency);
      const choose: Record<string, PriceRow[]> = {};
      const lines: VersionLine[] = stateLines(tk.id).map((l) => {
        const key = l.keys.join(',').slice(0, 60);
        const m = matchRow(rows as never, tk.garment, l.part, l.op);
        let priceMinor = 0;
        let priceRowId: string | undefined;
        if (m.kind === 'row') { priceMinor = linePrice(l.side, m.row); priceRowId = m.row.id; }
        if (m.kind === 'choose') choose[key] = m.rows as unknown as PriceRow[];
        if (key in prices) { priceMinor = prices[key]; priceRowId = undefined; }
        const u = l.unit === 'cm' || l.unit === 'in' ? l.unit : undefined;
        return {
          key, part: l.part, side: l.side, op: l.op, kind: l.kind as VersionLine['kind'],
          ...(u ? { unit: u } : {}), ...(l.approx ? { approx: true } : {}), ...(l.nm !== undefined && l.nm >= 1 ? { nm: l.nm } : {}),
          cut: needsCut(l) ? (cutOf(tk, l) ?? 'na') : 'na', priceMinor, ...(priceRowId ? { priceRowId } : {}),
          ...(l.remark ? { remark: l.remark } : {}), sentence: sentenceFor(l).slice(0, 240),
          ...(l.sourceLineIds[0]?.length === 26 ? { sourceLineId: l.sourceLineIds[0] } : {}),
          ...(l.extent ? { extent: l.extent } : {}), ...(l.measurementScope ? { measurementScope: l.measurementScope } : {}),
        };
      });
      const subtotal = lines.reduce((a, l) => a + l.priceMinor, 0);
      return { lines, totals: sumTotals(subtotal, { rush: tk.rush, rushPct: s.rushPct, taxPct: s.taxPct }), choose };
    },

    /** Writes the version once, then the ticket head (S9). */
    async approve(tk: Ticket, d: ApprovalDraft, p: { agreed: boolean }): Promise<VersionRec> {
      const block = work.approvalBlock(tk);
      if (block) throw new Error(block);
      const s = shop();
      const last = repo.fittings(tk.id).filter((f) => f.status === 'confirmed').pop()!;
      const n = repo.versions(tk.id).length + 1;
      const snap = { number: tk.number, garment: tk.garment, label: tk.label, dueDate: tk.dueDate, rush: tk.rush, shopName: s.shopName };
      const at = stamp();
      const digest = approvalDigest({
        lines: d.lines, remarks: tk.remarks, taxMilli: Math.round(s.taxPct * 1000), rushMilli: Math.round(s.rushPct * 1000),
        subtotalMinor: d.totals.subtotalMinor, rushMinor: d.totals.rushMinor, taxMinor: d.totals.taxMinor, totalMinor: d.totals.totalMinor,
        ticketSnapshot: snap, customerAgreed: p.agreed,
      });
      const v: VersionRec = {
        schemaVersion: 1, id: id(), n, fittingId: last.id, ...(tk.currentVersionId ? { basedOnVersion: tk.currentVersionId } : {}),
        fittingSeq: last.seq, lines: d.lines, remarks: tk.remarks, currency: s.currency, taxPct: s.taxPct, rushPct: s.rushPct,
        subtotalMinor: d.totals.subtotalMinor, rushMinor: d.totals.rushMinor, taxMinor: d.totals.taxMinor, totalMinor: d.totals.totalMinor,
        ...(p.agreed ? { customerAgreedAt: at } : {}), secondReader: last.secondReader.status,
        code: versionCode({ number: tk.number, n, lines: d.lines, totalMinor: d.totals.totalMinor }),
        ticketSnapshot: snap, approvalDigest: digest, approvedAt: at, approvedOn: 'web',
      };
      await repo.addVersion(tk.id, v);
      await save({ ...repo.ticket(tk.id)!, state: 'approved', currentVersion: n, currentVersionId: v.id, approvedFittingSeq: last.seq, stale: false });
      return v;
    },

    async setState(tk: Ticket, state: TicketState): Promise<Ticket> { return save({ ...tk, state }); },
    async pickUp(tk: Ticket, paidMinor: number, remark: string): Promise<Ticket> {
      if (!(paidMinor >= 0)) throw new Error(t('s11.err'));
      return save({
        ...tk, state: 'picked_up', pickedUpAt: stamp(), paidMinor,
        remarks: remark.trim() ? [...tk.remarks, remark.trim().slice(0, 280)].slice(0, 20) : tk.remarks,
      });
    },

    queue(filter: QueueFilter, search = ''): Ticket[] {
      const q = search.trim().toLowerCase();
      return repo.tickets().filter((x) => FILTER[filter].includes(x.state))
        .filter((x) => !q || x.number.toLowerCase().includes(q) || x.label.toLowerCase().includes(q))
        .sort((a, b) => (a.dueDate < b.dueDate ? -1 : a.dueDate > b.dueDate ? 1 : a.number < b.number ? -1 : 1));
    },
    history(search: string): Ticket[] {
      const q = search.trim().toLowerCase();
      return repo.tickets().filter((x) => x.state === 'picked_up' || x.state === 'cancelled')
        .filter((x) => !q || x.number.toLowerCase().includes(q) || x.label.toLowerCase().includes(q) || x.garment.includes(q))
        .sort((a, b) => (a.updatedAt < b.updatedAt ? 1 : -1));
    },

    async savePrice(p: Omit<PriceRow, 'schemaVersion' | 'id' | 'currency' | 'origin' | 'createdAt' | 'updatedAt'> & { id?: string; origin?: PriceRow['origin'] }): Promise<PriceRow> {
      const old = p.id ? repo.priceRows().find((r) => r.id === p.id) : undefined;
      const row: PriceRow = {
        schemaVersion: 1, id: old?.id ?? p.id ?? id(), label: p.label.slice(0, 60), garment: p.garment, part: p.part, op: p.op,
        priceMinor: p.priceMinor, currency: shop().currency, chargeScope: p.chargeScope, origin: old?.origin ?? p.origin ?? 'manual',
        ...(p.quote ? { quote: p.quote } : {}), createdAt: old?.createdAt ?? stamp(), updatedAt: stamp(),
      };
      await repo.savePriceRow(row);
      return row;
    },
  };
  return work;
}

export type Work = ReturnType<typeof createWork>;
