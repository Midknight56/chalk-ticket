// A pickup or phone request makes no line, but work that sits beside one stays. Two totals for one job leave the amount
// blank, but a count of something else after a comma does not.
import { describe, expect, it } from 'vitest';
import { checkRead } from './check';

let n = 0;
const newId = () => String(++n).padStart(26, '0');

function read(note: string, part: string, op: string, quote = note, garment = 'trousers') {
  return checkRead({
    answer: [{ part, op, side: 'none', unit: 'cm', basis: 'unstated', quote }],
    chunk: { text: note, start: 0 }, note, clauses: [{ id: 'c0', start: 0, end: note.length }],
    garment: garment as never, origin: 'device', newId,
  }).lines;
}

describe('a contact or pickup request', () => {
  it('makes no line when it names no work', () => {
    expect(read('Text [phone] when I can collect it', 'other', 'add')).toHaveLength(0);
  });
  it.each([
    ['Waist in 2 cm, collect Friday', 'waist', 'take_in'],
    ['Pick up the sleeves 2 cm', 'sleeve_hem', 'shorten'],
    ['Phone pocket inside, left', 'pocket', 'add'],
    ['Call it 2 cm shorter', 'leg_hem', 'shorten'],
  ])('keeps the work in "%s"', (note, part, op) => {
    expect(read(note, part, op)).toHaveLength(1);
  });
});

describe('two amounts side by side', () => {
  it.each([
    ['Let out the waist: 1.8 cm total / 4.2 cm total', 'Let out the waist: 1.8 cm total'],
    ['Let out waist 2 cm, 3 cm', 'Let out waist 2 cm'],
  ])('leaves the amount blank for "%s"', (note, quote) => {
    expect(read(note, 'waist', 'let_out', quote)[0].amount).toBeUndefined();
  });
  it.each([
    ['Let out waist 2 cm, 3 buttons loose', 'Let out waist 2 cm'],
    ['Let out waist 2 cm; 1 zip broken', 'Let out waist 2 cm'],
  ])('keeps the amount for "%s"', (note, quote) => {
    expect(read(note, 'waist', 'let_out', quote)[0].amount).toBe(2);
  });
});
