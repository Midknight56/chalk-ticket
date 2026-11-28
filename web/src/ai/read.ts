// The model read (spec 6c, 16.A1, 16.A12). The device reads small parts; with no device model the cloud reads the
// whole note once. The model only proposes: shared code grounds every quote in the note and builds the lines.
import { earlierText, EARLIER_CAP, type EarlierLine } from '@shared/logic/earlier';
import type { Unit } from '@shared/logic/units';
import { HybridError, type FeatureSpec, type Router } from '@kit/index';
import { compareReadings } from '@shared/logic/compare';
import { t } from '../strings';
import { smallChunks, wholeChunk } from '@shared/logic/chunk';
import { checkRead, type Dropped, type WireLine } from '@shared/logic/check';
import type { Clause, Garment, Line } from '@shared/logic/types';
import readTxt from '@shared/prompts/read.txt?raw';
import repairTxt from '@shared/prompts/repair.txt?raw';
import limits from '@shared/rules/limits.json';
import type { FittingRec, SecondReaderRec } from '../data/types';
import { runTrace } from '../app/runTrace';

type Side = 'device' | 'cloud' | 'unknown';
/** The side the SDK reported. No reported side (the kit then says cloud with sourceReported false) is unknown (R40). */
const sideOf = (r: { source?: string | null; sourceReported?: boolean }): Side => (r.sourceReported === false ? 'unknown' : r.source === 'device' ? 'device' : 'cloud');

export const FEATURES: FeatureSpec[] = [
  // C1: small parts, the device first.
  { id: 'c1_read', mode: 'PREFER_ON_DEVICE', modelListKey: 'model_read_cloud', output: 'json', schemaId: 'ai/read.wire.json' },
  // C4: the whole note, too large for the device, so the cloud only (16.A12).
  { id: 'c4_read_whole', mode: 'ONLY_IN_CLOUD', modelListKey: 'model_read_cloud', output: 'json', schemaId: 'ai/read-whole.wire.json' },
  // C5: the second reader, a different cloud model, same whole shape.
  // A second reader answer took 29.5 s on Android (17 Nov), so it gets 90 s.
  // 20 s: the heavy model answers in 7 to 9 s or not at all (timed live, 25 Nov), and the tailor approves soon after
  // Confirm lines, so a silent model is left while the next one can still answer in time.
  { id: 'c5_second', mode: 'ONLY_IN_CLOUD', modelListKey: 'model_second_reader', output: 'json', schemaId: 'ai/read-whole.wire.json', cloudTimeoutMs: 20_000 },
];

/** [earlier] is the filled {EARLIER} block (shared/logic/earlier.ts, spec line 1315). */
export function readPrompt(garment: Garment | string, earlier: string, text: string): string {
  // Function replacers: a "$" typed in a note stays as typed.
  return readTxt.replace('{GARMENT}', () => String(garment)).replace('{EARLIER}', () => earlier).replace('{TEXT}', () => text);
}

export function readPromptFor(garment: Garment | string, earlier: EarlierLine[], text: string, unit: Unit, whole: boolean): string {
  return readPrompt(garment, earlierText(earlier, text, whole ? EARLIER_CAP.whole : EARLIER_CAP.small, unit), text);
}

export interface ReadInput {
  note: string;
  clauses: Clause[];
  garment: Garment;
  /** The state before this fitting; each chunk's prompt picks its rows (spec line 1315). */
  earlier: EarlierLine[];
  /** The shop's unit, for the amounts in those rows. */
  unit: Unit;
  deviceReady: boolean;
  newId: () => string;
  onProgress?: (part: number, of: number) => void;
  signal?: AbortSignal;
  /** The person already said yes on the What goes up sheet (a queued read). */
  consentGiven?: boolean;
  /** "Read the rest": the first small chunk to read (spec 6c step 4). */
  from?: number;
  /** The mode planRead gave for the small shape (spec 5c): ONLY_ON_DEVICE when the cloud is off for this read. */
  mode?: 'PREFER_ON_DEVICE' | 'ONLY_ON_DEVICE' | 'ONLY_IN_CLOUD';
}
export interface ReadResult {
  lines: Line[]; dropped: Dropped[]; readBy: 'device' | 'cloud' | 'mixed' | 'unknown'; models: string[];
  /** The next chunk when more than 12 remain unread (S6 then offers "Read the rest"), else null. */
  next: number | null;
}

export async function readNote(router: Router, i: ReadInput): Promise<ReadResult> {
  const whole = !i.deviceReady;
  const all = whole ? wholeChunk(i.note) : smallChunks(i.note);
  // Spec 6c step 4: at most 12 chunks in one go; the whole shape is one chunk.
  const from = whole ? 0 : Math.min(Math.max(0, i.from ?? 0), all.length);
  const chunks = all.slice(from, from + limits.chunksPerRead);
  const next = from + chunks.length < all.length ? from + chunks.length : null;
  const lines: Line[] = [];
  const dropped: Dropped[] = [];
  const sources = new Set<Side>();
  const models = new Set<string>();
  for (let n = 0; n < chunks.length; n++) {
    i.onProgress?.(n + 1, chunks.length);
    const chunk = chunks[n];
    const prompt = readPromptFor(i.garment, i.earlier, chunk.text, i.unit, whole);
    const base = { ...(i.signal ? { signal: i.signal } : {}), ...(i.consentGiven ? { consentGiven: true } : {}), ...(!whole && i.mode === 'ONLY_ON_DEVICE' ? { mode: i.mode } : {}) };
    // The same side again, with no second sheet: the person already said yes to this read, and a repair adds only
    // the model's own quotes.
    const again = (side: string | null | undefined) => ({ ...base, consentGiven: true, mode: side === 'device' ? 'ONLY_ON_DEVICE' as const : 'ONLY_IN_CLOUD' as const });
    const check = (answer: WireLine[], origin: Side) =>
      checkRead({ answer, chunk: { text: chunk.text, start: chunk.start }, note: i.note, clauses: i.clauses, garment: i.garment, origin, newId: i.newId });
    let r: Awaited<ReturnType<typeof router.run<{ lines: WireLine[] }>>>;
    try {
      r = await router.run<{ lines: WireLine[] }>(whole ? 'c4_read_whole' : 'c1_read', { prompt }, base);
    } catch (e) {
      if (!(e instanceof HybridError) || e.kind !== 'bad_output') throw e;
      runTrace.log(`bad_output source=${e.source ?? 'none'} model=${e.modelName ?? 'none'} feature=${whole ? 'c4_read_whole' : 'c1_read'}`);
      // Spec 5c: an answer that is not JSON (or breaks the schema) is asked once more. A second bad answer leaves
      // the chunk with no line, so R6 boxes its sentences, and the read goes on.
      try {
        r = await router.run<{ lines: WireLine[] }>(whole ? 'c4_read_whole' : 'c1_read', { prompt }, again(e.source));
      } catch (e2) {
        if (!(e2 instanceof HybridError) || e2.kind !== 'bad_output') throw e2;
        sources.add(e2.source === 'device' ? 'device' : 'cloud');
        if (e2.modelName) models.add(e2.modelName);
        continue;
      }
    }
    let origin = sideOf(r);
    let c = check(r.value?.lines ?? [], origin);
    // Spec 5d (call C4), once per chunk: quotes not in the note go back once on the same side, after the C1 prompt
    // and a blank line. The repaired answer replaces the first; a line that still fails is dropped (R6 boxes its
    // sentence). A repair call that fails keeps the first answer.
    const failed = c.dropped.filter((d) => d.reason === 'quote_not_in_note');
    if (failed.length) {
      const repair = repairTxt.trimEnd().replace('{N}', () => String(failed.length)).replace('{LIST}', () => failed.map((d) => `- "${d.quote}"`).join('\n'));
      try {
        const fixed = await router.run<{ lines: WireLine[] }>(whole ? 'c4_read_whole' : 'c1_read', { prompt: `${prompt}\n\n${repair}` }, again(r.source));
        r = fixed;
        origin = sideOf(fixed);
        c = check(fixed.value?.lines ?? [], origin);
      } catch (e) {
        if (!(e instanceof HybridError) || e.kind === 'app_check') throw e;
      }
    }
    sources.add(origin);
    if (r.modelName) models.add(r.modelName);
    lines.push(...c.lines);
    dropped.push(...c.dropped);
  }
  const readBy = sources.size > 1 ? 'mixed' : sources.has('device') ? 'device' : sources.has('unknown') ? 'unknown' : 'cloud';
  return { lines, dropped, readBy, models: [...models], next };
}

/** The read goes onto the draft: lines added, each clause it covers linked, dropped quotes kept for the sheet. */
export function mergeRead(f: FittingRec, r: ReadResult, now: string): FittingRec {
  // 16.A15 S6: a fitting holds at most 40 lines. Lines past the cap are not added; their clauses stay unread in the note
  // (boxed), and S6 says "This fitting has 40 lines. Continue in another fitting."
  const fits = r.lines.slice(0, Math.max(0, limits.linesPerFitting - f.lines.length));
  const lines = [...f.lines, ...fits];
  const clauses = f.review.clauses.map((c) => {
    const add = fits.filter((l) => l.sourceClauseIds?.includes(c.id)).map((l) => l.id);
    return add.length ? { ...c, lineIds: [...c.lineIds, ...add] } : c;
  });
  return {
    ...f, lines, review: { ...f.review, clauses },
    dropped: [...f.dropped, ...r.dropped.map((d) => ({ quote: d.quote.slice(0, 280), reason: d.reason }))].slice(0, 40),
    readBy: f.readBy === 'none' || f.readBy === r.readBy ? r.readBy : 'mixed',
    readAt: now, updatedAt: now,
  };
}

/**
 * "Use new lines" (16.A1 step 12): a new read replaces only the model's untouched proposals. Lines the tailor added,
 * edited, confirmed or removed stay, and so do the clause marks; the old dropped quotes give way to the new ones.
 */
/**
 * Spec C 3747: the tailor's own work on a draft, as one string: the state, the note and every line made or changed by
 * hand. A read queued with one value and answered when it differs is superseded and never lands on the draft. The
 * model's own untouched lines are left out, so a read that adds them does not change it.
 */
export function handVersion(f: FittingRec): string {
  const mine = f.lines.filter((l) => l.origin === 'manual' || l.status !== 'proposed')
    .map((l) => [l.id, l.part, l.op, l.side, l.amount ?? null, l.unit ?? null, l.status, l.origin]);
  return JSON.stringify([f.status, f.noteText, mine]);
}

export function useNewLines(f: FittingRec, r: ReadResult, now: string): FittingRec {
  const kept = f.lines.filter((l) => l.origin === 'manual' || l.status !== 'proposed');
  const keep = new Set(kept.map((l) => l.id));
  const clauses = f.review.clauses.map((c) => ({ ...c, lineIds: c.lineIds.filter((id) => keep.has(id)) }));
  return mergeRead({ ...f, lines: kept, review: { ...f.review, clauses }, dropped: [] }, r, now);
}

export interface SecondInput {
  f: FittingRec;
  garment: Garment;
  earlier: EarlierLine[];
  unit: Unit;
  /** The cloud model that made the first read, when the cloud made it. */
  firstModel: string | null;
  newId: () => string;
  now: string;
  consentGiven?: boolean;
  /** For a reading that may not show What goes up: the prompt sits here while it runs, and the sheet's ask says no to
   *  it. It still goes up where a yes for that exact text is already held. */
  quiet?: Set<string>;
}

const WAIT = new Set(['rate_limited', 'server_busy', 'offline', 'timeout', 'unauthenticated']);

/** C5 (spec 5e): a second cloud model reads the confirmed note; code compares the two readings (16.A3).
 *  Temporary cloud failures leave it waiting. An explicit refusal ends the request. */
export async function secondRead(router: Router, i: SecondInput): Promise<SecondReaderRec> {
  const note = i.f.noteText;
  const chunk = wholeChunk(note)[0];
  const prompt = readPromptFor(i.garment, i.earlier, note, i.unit, true);
  i.quiet?.add(prompt);
  try {
    for (let attempt = 0; attempt < 2; attempt++) {
      try {
        const r = await router.run<{ lines: WireLine[] }>('c5_second', { prompt }, i.consentGiven ? { consentGiven: true } : {});
        const b = checkRead({ answer: r.value?.lines ?? [], chunk: { text: chunk.text, start: chunk.start }, note, clauses: i.f.review.clauses, garment: i.garment, origin: 'cloud', newId: i.newId });
        const cmp = compareReadings(i.f.lines, b.lines, i.newId);
        const model = r.modelName ?? undefined;
        return {
          status: cmp.status, ...(model ? { model } : {}), at: i.now,
          ...(i.firstModel && model === i.firstModel ? { sameModel: true } : {}),
          diffs: cmp.diffs.slice(0, 24).map((d) => ({
            id: d.id, kind: d.kind, key: d.key.slice(0, 60), text: t(`s9.sr.kind.${d.kind}`).slice(0, 280), quote: d.quote.slice(0, 280), kept: d.kept,
            ...(d.candidate ? { candidate: d.candidate } : {}), ...(d.aLineId ? { confirmedLineId: d.aLineId } : {}),
          })),
        };
      } catch (e) {
        const kind = e instanceof HybridError ? e.kind : 'other';
        if (kind === 'declined') return i.quiet ? i.f.secondReader : { status: 'off', at: i.now, diffs: [] };
        if (kind === 'cloud_off') return i.f.secondReader;
        if (WAIT.has(kind)) return { ...i.f.secondReader, status: 'waiting', at: i.f.secondReader.at ?? i.now };
        // Spec 5c App Check refused: the saved reading stays waiting and the caller holds it until the next app start.
        if (kind === 'app_check') throw e;
        if (kind !== 'bad_output') return { status: 'failed', at: i.now, diffs: [] };
      }
    }
    return { status: 'failed', at: i.now, diffs: [] };
  } finally { i.quiet?.delete(prompt); }
}
