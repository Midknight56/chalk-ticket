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
import limits from '@shared/rules/limits.json';
import type { FittingRec, SecondReaderRec } from '../data/types';

export const FEATURES: FeatureSpec[] = [
  // C1: small parts, the device first.
  { id: 'c1_read', mode: 'PREFER_ON_DEVICE', modelListKey: 'model_read_cloud', output: 'json', schemaId: 'ai/read.wire.json' },
  // C4: the whole note, too large for the device, so the cloud only (16.A12).
  { id: 'c4_read_whole', mode: 'ONLY_IN_CLOUD', modelListKey: 'model_read_cloud', output: 'json', schemaId: 'ai/read-whole.wire.json' },
  // C5: the second reader, a different cloud model, same whole shape.
  // A second reader answer took 29.5 s on Android (17 Nov), so it gets 90 s.
  { id: 'c5_second', mode: 'ONLY_IN_CLOUD', modelListKey: 'model_second_reader', output: 'json', schemaId: 'ai/read-whole.wire.json', cloudTimeoutMs: 90_000 },
];

/** [earlier] is the filled {EARLIER} block (shared/logic/earlier.ts, spec line 1315). */
export function readPrompt(garment: Garment | string, earlier: string, text: string): string {
  // Function replacers: a "$" typed in a note stays as typed.
  return readTxt.replace('{GARMENT}', () => String(garment)).replace('{EARLIER}', () => earlier).replace('{TEXT}', () => text);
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
}
export interface ReadResult {
  lines: Line[]; dropped: Dropped[]; readBy: 'device' | 'cloud' | 'mixed'; models: string[];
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
  const sources = new Set<'device' | 'cloud'>();
  const models = new Set<string>();
  for (let n = 0; n < chunks.length; n++) {
    i.onProgress?.(n + 1, chunks.length);
    const chunk = chunks[n];
    const r = await router.run<{ lines: WireLine[] }>(whole ? 'c4_read_whole' : 'c1_read', { prompt: readPrompt(i.garment, earlierText(i.earlier, chunk.text, whole ? EARLIER_CAP.whole : EARLIER_CAP.small, i.unit), chunk.text) }, {
      ...(i.signal ? { signal: i.signal } : {}), ...(i.consentGiven ? { consentGiven: true } : {}),
    });
    const origin = r.source === 'device' ? 'device' : 'cloud';
    sources.add(origin);
    if (r.modelName) models.add(r.modelName);
    const c = checkRead({ answer: r.value?.lines ?? [], chunk: { text: chunk.text, start: chunk.start }, note: i.note, clauses: i.clauses, garment: i.garment, origin, newId: i.newId });
    lines.push(...c.lines);
    dropped.push(...c.dropped);
  }
  const readBy = sources.size === 2 ? 'mixed' : sources.has('device') ? 'device' : 'cloud';
  return { lines, dropped, readBy, models: [...models], next };
}

/** The read goes onto the draft: lines added, each clause it covers linked, dropped quotes kept for the sheet. */
export function mergeRead(f: FittingRec, r: ReadResult, now: string): FittingRec {
  const lines = [...f.lines, ...r.lines];
  const clauses = f.review.clauses.map((c) => {
    const add = r.lines.filter((l) => l.sourceClauseIds?.includes(c.id)).map((l) => l.id);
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
}

const WAIT = new Set(['rate_limited', 'server_busy', 'offline', 'timeout', 'declined', 'cloud_off', 'unauthenticated']);

/** C5 (spec 5e): a second cloud model reads the confirmed note; code compares the two readings (16.A3).
 *  A quota, signal or consent stop leaves it waiting. A broken answer twice is failed. */
export async function secondRead(router: Router, i: SecondInput): Promise<SecondReaderRec> {
  const note = i.f.noteText;
  const chunk = wholeChunk(note)[0];
  for (let attempt = 0; attempt < 2; attempt++) {
    try {
      const r = await router.run<{ lines: WireLine[] }>('c5_second', { prompt: readPrompt(i.garment, earlierText(i.earlier, note, EARLIER_CAP.whole, i.unit), note) }, i.consentGiven ? { consentGiven: true } : {});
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
      if (WAIT.has(kind)) return { ...i.f.secondReader, status: 'waiting' };
      // Spec 5c App Check refused: the saved reading stays waiting and the caller holds it until the next app start.
      if (kind === 'app_check') throw e;
      if (kind !== 'bad_output') return { status: 'failed', at: i.now, diffs: [] };
    }
  }
  return { status: 'failed', at: i.now, diffs: [] };
}
