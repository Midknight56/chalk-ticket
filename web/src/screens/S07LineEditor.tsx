// S7. Line editor: add or change one line by hand. Complete without any model.
import { useState } from 'preact/hooks';
import pins from '@shared/rules/pins.json';
import { useApp } from '../app/app';
import { t } from '../strings';
import { Select, Sheet } from '../ui/parts';
import { nmOf, parseAmountField, showNm } from '@shared/logic/units';
import garments from '@shared/rules/garments.json';
import parts from '@shared/rules/parts.json';
import ops from '@shared/rules/ops.json';
import type { ClauseRec, FittingRec, Ticket } from '../data/types';
import type { Line } from '@shared/logic/types';

const G = garments.garments as Record<string, { parts: string[] }>;
const PART = parts.parts as Record<string, { shown: string; sided: 'never' | 'must' | 'may' }>;
const OPS = ops.ops as Record<string, { shown: string }>;

export interface EditorOpen { line?: Line; clause?: ClauseRec; cloth?: boolean }

export function LineEditor({ tk, f, open, onClose, onSave }: { tk: Ticket; f: FittingRec; open: EditorOpen; onClose: () => void; onSave: (f: FittingRec) => Promise<void> }) {
  const a = useApp();
  const shopUnit = a.repo.shop()!.unit;
  const l = open.line;
  const [part, setPart] = useState<string>(l?.part ?? '');
  const [op, setOp] = useState<string>(l?.op ?? '');
  const [side, setSide] = useState<Line['side'] | ''>(l?.side ?? '');
  const [amount, setAmount] = useState(l?.inputText ?? (l?.amount !== undefined ? String(l.amount) : ''));
  const [unit, setUnit] = useState<'cm' | 'in' | ''>(l && l.unit !== 'none' ? l.unit : '');
  const [basis, setBasis] = useState<Line['basis']>(l?.basis ?? 'unstated');
  const [remark, setRemark] = useState(l?.remark ?? '');
  // 16.A2 Taper: "Taper from" (whole part, from knee, or other text) and "Measured as".
  const [extent, setExtent] = useState<string>(l?.extent ?? '');
  const [extentOther, setExtentOther] = useState(!!l?.extent && l.extent !== 'whole' && l.extent !== 'knee');
  const [scope, setScope] = useState<Line['measurementScope'] | ''>(l?.measurementScope ?? '');
  const old = tk.allowances.find((x) => x.part === (l?.part ?? part));
  const [cloth, setCloth] = useState(old ? String(old.amount) : '');
  const [clothUnit, setClothUnit] = useState<'cm' | 'in'>(old?.unit ?? shopUnit);
  const [errs, setErrs] = useState<Record<string, string>>({});
  // Spec amounts: a value that is not a whole number of nm shows its rounded value and needs "Use this value".
  // The tap is kept for this exact amount and unit; a model line that was not confirmed starts without it.
  const [ackFor, setAckFor] = useState(l && l.valueConfirmed !== false && l.unit !== 'none' ? `${l.inputText ?? l.amount}|${l.unit}` : '');
  const typed = amount.trim() ? parseAmountField(amount) : null;
  const conv = typed && typed.ok && unit ? nmOf(typed.value, unit) : null;
  const rounded = conv && !conv.exact ? conv.nm : undefined;
  const acked = rounded === undefined || ackFor === `${amount.trim()}|${unit}`;

  const list = [...new Set([...(G[tk.garment]?.parts ?? Object.keys(PART)), 'other'])];
  const sided = part ? PART[part]?.sided : 'may';
  const quote = l?.quote ?? (open.clause ? f.noteText.slice(open.clause.start, open.clause.end) : '');
  const showCloth = op === 'let_out' || op === 'lengthen' || open.cloth;
  const units: ('cm' | 'in')[] = shopUnit === 'cm' ? ['cm', 'in'] : ['in', 'cm'];

  async function save(addToNote = false) {
    const e: Record<string, string> = {};
    if (!part) e.part = t('s7.part');
    if (!op) e.op = t('s7.do');
    if (sided !== 'never' && part && !side) e.side = t('s7.err.side');
    let ok = false;
    if (!amount.trim()) { if (op && OPS[op] && (ops.ops as Record<string, { needsAmount?: boolean }>)[op].needsAmount !== false) e.amount = t('s7.err.amount'); }
    else { const r = parseAmountField(amount); if (!r.ok) e.amount = t('s7.err.number'); else ok = true; }
    if (ok && !unit) e.unit = t('s7.err.unit');
    setErrs(e);
    if (Object.keys(e).length || !acked) return;
    const parsed = ok ? parseAmountField(amount) : null;
    const value = parsed && parsed.ok ? parsed.value.num / parsed.value.den : undefined;
    let next = a.work.putLine(f, {
      ...(l ? { id: l.id } : {}), part: part as Line['part'], op: op as Line['op'], side: (sided === 'never' ? 'none' : side || 'none') as Line['side'],
      ...(value !== undefined ? { amount: value, amountText: amount.trim() } : {}), unit: unit || 'none', basis, ...(remark.trim() ? { remark: remark.trim() } : {}),
      ...(open.clause && !l ? { quoteStart: open.clause.start, quoteEnd: open.clause.end } : {}),
      ...(op === 'taper' && extent.trim() ? { extent: extent.trim() } : {}), ...(op === 'taper' && scope ? { measurementScope: scope } : {}),
    });
    if (showCloth && cloth.trim()) {
      const c = parseAmountField(cloth);
      if (c.ok) await a.work.setAllowance(tk, { part: part as Line['part'], side: side === 'left' || side === 'right' ? side : 'none', amount: c.value.num / c.value.den, unit: clothUnit });
    }
    if (addToNote) {
      const lineId = l?.id ?? next.lines.find((x) => !f.lines.some((y) => y.id === x.id))?.id;
      if (lineId) next = a.work.addToNote(next, lineId);
    }
    await onSave(next);
  }

  return (
    <Sheet title={t('s7.title')} onClose={onClose}>
      {quote && <div class="stack tight"><span class="help">{t('s7.quote')}</span><p class="note">“{quote}”</p></div>}
      <label class="field">{t('s7.part')}
        <Select aria-label={t('s7.part')} value={part} onChange={(e) => setPart((e.target as HTMLSelectElement).value)}>
          <option value="" disabled>{t('s7.part')}</option>
          {list.map((p) => <option key={p} value={p}>{PART[p]?.shown ?? p}</option>)}
        </Select>
        {errs.part && <span class="err">{errs.part}</span>}
      </label>
      <label class="field">{t('s7.do')}
        <Select aria-label={t('s7.do')} value={op} onChange={(e) => setOp((e.target as HTMLSelectElement).value)}>
          <option value="" disabled>{t('s7.do')}</option>
          {Object.keys(OPS).filter((o) => o !== 'cancel').map((o) => <option key={o} value={o}>{OPS[o].shown}</option>)}
        </Select>
        {errs.op && <span class="err">{errs.op}</span>}
      </label>
      {sided !== 'never' && (
        <fieldset class="stack snug bare">
          <legend class="legend">{t('s7.side')}</legend>
          <div class="chips">{(['left', 'right', 'both', 'none'] as const).map((s) => (
            <button key={s} type="button" class="chip" aria-pressed={side === s} onClick={() => setSide(s)}>{t(`side.${s}`)}</button>
          ))}</div>
          {errs.side && <span class="err">{errs.side}</span>}
        </fieldset>
      )}
      <label class="field">{t('s7.amount')}
        <input aria-label={t('s7.amount')} inputMode="decimal" value={amount} onInput={(e) => setAmount((e.target as HTMLInputElement).value)} />
        {errs.amount && <span class="err">{errs.amount}</span>}
      </label>
      <fieldset class="stack snug bare">
        <legend class="legend">{t('s7.unit')}</legend>
        <div class="chips">{units.map((u) => <button key={u} type="button" class="chip" aria-pressed={unit === u} onClick={() => setUnit(u)}>{u}</button>)}</div>
        {errs.unit && <span class="err">{errs.unit}</span>}
      </fieldset>
      {rounded !== undefined && unit && (
        <div class="notice row" role="status" data-testid="rounded">
          <span>{t('sentence.about')}{showNm(rounded, unit).text} {unit}</span>
          <button type="button" class="chip" aria-pressed={acked} onClick={() => setAckFor(`${amount.trim()}|${unit}`)}>{t('s7.useValue')}</button>
        </div>
      )}
      {op === 'taper' && (
        <>
          <fieldset class="stack snug bare" aria-label={t('s7.extent')}>
            <legend class="legend">{t('s7.extent')}</legend>
            <div class="chips">
              {(['whole', 'knee'] as const).map((x) => (
                <button key={x} type="button" class="chip" aria-pressed={!extentOther && extent === x} onClick={() => { setExtentOther(false); setExtent(x); }}>{t(`extent.${x}`)}</button>
              ))}
              <button type="button" class="chip" aria-pressed={extentOther} onClick={() => { setExtentOther(true); if (extent === 'whole' || extent === 'knee') setExtent(''); }}>{t('extent.other')}</button>
            </div>
            {extentOther && <input class="input" aria-label={t('s7.extent')} maxLength={120} value={extent} onInput={(e) => setExtent((e.target as HTMLInputElement).value)} />}
          </fieldset>
          <fieldset class="stack snug bare" aria-label={t('s7.scope')}>
            <legend class="legend">{t('s7.scope')}</legend>
            <div class="chips">{(['total_reduction', 'each_seam', 'each_side'] as const).map((x) => (
              <button key={x} type="button" class="chip" aria-pressed={scope === x} onClick={() => setScope(x)}>{(pins.scopeWords as Record<string, string>)[x]}</button>
            ))}</div>
          </fieldset>
        </>
      )}
      <label class="field">{t('s7.basis')}
        <Select aria-label={t('s7.basis')} value={basis} onChange={(e) => setBasis((e.target as HTMLSelectElement).value as Line['basis'])}>
          <option value="unstated">{t('s7.basis.total')}</option>
          <option value="additional">{t('s7.basis.additional')}</option>
          <option value="finished">{t('s7.basis.finished')}</option>
          <option value="same_as_before">{t('s7.basis.same_as_before')}</option>
        </Select>
      </label>
      {showCloth && (
        <div class="stack snug">
          <label class="field">{t('s7.cloth')}<input inputMode="decimal" value={cloth} onInput={(e) => setCloth((e.target as HTMLInputElement).value)} /></label>
          <div class="chips">{units.map((u) => <button key={u} type="button" class="chip" aria-pressed={clothUnit === u} onClick={() => setClothUnit(u)}>{u}</button>)}</div>
        </div>
      )}
      <label class="field">{t('s7.remark')}<input value={remark} maxLength={120} onInput={(e) => setRemark((e.target as HTMLInputElement).value)} /></label>
      <div class="row end">
        <button type="button" class="btn" onClick={onClose}>{t('common.cancel')}</button>
        {/* 16.A15 S7: a line with no note source can put its instruction in the note, linked. */}
        {!quote && <button type="button" class="btn" disabled={!acked} onClick={() => void save(true)}>{t('s7.addToNote')}</button>}
        <button type="button" class="btn main" disabled={!acked} onClick={() => void save()}>{t('common.save')}</button>
      </div>
    </Sheet>
  );
}
