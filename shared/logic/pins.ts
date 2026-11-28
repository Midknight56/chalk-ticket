// The pins (spec 6f, 16.A1b, 16.A2) and clause coverage (16.A1 step 10). Code decides; the tailor answers.
import limits from '../rules/limits.json';
import ops from '../rules/ops.json';
import parts from '../rules/parts.json';
import garments from '../rules/garments.json';
import pinsTable from '../rules/pins.json';
import words from '../rules/words.json';
import { sha256Hex } from './digest';
import { normQuote, quotePlaces } from './check';
import {
  applyFitting, effectiveBasis, entriesAfter, familyOf, isMeasured, keysOf, parseKey, sidedOf, signOf,
  type Entry, type StateIssue,
} from './state';
import type { Allowance, ClauseReview, Family, Fitting, Garment, Line, Op } from './types';
import { amountText, hasWord, nmOf, parseAmountField, parseNumbers, showNm, type Unit } from './units';
import { whereOf } from './sentences';

export type Rule = 'R2' | 'R3' | 'R4' | 'R5' | 'R6' | 'R7' | 'R8' | 'R9' | 'R10' | 'R11' | 'R12' | 'R16' | 'R18' | 'R19'
  | 'R20' | 'R21' | 'R22' | 'R23' | 'R24' | 'R25' | 'R26' | 'R27' | 'R28';
export interface Pin { rule: Rule; colour: 'red' | 'blue' | 'box'; vars: Record<string, string>; answers: string[]; lineId?: string; clauseId?: string }
export interface PinInput {
  fitting: Fitting;
  earlier: Fitting[];
  clauses: (Pick<ClauseReview, 'id' | 'start' | 'end'> & { decision?: ClauseReview['decision'] })[];
  ticket: { garment: Garment; allowances: Allowance[] };
  shopUnit: Unit;
  secondReader?: { status: string; kept?: boolean; diffs: { id: string; text: string; kept: boolean }[] };
}
export interface PinResult {
  lines: Record<string, Pin[]>;
  clauses: Record<string, Pin>;
  fitting: Pin[];
  red: number;
  canConfirm: boolean;
}

type OpRow = { shown: string; family: Family; needsAmount: boolean; words: string[] };
const OPS = ops.ops as Record<string, OpRow>;
const GROUND_EXEMPT = (ops as { groundExempt?: string[] }).groundExempt ?? ['other'];
/** Shorthand (ti, lo) names the op but never grounds it: the tailor confirms (16.A1 step 9, decision D4). */
const SHORTHAND = (ops as { shorthandWords?: string[] }).shorthandWords ?? [];
const PINS = pinsTable.pins as Record<string, { colour: Pin['colour'] | 'band'; answers: string[] }>;
const ORDER = pinsTable.order as Rule[];
const GARMENT_PARTS = (garments.garments as Record<string, { parts: string[] }>);
const PART_SHOWN = parts.parts as Record<string, { shown: string }>;
const R11 = limits.r11Nm as Record<string, number>;

export const asymDigest = (part: string, family: string, left: number, right: number) =>
  sha256Hex(`${part}|${family}|${left}|${right}`);

const cap = (s: string) => s.charAt(0).toUpperCase() + s.slice(1);
const live = (l: Line) => l.status !== 'rejected';

function pin(rule: Rule, vars: Record<string, string> = {}, answers?: string[]): Pin {
  const colour = PINS[rule]?.colour ?? 'red';
  return { rule, colour: colour === 'band' ? 'red' : colour, vars, answers: answers ?? PINS[rule]?.answers ?? [] };
}

function unitOf(l: Line): Unit | null { return l.unit === 'cm' || l.unit === 'in' ? l.unit : null; }

function allowanceNm(t: PinInput['ticket'], part: string, side: string): number | null {
  const a = t.allowances.find((x) => x.part === part && (x.side === side || x.side === 'none'));
  if (!a) return null;
  const p = parseAmountField(String(a.amount));
  return p.ok ? nmOf(p.value, a.unit).nm : null;
}

export function pinsFor(input: PinInput): PinResult {
  const { fitting, ticket, shopUnit } = input;
  const note = fitting.noteText;
  const before = entriesAfter(input.earlier.filter((f) => f.id !== fitting.id), { shopUnit });
  const after = new Map<string, Entry>(before);
  const issues: StateIssue[] = [];
  applyFitting(after, fitting, shopUnit, issues, live);
  const lines = fitting.lines.filter(live);
  const out: Record<string, Pin[]> = {};
  const add = (l: Line, p: Pin) => { (out[l.id] ??= []).push({ ...p, lineId: l.id }); };

  const clauseText = (l: Line) => {
    const ids = l.sourceClauseIds ?? [];
    const ks = input.clauses.filter((c) => ids.includes(c.id));
    return ks.length ? ks.map((c) => note.slice(c.start, c.end)).join(' ') : l.quote;
  };

  lines.forEach((l, idx) => {
    const fam = familyOf(l.op);
    const basis = effectiveBasis(l);
    const keys = keysOf(l);
    const unit = unitOf(l);
    const ctext = clauseText(l).toLowerCase();
    const quoteNums = parseNumbers(l.quote);
    const distinct = new Set(quoteNums.map((n) => n.value));
    const twoAmounts = distinct.size >= 2 || quoteNums.some((n) => n.ambiguous);
    const where = whereOf(l.part, l.side);

    // R21: negation or range in the clause, or no word of the op in it (16.A1 steps 8 and 9).
    if (l.origin !== 'manual' && !l.meaningConfirmed) {
      const negation = l.op !== 'cancel' && (negatedFor(l, ctext)
        || parseNumbers(ctext).some((n) => n.ambiguous && /\d\s*([-–—]|to|or)\s*\d/i.test(ctext)));
      const grounded = GROUND_EXEMPT.includes(l.op) || basis === 'same_as_before'
        || (OPS[l.op]?.words ?? []).some((w) => !SHORTHAND.includes(w) && hasWord(ctext, w));
      if (negation || !grounded) {
        const family = Object.entries(OPS).filter(([, o]) => o.family === fam && fam !== 'NONE').map(([k]) => `op:${k}`);
        add(l, pin('R21', {}, [...family, ...(negation ? ['drop_planned'] : []), 'edit']));
      }
    }
    // R23 before R22: left and right with two amounts asks for two lines, which also settles the amount.
    const lr = words.sideWords.left.some((w) => hasWord(l.quote.toLowerCase(), w)) && words.sideWords.right.some((w) => hasWord(l.quote.toLowerCase(), w));
    const r23 = l.origin !== 'manual' && lr && distinct.size >= 2;
    const r22 = !r23 && l.origin !== 'manual' && twoAmounts && l.amount === undefined && basis !== 'same_as_before';
    if (r22) {
      add(l, pin('R22', {}, [...quoteNums.map((_, i) => `num:${i}`), 'edit']));
    }
    if (r23) add(l, pin('R23', {}, ['two_lines']));
    if (l.origin !== 'manual' && l.quoteStart >= 0 && input.clauses.length && !(l.sourceClauseIds ?? []).length) {
      const seen = new Set<string>();
      const choices: Record<string, string> = {};
      quotePlaces(note, l.quote).forEach(({ start, end, text }, index) => {
        const label = input.clauses.filter((c) => c.start < end && start < c.end)
          .map((c) => note.slice(c.start, c.end)).join(' ').trim() || text;
        const words = normQuote(label);
        if (seen.has(words)) return;
        seen.add(words);
        choices[`place:${index}`] = label;
      });
      const answers = Object.keys(choices);
      if (answers.length > 1) add(l, pin('R24', choices, answers));
    }
    const needs = OPS[l.op]?.needsAmount ?? false;
    if (needs && l.amount === undefined && basis !== 'same_as_before' && l.op !== 'cancel' && !r22 && !r23) add(l, pin('R2'));
    if (l.amount !== undefined && l.unit === 'none') add(l, pin('R3', { amount: String(l.inputText ?? l.amount) }));
    if (sidedOf(l.part) === 'must' && l.side === 'none') add(l, pin('R4'));
    // R5: a unit change on a key held before.
    if (unit && l.nm !== undefined && !l.unitConfirmed) {
      const old = keys.map((k) => before.get(k)).find((e) => e && e.inputUnit !== 'none' && e.inputUnit !== unit && e.signedNm !== undefined);
      if (old) {
        const oldUnit = old.inputUnit as Unit;
        const oldText = showNm(Math.abs(old.signedNm!), oldUnit).text;
        const amountTxt = l.inputText ?? showNm(l.nm, unit).text;
        const vars: Record<string, string> = { old: oldText, oldUnit, amount: amountTxt, unit, converted: showNm(l.nm, oldUnit).text };
        if (oldText === amountTxt) vars.same = '1';
        add(l, pin('R5', vars));
      }
    }
    // R7 and R8: against an earlier line of this fitting.
    if (isMeasured(fam) && basis === 'total' && l.nm !== undefined) {
      for (const o of lines.slice(0, idx)) {
        if (effectiveBasis(o) !== 'total' || o.nm === undefined || !isMeasured(familyOf(o.op))) continue;
        const shared = keysOf(o).some((k) => keys.includes(k));
        if (!shared) continue;
        if (o.op === l.op && o.nm !== l.nm) {
          add(l, pin('R7', { where, a: amountText(o.nm, unitOf(o) ?? shopUnit), b: amountText(l.nm, unit ?? shopUnit), other: o.id }));
          break;
        }
        if (familyOf(o.op) === fam && signOf(o.op) !== signOf(l.op)) {
          add(l, pin('R8', { where, opA: OPS[o.op].shown, opB: OPS[l.op].shown.toLowerCase(), other: o.id }));
          break;
        }
      }
    }
    // R9: unstated on a key held before.
    if (isMeasured(fam) && l.basis === 'unstated' && !l.basisResolved && l.nm !== undefined && unit) {
      const old = keys.map((k) => before.get(k)).find((e) => e && e.signedNm !== undefined);
      if (old) {
        const sum = Math.abs(old.signedNm! + signOf(l.op) * l.nm);
        add(l, pin('R9', {
          Where: cap(where), old: amountText(Math.abs(old.signedNm!), old.inputUnit === 'none' ? unit : old.inputUnit as Unit),
          amount: l.inputText ?? showNm(l.nm, unit).text, unit, sum: amountText(sum, unit),
        }));
      }
    }
    // R11: over the limit for the op (changes only).
    if (basis !== 'finished' && l.nm !== undefined && unit && R11[l.op] !== undefined && l.nm > R11[l.op] && !l.rangeConfirmed) {
      const other: Unit = unit === 'in' ? 'cm' : 'in';
      const asCm = unit === 'in' && l.amount !== undefined ? Math.round(l.amount * 10_000_000) : Infinity;
      const answers = ['keep_range', ...(asCm <= R11[l.op] ? ['make_cm'] : []), 'edit'];
      add(l, pin('R11', { amount: l.inputText ?? String(l.amount), unit, converted: amountText(l.nm, other), op: OPS[l.op].shown.toLowerCase() }, answers));
    }
    // R12 and R28: cloth allowance for let out and lengthen.
    if (l.op === 'let_out' || l.op === 'lengthen') {
      let anyAllowance = false;
      for (const k of keys) {
        const { part, side } = parseKey(k);
        const alw = allowanceNm(ticket, part, side);
        if (alw === null) continue;
        anyAllowance = true;
        const e = after.get(k);
        if (e && e.signedNm !== undefined && e.signedNm > alw) {
          add(l, pin('R12', { Op: OPS[l.op].shown, amount: amountText(e.signedNm, e.inputUnit === 'none' ? shopUnit : e.inputUnit as Unit), allowance: amountText(alw, shopUnit) }));
          break;
        }
      }
      if (!anyAllowance && !l.allowanceNoticeOk) add(l, pin('R28'));
    }
    // R19: a cancel needs its target.
    if (l.op === 'cancel' && !(l.cancelTargets ?? []).length) {
      const targets = [...before.keys()].filter((k) => parseKey(k).part === l.part).map((k) => `target:${k}`);
      add(l, pin('R19', {}, [...targets, 'none_of_these']));
    }
    // R20: as before with nothing planned.
    if (basis === 'same_as_before' && l.op !== 'cancel' && keys.some((k) => !before.has(k))) add(l, pin('R20', { where }));
    // R25: a finished key and a change key at one place.
    for (const k of keys) {
      const { part, side } = parseKey(k);
      const fin = after.get(`${part}|${side}|finished`);
      const chg = ['LENGTH', 'WIDTH', 'TAPER'].map((f) => after.get(`${part}|${side}|${f}`)).find(Boolean);
      if (fin && chg) {
        add(l, pin('R25', { finished: amountText(fin.signedNm!, fin.inputUnit as Unit), change: amountText(Math.abs(chg.signedNm!), chg.inputUnit as Unit) }, ['use_finished', 'use_change']));
        break;
      }
    }
    // R26: over 500 in in all.
    if (issues.some((i) => keys.includes(i.key))) add(l, pin('R26', { Where: cap(where) }));
    // R27: taper needs extent and scope.
    if (l.op === 'taper' && (!l.extent || !l.measurementScope)) {
      add(l, pin('R27', {}, ['extent:whole', 'extent:knee', 'extent:other', 'scope:total', 'scope:each_seam', 'scope:each_side']));
    }
    // R18: the part is not on this garment.
    if (ticket.garment !== 'other' && !l.partConfirmed && !GARMENT_PARTS[ticket.garment].parts.includes(l.part)) {
      add(l, pin('R18', { Garment: cap((garments.garments as Record<string, { plural: string }>)[ticket.garment].plural), part: PART_SHOWN[l.part].shown }));
    }
  });

  // R10: left and right differ after this fitting (per part, family and exact pair).
  for (const fam of ['LENGTH', 'WIDTH', 'TAPER']) {
    const partsSeen = new Set([...after.values()].filter((e) => e.family === fam && e.kind === 'change').map((e) => e.part));
    for (const part of partsSeen) {
      const le = after.get(`${part}|left|${fam}`), ri = after.get(`${part}|right|${fam}`);
      if (!le || !ri || le.signedNm === ri.signedNm) continue;
      const d = asymDigest(part, fam, le.signedNm!, ri.signedNm!);
      // A Yes to this exact pair, in this fitting or an earlier one, holds: the digest has both values (g02).
      if (fitting.asymOk.includes(d) || input.earlier.some((e) => e.asymOk.includes(d))) continue;
      const u = (e: Entry) => (e.inputUnit === 'none' ? shopUnit : e.inputUnit as Unit);
      const vars = { a: amountText(Math.abs(le.signedNm!), u(le)), b: amountText(Math.abs(ri.signedNm!), u(ri)), digest: d };
      for (const l of lines) if (keysOf(l).some((k) => k === le.key || k === ri.key)) add(l, pin('R10', vars));
    }
  }

  // Order each line's pins by precedence.
  for (const id of Object.keys(out)) out[id].sort((a, b) => ORDER.indexOf(a.rule) - ORDER.indexOf(b.rule));
  for (const l of lines) out[l.id] ??= [];

  // R6: clause coverage (16.A1 step 10).
  const clauses: Record<string, Pin> = {};
  for (const c of input.clauses) {
    if (c.decision === 'remark') continue;
    const inside = lines.filter((l) => l.quoteStart >= 0 && l.quoteStart < c.end && c.start < l.quoteEnd);
    let covered = inside.length > 0;
    if (covered) {
      for (const n of parseNumbers(note.slice(c.start, c.end))) {
        const at = c.start + n.start;
        const used = inside.some((l) => at >= l.quoteStart && at < l.quoteEnd
          && (l.amount === n.value || (l.amount === undefined && (out[l.id] ?? []).some((p) => p.rule === 'R22' || p.rule === 'R23'))));
        if (!used) { covered = false; break; }
      }
    }
    if (!covered) clauses[c.id] = { ...pin('R6'), clauseId: c.id };
  }

  const fittingPins: Pin[] = [];
  const sr = input.secondReader;
  if (sr && sr.status === 'differs' && !sr.kept) {
    for (const d of sr.diffs.filter((x) => !x.kept)) fittingPins.push(pin('R16', { diff: d.text, diffId: d.id }));
  }
  const red = Object.values(out).flat().filter((p) => p.colour === 'red').length + Object.keys(clauses).length;
  return { lines: out, clauses, fitting: fittingPins, red, canConfirm: red === 0 };
}

/** Decision D10: a negation word counts for a line when it is in the line's quote, or in a piece of the clause (cut at a
 *  comma, a semicolon, "and", "but") that names the line's part or names no part at all. "keep buttons" names the
 *  buttons, so it does not stop "sleeves up 1.5". */
export function negatedFor(l: Pick<Line, 'quote' | 'part'>, clauseLower: string): boolean {
  const neg = (t: string) => words.negationWords.some((w) => hasWord(t, w));
  if (neg(l.quote.toLowerCase())) return true;
  const partWords = (parts.parts as Record<string, { words: string[] }>);
  const mine = partWords[l.part]?.words ?? [];
  for (const piece of clauseLower.split(/\s*(?:[,;]|\band\b|\bbut\b)\s*/)) {
    if (!neg(piece)) continue;
    const named = Object.values(partWords).some((p) => p.words.some((w) => hasWord(piece, w)));
    if (!named || mine.some((w) => hasWord(piece, w))) return true;
  }
  return false;
}

/** The ops of one family, for the S7 picker and R21 chips. */
export function opsOfFamily(op: Op): Op[] {
  const fam = familyOf(op);
  return Object.entries(OPS).filter(([, o]) => o.family === fam).map(([k]) => k as Op);
}
