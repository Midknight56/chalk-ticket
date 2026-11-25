// A waist (or another part with no side, spec 6k) drops the side word from the line; the tailor's own words go into the
// line's remark, so "both sides" is not lost on the ticket.
import { describe, expect, it } from 'vitest';
import { checkRead } from './check';

let n = 0;
const newId = () => String(++n).padStart(26, '0');

function read(note: string, part: string, op: string, garment = 'trousers') {
  const r = checkRead({
    answer: [{ part, op, side: 'none', amount: 2, unit: 'cm', basis: 'unstated', quote: note }],
    chunk: { text: note, start: 0 }, note, clauses: [{ id: 'c0', start: 0, end: note.length }],
    garment: garment as never, origin: 'device', newId,
  });
  expect(r.lines.length).toBe(1);
  return r.lines[0];
}

describe('the side words of a part with no side', () => {
  it('keeps both sides on a waist line', () => {
    const l = read('take in the waist both sides 2 cm', 'waist', 'take_in');
    expect(l.side).toBe('none');
    expect(l.remark).toBe('both sides');
  });
  it('keeps them as the tailor wrote them', () => {
    expect(read('Take in waist 2 cm, Left and Right', 'waist', 'take_in').remark).toBe('Left and Right');
  });
  it('adds no remark when the note names no side', () => {
    expect(read('take in the waist 2 cm', 'waist', 'take_in').remark).toBeUndefined();
  });
  it('adds no remark to a part that has a side', () => {
    const l = read('shorten left leg 2 cm', 'leg_hem', 'shorten');
    expect(l.side).toBe('left');
    expect(l.remark).toBeUndefined();
  });
});
