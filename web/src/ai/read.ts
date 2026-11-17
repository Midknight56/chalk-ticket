// The model read (spec 6c, 16.A1, 16.A12). The device reads small parts; with no device model the cloud reads the
// whole note once. The model only proposes: shared code grounds every quote in the note and builds the lines.
import type { FeatureSpec, Router } from '@kit/index';
import { smallChunks, wholeChunk } from '@shared/logic/chunk';
import { checkRead, type Dropped, type WireLine } from '@shared/logic/check';
import type { Clause, Garment, Line } from '@shared/logic/types';
import readTxt from '@shared/prompts/read.txt?raw';
import type { FittingRec } from '../data/types';

export const FEATURES: FeatureSpec[] = [
  // C1: small parts, the device first.
  { id: 'c1_read', mode: 'PREFER_ON_DEVICE', modelListKey: 'model_read_cloud', output: 'json', schemaId: 'ai/read.wire.json' },
  // C4: the whole note, too large for the device, so the cloud only (16.A12).
  { id: 'c4_read_whole', mode: 'ONLY_IN_CLOUD', modelListKey: 'model_read_cloud', output: 'json', schemaId: 'ai/read-whole.wire.json' },
  // C5: the second reader, a different cloud model, same whole shape.
  { id: 'c5_second', mode: 'ONLY_IN_CLOUD', modelListKey: 'model_second_reader', output: 'json', schemaId: 'ai/read-whole.wire.json' },
];

export function readPrompt(garment: Garment | string, earlier: string[], text: string): string {
  const prior = earlier.length ? earlier.map((s) => `- ${s}`).join('\n') : '(none)';
  // Function replacers: a "$" typed in a note stays as typed.
  return readTxt.replace('{GARMENT}', () => String(garment)).replace('{EARLIER}', () => prior).replace('{TEXT}', () => text);
}

export interface ReadInput {
  note: string;
  clauses: Clause[];
  garment: Garment;
  earlier: string[];
  deviceReady: boolean;
  newId: () => string;
  onProgress?: (part: number, of: number) => void;
  signal?: AbortSignal;
  /** The person already said yes on the What goes up sheet (a queued read). */
  consentGiven?: boolean;
}
export interface ReadResult { lines: Line[]; dropped: Dropped[]; readBy: 'device' | 'cloud' | 'mixed'; models: string[] }

export async function readNote(router: Router, i: ReadInput): Promise<ReadResult> {
  const whole = !i.deviceReady;
  const chunks = whole ? wholeChunk(i.note) : smallChunks(i.note);
  const lines: Line[] = [];
  const dropped: Dropped[] = [];
  const sources = new Set<'device' | 'cloud'>();
  const models = new Set<string>();
  for (let n = 0; n < chunks.length; n++) {
    i.onProgress?.(n + 1, chunks.length);
    const chunk = chunks[n];
    const r = await router.run<{ lines: WireLine[] }>(whole ? 'c4_read_whole' : 'c1_read', { prompt: readPrompt(i.garment, i.earlier, chunk.text) }, {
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
  return { lines, dropped, readBy, models: [...models] };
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
