// One tap on a pin answer: what each answer stores (spec 6f last column, 16.A2). Pure: the input is never changed.
// Answers that need a screen return `ui` and leave the fitting as it was.
import words from '../rules/words.json';
import { cutDigest, type CutChoice } from './approve';
import { keysOf, parseKey } from './state';
import type { Fitting, Line, Op, Scope } from './types';
import { hasWord, nmOf, parseAmountField, parseNumbers, unitAfter, type Unit } from './units';

export type UiStep = 'edit_line' | 'add_line' | 'edit_cloth' | 'approve' | 'new_fitting' | 'renumber';
export interface AnswerPin { rule: string; vars: Record<string, string>; lineId?: string; clauseId?: string }
export interface AnswerInput {
  fitting: Fitting;
  pin: AnswerPin;
  answer: string;
  clauses: { id: string; start: number; end: number }[];
  newId: () => string;
}
export interface AnswerResult {
  fitting: Fitting;
  ui: UiStep | null;
  clauseDecision?: { clauseId: string; decision: 'remark' };
}

const SCOPES: Record<string, Scope> = { total: 'total_reduction', each_seam: 'each_seam', each_side: 'each_side' };
const MEASURED = ['LENGTH', 'WIDTH', 'TAPER'];

function nmFor(l: Line, unit: Unit): number | undefined {
  const p = parseAmountField(l.inputText ?? (l.amount !== undefined ? String(l.amount) : ''));
  return p.ok ? nmOf(p.value, unit).nm : undefined;
}

function nthIndex(text: string, part: string, n: number): number {
  let at = text.indexOf(part);
  for (let i = 0; i < n && at >= 0; i++) at = text.indexOf(part, at + 1);
  return at;
}

export function applyAnswer(input: AnswerInput): AnswerResult {
  const { pin, answer } = input;
  const f: Fitting = {
    ...input.fitting, lines: input.fitting.lines.map((l) => ({ ...l })),
    remarks: [...input.fitting.remarks], removedKeys: [...input.fitting.removedKeys], asymOk: [...input.fitting.asymOk],
  };
  const same = (): AnswerResult => ({ fitting: input.fitting, ui: null });
  const screen = (ui: UiStep): AnswerResult => ({ fitting: input.fitting, ui });
  const done = (): AnswerResult => ({ fitting: f, ui: null });
  const line = f.lines.find((l) => l.id === pin.lineId);
  const need = (): Line => { if (!line) throw new Error(`${pin.rule} needs its line`); return line; };
  const edit = (patch: Partial<Line>) => { Object.assign(need(), patch, { status: 'edited' as const }); };
  const reject = (id: string | undefined) => { const l = f.lines.find((x) => x.id === id); if (l) l.status = 'rejected'; };
  const addKey = (k: string) => { if (!f.removedKeys.includes(k)) f.removedKeys.push(k); };
  const bad = () => new Error(`${pin.rule} has no answer "${answer}"`);
  const [head, arg] = answer.includes(':') ? [answer.slice(0, answer.indexOf(':')), answer.slice(answer.indexOf(':') + 1)] : [answer, ''];

  switch (pin.rule) {
    case 'R2': case 'R20':
      if (answer === 'type_amount') return screen('edit_line');
      if (answer === 'remove') { need().status = 'rejected'; return done(); }
      throw bad();
    case 'R3':
      if (answer === 'unit_cm' || answer === 'unit_in') {
        const unit = answer === 'unit_cm' ? 'cm' : 'in';
        edit({ unit, nm: nmFor(need(), unit) });
        return done();
      }
      throw bad();
    case 'R4':
      if (['side_left', 'side_right', 'side_both'].includes(answer)) { edit({ side: answer.slice(5) as Line['side'] }); return done(); }
      throw bad();
    case 'R5':
      if (answer === 'keep_unit') { need().unitConfirmed = true; return done(); }
      if (answer === 'swap_unit') {
        const unit = pin.vars.oldUnit as Unit;
        edit({ unit, nm: nmFor(need(), unit), unitConfirmed: true });
        return done();
      }
      if (answer === 'edit') return screen('edit_line');
      throw bad();
    case 'R6': {
      const c = input.clauses.find((k) => k.id === pin.clauseId);
      if (!c) throw new Error('R6 needs its clause');
      if (answer === 'add_line') return screen('add_line');
      if (answer === 'remark') {
        const text = f.noteText.slice(c.start, c.end).trim();
        if (!f.remarks.includes(text)) f.remarks.push(text);
        return { fitting: f, ui: null, clauseDecision: { clauseId: c.id, decision: 'remark' } };
      }
      throw bad();
    }
    case 'R7': case 'R8':
      if (answer === 'keep_a') { reject(need().id); return done(); }
      if (answer === 'keep_b') { need(); reject(pin.vars.other); return done(); }
      if (answer === 'edit' && pin.rule === 'R8') return screen('edit_line');
      throw bad();
    case 'R9':
      if (answer === 'basis_total' || answer === 'basis_additional') {
        need().basisResolved = answer === 'basis_total' ? 'total' : 'additional';
        return done();
      }
      throw bad();
    case 'R10':
      if (answer === 'asym_yes') { if (!f.asymOk.includes(pin.vars.digest)) f.asymOk.push(pin.vars.digest); return done(); }
      throw bad();
    case 'R11':
      if (answer === 'keep_range') { need().rangeConfirmed = true; return done(); }
      if (answer === 'make_cm') { edit({ unit: 'cm', nm: nmFor(need(), 'cm') }); return done(); }
      if (answer === 'edit') return screen('edit_line');
      throw bad();
    case 'R12':
      if (answer === 'edit') return screen('edit_line');
      if (answer === 'edit_cloth') return screen('edit_cloth');
      throw bad();
    case 'R13': if (answer === 'approve') return screen('approve'); throw bad();
    case 'R16':
      if (answer === 'fix_new_fitting') return screen('new_fitting');
      if (answer === 'keep_mine') return same();
      throw bad();
    case 'R17': if (answer === 'renumber') return screen('renumber'); throw bad();
    case 'R18':
      if (answer === 'part_ok') { need().partConfirmed = true; return done(); }
      if (answer === 'edit') return screen('edit_line');
      throw bad();
    case 'R19':
      if (head === 'target' && arg) {
        const l = need();
        l.cancelTargets = [...(l.cancelTargets ?? []).filter((k) => k !== arg), arg];
        addKey(arg);
        return done();
      }
      if (answer === 'none_of_these') { need().status = 'rejected'; return done(); }
      throw bad();
    case 'R21':
      if (head === 'op' && arg) { edit({ op: arg as Op, meaningConfirmed: true }); return done(); }
      if (answer === 'drop_planned') {
        const l = need();
        delete l.amount; delete l.nm; delete l.inputText;
        edit({ op: 'cancel', unit: 'none', meaningConfirmed: true });
        return done();
      }
      if (answer === 'edit') return screen('edit_line');
      throw bad();
    case 'R22': {
      if (answer === 'edit') return screen('edit_line');
      const n = head === 'num' ? parseNumbers(need().quote)[Number(arg)] : undefined;
      if (!n) throw bad();
      const unit = line!.unit !== 'none' ? line!.unit : unitAfter(line!.quote, n.end);
      const patch: Partial<Line> = { amount: n.value, inputText: n.text, valueConfirmed: true, unit };
      if (unit !== 'none') patch.nm = nmOf({ num: n.num, den: n.den }, unit).nm;
      edit(patch);
      return done();
    }
    case 'R23': {
      if (answer !== 'two_lines') throw bad();
      const l = need();
      const q = l.quote.toLowerCase();
      const nums = parseNumbers(l.quote);
      const at = (list: string[]) => Math.min(...list.map((w) => (hasWord(q, w) ? q.indexOf(w) : Infinity)));
      const made: Line[] = [];
      for (const side of ['left', 'right'] as const) {
        const from = at(words.sideWords[side]);
        const n = nums.find((x) => x.start > from) ?? nums.filter((x) => x.start < from).pop();
        if (!n) continue;
        const unit = l.unit !== 'none' ? l.unit : unitAfter(l.quote, n.end);
        const nl: Line = { ...l, id: input.newId(), side, amount: n.value, inputText: n.text, unit, status: 'edited' };
        if (unit !== 'none') nl.nm = nmOf({ num: n.num, den: n.den }, unit).nm; else delete nl.nm;
        made.push(nl);
      }
      l.status = 'rejected';
      f.lines.splice(f.lines.indexOf(l) + 1, 0, ...made);
      return done();
    }
    case 'R24': {
      const i = head === 'place' ? Number(arg) : NaN;
      const l = need();
      const start = Number.isInteger(i) ? nthIndex(f.noteText, l.quote, i) : -1;
      if (start < 0) throw bad();
      l.quoteStart = start; l.quoteEnd = start + l.quote.length;
      l.sourceClauseIds = input.clauses.filter((k) => k.start < l.quoteEnd && start < k.end).map((k) => k.id);
      return done();
    }
    case 'R25': {
      if (answer !== 'use_finished' && answer !== 'use_change') throw bad();
      const places = keysOf(need()).map((k) => parseKey(k)).map((k) => `${k.part}|${k.side}`);
      const drop = (k: string) => (answer === 'use_finished' ? MEASURED.includes(parseKey(k).tail) : parseKey(k).tail === 'finished');
      for (const p of places) {
        for (const tail of answer === 'use_finished' ? MEASURED : ['finished']) {
          if (answer === 'use_finished' && tail !== 'LENGTH' && !f.lines.some((x) => x.status !== 'rejected' && keysOf(x).includes(`${p}|${tail}`))) continue;
          addKey(`${p}|${tail}`);
        }
      }
      for (const x of f.lines) {
        if (x.status === 'rejected') continue;
        if (keysOf(x).some((k) => places.includes(`${parseKey(k).part}|${parseKey(k).side}`) && drop(k))) x.status = 'rejected';
      }
      return done();
    }
    case 'R26': if (answer === 'edit') return screen('edit_line'); throw bad();
    case 'R27':
      if (head === 'extent') {
        if (arg === 'other') return screen('edit_line');
        if (arg === 'whole' || arg === 'knee') { edit({ extent: arg }); return done(); }
      }
      if (head === 'scope' && SCOPES[arg]) { edit({ measurementScope: SCOPES[arg] }); return done(); }
      throw bad();
    case 'R28':
      if (answer === 'ok') { need().allowanceNoticeOk = true; return done(); }
      if (answer === 'add_cloth') return screen('edit_cloth');
      throw bad();
    default:
      throw bad();
  }
}

/** R14: "Cut" or "Turn up, keep cloth" for one key, tied to the exact instruction. */
export function chooseCut(choices: CutChoice[], key: string, op: string, nm: number, choice: 'cut' | 'turn_up'): CutChoice[] {
  return [...choices.filter((c) => c.key !== key), { key, choice, nm, instructionDigest: cutDigest(key, op, nm) }];
}
