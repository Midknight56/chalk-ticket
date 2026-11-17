// T-03 (spec 6c) and 16.A1 steps 1 and 2. Fixture: shared/fixtures/chunk.json.
import { describe, expect, it } from 'vitest';
import fx from '../fixtures/chunk.json';
import { normalizeNote, splitSentences, splitClauses, smallChunks, wholeChunk } from './chunk';

describe('chunkNote', () => {
  for (const c of fx.cases) {
    it(c.name, () => {
      const note = normalizeNote(c.note);
      const sentences = splitSentences(note);
      expect(sentences.length).toBe(c.sentences);
      expect(smallChunks(note).length).toBe(c.smallChunks);
      if (c.clauses) expect(splitClauses(note).map((k) => note.slice(k.start, k.end))).toEqual(c.clauses);
      for (const s of sentences) expect(note.slice(s.start, s.end)).toBe(s.text);
    });
  }
  it('reads 12 chunks at a time', () => {
    const note = normalizeNote(Array.from({ length: 25 }, (_, i) => `word${i}`).join('\n'));
    const all = smallChunks(note);
    expect(all.slice(0, 12).length).toBe(12);
    expect(all.length - 12).toBe(1);
  });
  it('the whole shape is one chunk', () => {
    const note = normalizeNote('Waist 2 cm. Hem 1 cm.');
    expect(wholeChunk(note)).toEqual([{ text: note, start: 0, end: note.length }]);
    expect(wholeChunk('')).toEqual([]);
  });
  it('normalizes to NFC and LF', () => {
    expect(normalizeNote('Café\r\nx')).toBe('Café\nx');
  });
  it('a dot between digits never ends a sentence', () => {
    expect(splitSentences('Hem 1. 5 cm').length).toBe(1);
    expect(splitSentences('Hem 1.5 Cm').length).toBe(1);
  });
});
