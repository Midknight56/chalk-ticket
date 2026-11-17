// One and many forms in the shared strings: {n|pin|pins} is "pin" when n is 1, else "pins".
import { describe, expect, it } from 'vitest';
import S from '../rules/strings.en.json';
import { fill } from './sentences';

const s = S as Record<string, string>;

describe('one and many forms', () => {
  it('s6.footer reads right for 0, 1 and 2', () => {
    expect(fill(s['s6.footer'], { lines: 0, pins: 0, dropped: 0 })).toBe('0 lines. 0 pins left. 0 dropped.');
    expect(fill(s['s6.footer'], { lines: 1, pins: 1, dropped: 1 })).toBe('1 line. 1 pin left. 1 dropped.');
    expect(fill(s['s6.footer'], { lines: 2, pins: 2, dropped: 2 })).toBe('2 lines. 2 pins left. 2 dropped.');
  });
  it('the other counts read right for 1 and 2', () => {
    const one: Record<string, string> = {
      's4.lineCount': '1 line', 's4.pinCount': '1 pin', 's6.signalLost': 'Signal lost. 1 sentence not read.',
      's15.backupSummary': '1 ticket, 1 newer on this device', 's17.size': 'Size: 1 byte.',
      's17.appText': 'Application text: 1 byte.', 's19.tickets': '1 ticket', 's21.movePreview': '1 ticket will move.',
    };
    for (const [k, want] of Object.entries(one)) expect(fill(s[k], { n: 1, newer: 1 })).toBe(want);
    expect(fill(s['s13.done'], { added: 1, dropped: 0 })).toBe('1 row added. 0 dropped.');
    expect(fill(s['s19.tickets'], { n: 2 })).toBe('2 tickets');
    expect(fill(s['s4.pinCount'], { n: 0 })).toBe('0 pins');
  });
  it('no string puts a number before a plural noun without the one form', () => {
    const bad = Object.entries(s).filter(([k, v]) => k !== '$comment' && /\{(\w+)\} (lines|pins|sentences|rows|tickets|bytes)\b/.test(v));
    expect(bad.map(([k]) => k)).toEqual([]);
  });
  it('a missing count leaves the form as it was', () => {
    expect(fill('{n} {n|pin|pins}', {})).toBe('{n} {n|pin|pins}');
  });
});
