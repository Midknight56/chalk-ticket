// R-40 (spec C 16.A17, and the S5 row "long unbroken token"): a word of 280+ characters with no spaces. The chunk loop
// always advances, keeps every character, never cuts inside a character (an emoji's two UTF-16 units stay together),
// and marks the pieces it had to cut for manual review.
import { describe, expect, it } from 'vitest';
import { normalizeNote, splitSentences, smallChunks } from './chunk';

const join = (note: string, spans: { start: number; end: number }[]) => spans.map((s) => note.slice(s.start, s.end)).join('');

describe('R-40 a 280+ character word with no spaces', () => {
  it('advances, keeps all text, and every piece is 280 or less', () => {
    const note = normalizeNote('a'.repeat(700));
    const s = splitSentences(note);
    expect(join(note, s)).toBe(note);
    expect(s.length).toBe(3);
    for (const p of s) expect(p.end - p.start).toBeLessThanOrEqual(280);
    expect(join(note, smallChunks(note))).toBe(note);
  });

  it('never cuts an emoji in half', () => {
    const note = normalizeNote('a'.repeat(279) + '\u{1F9F5}' + 'b'.repeat(300));
    for (const p of splitSentences(note)) {
      const first = note.charCodeAt(p.start), last = note.charCodeAt(p.end - 1);
      expect(first >= 0xdc00 && first <= 0xdfff, `piece starts inside a character at ${p.start}`).toBe(false);
      expect(last >= 0xd800 && last <= 0xdbff, `piece ends inside a character at ${p.end}`).toBe(false);
    }
    expect(join(note, splitSentences(note))).toBe(note);
  });

  it('marks the pieces cut with no comma or space for manual review; a normal cut is not marked', () => {
    const forced = splitSentences(normalizeNote('a'.repeat(600)));
    expect(forced.every((p) => p.manualReview === true)).toBe(true);
    const spaced = splitSentences(normalizeNote(Array.from({ length: 80 }, (_, i) => `w${i}`).join(' ')));
    expect(spaced.length).toBeGreaterThan(1);
    expect(spaced.some((p) => p.manualReview)).toBe(false);
  });
});
