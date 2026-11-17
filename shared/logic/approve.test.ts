// Approval checks (spec 6f R13, R14) and the fork check (16.A9).
import { describe, expect, it } from 'vitest';
import { cutDigest, cutsNeeded, findForks, isStale } from './approve';
import { sha256Hex } from './digest';
import type { Line } from './types';

const line = (o: Partial<Line>): Line => ({
  id: 'l', part: 'leg_hem', op: 'shorten', side: 'both', unit: 'cm', basis: 'total', quote: '', quoteStart: -1,
  quoteEnd: -1, status: 'confirmed', origin: 'device', amount: 2, nm: 20000000, ...o,
});

describe('findForks', () => {
  it('one chain is not a fork', () => {
    const r = findForks([{ id: 'f1' }, { id: 'f2', basedOn: 'f1' }, { id: 'f3', basedOn: 'f2' }]);
    expect(r.forked).toBe(false);
    expect(r.heads).toEqual(['f3']);
  });
  it('two records on one parent are a fork, with each branch to the root', () => {
    const r = findForks([{ id: 'f1' }, { id: 'f2', basedOn: 'f1' }, { id: 'f3', basedOn: 'f1' }, { id: 'f4', basedOn: 'f3' }]);
    expect(r.forked).toBe(true);
    expect(r.heads.sort()).toEqual(['f2', 'f4']);
    expect(r.branches.f4).toEqual(['f4', 'f3', 'f1']);
    expect(r.base).toBe('f1');
  });
  it('two first records with no parent are a fork', () => {
    const r = findForks([{ id: 'a' }, { id: 'b' }]);
    expect(r.forked).toBe(true);
    expect(r.base).toBeNull();
  });
  it('"Use this one" closes the fork through mergedFrom', () => {
    const r = findForks([{ id: 'f1' }, { id: 'f2', basedOn: 'f1' }, { id: 'f3', basedOn: 'f1' }, { id: 'f5', basedOn: 'f2', mergedFrom: ['f3'] }]);
    expect(r.forked).toBe(false);
    expect(r.heads).toEqual(['f5']);
  });
  it('no records, no fork', () => { expect(findForks([]).forked).toBe(false); });
});

describe('R14 cut choices', () => {
  const hem = line({ id: 'h' });
  it('a shorten line with no choice needs one per side', () => {
    expect(cutsNeeded([hem], [])).toEqual(['leg_hem|left|LENGTH', 'leg_hem|right|LENGTH']);
  });
  it('a choice for the same instruction counts', () => {
    const choices = ['left', 'right'].map((s) => ({ key: `leg_hem|${s}|LENGTH`, choice: 'cut' as const, nm: 20000000, instructionDigest: cutDigest(`leg_hem|${s}|LENGTH`, 'shorten', 20000000) }));
    expect(cutsNeeded([hem], choices)).toEqual([]);
  });
  it('a choice made for another amount does not count', () => {
    const choices = [{ key: 'leg_hem|left|LENGTH', choice: 'cut' as const, nm: 10000000, instructionDigest: cutDigest('leg_hem|left|LENGTH', 'shorten', 10000000) }];
    expect(cutsNeeded([line({ side: 'left' })], choices)).toEqual(['leg_hem|left|LENGTH']);
  });
  it('lengthen and finished lines need no choice', () => {
    expect(cutsNeeded([line({ op: 'lengthen' }), line({ basis: 'finished', amount: 70, nm: 700000000 })], [])).toEqual([]);
  });
  it('the digest is SHA-256 of key|op|nm', () => {
    expect(cutDigest('leg_hem|left|LENGTH', 'shorten', 5)).toBe(sha256Hex('leg_hem|left|LENGTH|shorten|5'));
  });
});

describe('R13 stale', () => {
  it('a confirmed fitting after the approved one makes the ticket stale', () => {
    expect(isStale(1, [{ seq: 1, status: 'confirmed' }, { seq: 2, status: 'confirmed' }])).toBe(true);
  });
  it('a later draft does not', () => { expect(isStale(1, [{ seq: 1, status: 'confirmed' }, { seq: 2, status: 'draft' }])).toBe(false); });
  it('never approved is never stale', () => { expect(isStale(0, [{ seq: 1, status: 'confirmed' }])).toBe(false); });
});
