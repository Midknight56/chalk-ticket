// S6. Review lines: each line beside the tailor's own words; every pin answered; then Confirm lines.
// S7, the line editor, opens as a sheet from here.
import { useEffect, useRef, useState } from 'preact/hooks';
import { useApp } from '../app/app';
import { ReadModelNotice } from './S00ModelGate';
import { t } from '../strings';
import limits from '@shared/rules/limits.json';
import { Empty, PinIcon, Sheet, SourceChip, TopBar } from '../ui/parts';
import { pinText, answerLabel } from '../ui/pinText';
import { LineEditor, type EditorOpen } from './S07LineEditor';
import { applyAnswer } from '@shared/logic/answer';
import { needsManualReview } from '@shared/logic/chunk';
import { amountText } from '@shared/logic/units';
import { newId } from '@kit/index';
import type { Pin } from '@shared/logic/pins';
import type { Line } from '@shared/logic/types';
import type { FittingRec } from '../data/types';
import { Icon } from '../ui/Icon';
import { lineName } from '../ui/lineName';


function Note({ f, boxed, flash }: { f: FittingRec; boxed: Set<string>; flash: [number, number] | null }) {
  const text = f.noteText;
  const marks: string[] = Array.from({ length: text.length }, () => '');
  for (const l of f.lines) if (l.status !== 'rejected' && l.quoteStart >= 0) for (let i = l.quoteStart; i < l.quoteEnd && i < text.length; i++) marks[i] = 'q';
  for (const c of f.review.clauses) if (boxed.has(c.id)) for (let i = c.start; i < c.end; i++) marks[i] = `${marks[i]} box`.trim();
  if (flash) for (let i = flash[0]; i < flash[1]; i++) marks[i] = `${marks[i]} flash`.trim();
  const out: preact.JSX.Element[] = [];
  let i = 0;
  while (i < text.length) {
    let j = i;
    while (j < text.length && marks[j] === marks[i]) j++;
    out.push(marks[i] ? <span key={i} class={marks[i]} data-start={i}>{text.slice(i, j)}</span> : <span key={i}>{text.slice(i, j)}</span>);
    i = j;
  }
  return <div class="note" data-testid="note">{text ? out : <span class="soft">{t('s5.hint')}</span>}</div>;
}

export function S06Review({ id, fid }: { id: string; fid: string }) {
  const a = useApp();
  const tk = a.repo.ticket(id);
  const f = tk ? a.repo.fittings(id).find((x) => x.id === fid) : undefined;
  const [editor, setEditor] = useState<EditorOpen | null>(null);
  const [droppedOpen, setDroppedOpen] = useState(false);
  const [focus, setFocus] = useState(0);
  const [flash, setFlash] = useState<[number, number] | null>(null);
  const [error, setError] = useState('');
  const started = useRef(false);
  const seenPins = useRef(new Set<string>());

  const ai = a.ai.value;
  useEffect(() => {
    if (started.current || !tk || !f || !ai) return;
    if (a.route.value.includes('read=1') && f.status === 'draft' && f.readBy === 'none') { started.current = true; ai.startRead(id, fid); }
  }, [ai]);
  // Each pin counts once while this screen is open (4h pin_shown).
  useEffect(() => {
    if (!tk || !f || f.status === 'confirmed') return;
    const p = a.work.pins(tk, f);
    const unread = a.ai.value?.progress(fid) ? [] : Object.keys(p.clauses); // not shown while a read runs
    const keys = [...Object.entries(p.lines).flatMap(([lid, ps]) => ps.map((x) => `${lid}|${x.rule}`)), ...p.fitting.map((x) => `f|${x.rule}`), ...unread.map((c) => `c|${c}`)];
    for (const k of keys) if (!seenPins.current.has(k)) { seenPins.current.add(k); a.usage.count('pin_shown'); }
  });

  if (!tk || !f) {
    return <><TopBar title={t('s6.title')} /><div class="page"><Empty><p>{t('s4.error')}</p><button type="button" class="btn main" onClick={() => a.go('/queue', true)}>{t('s4.backToQueue')}</button></Empty></div></>;
  }
  const locked = f.status === 'confirmed';
  const pins = locked ? null : a.work.pins(tk, f);
  const live = f.lines.filter((l) => l.status !== 'rejected');
  const full = f.lines.length >= limits.linesPerFitting; // 16.A15 S6: the 40 line cap
  const progress = ai?.progress(fid) ?? null;
  // While a read runs no part of the note is unread yet: no boxed parts and no count. They show the moment it ends,
  // stops or fails.
  const boxed = new Set(progress ? [] : Object.keys(pins?.clauses ?? {}));
  const canConfirm = !!pins && pins.canConfirm && !progress && (live.length > 0 || f.remarks.length > 0);
  const readNothing = f.readBy !== 'none' && f.readBy !== 'manual' && !f.lines.length && !progress;

  async function put(next: FittingRec) {
    setError('');
    try { await a.work.saveFitting(tk!, next); } catch { setError(t('s9.error')); }
  }

  async function answer(line: Line | undefined, pin: Pin, ans: string) {
    const r = applyAnswer({ fitting: f!, pin: pin as never, answer: ans, clauses: f!.review.clauses, newId });
    if (r.ui === 'edit_line' && line) { setEditor({ line }); return; }
    if (r.ui === 'edit_cloth' && line) { setEditor({ line, cloth: true }); return; }
    if (r.ui === 'add_line') { const c = f!.review.clauses.find((x) => x.id === pin.clauseId); setEditor({ clause: c }); return; }
    if (r.ui === 'approve') { a.go(`/t/${id}/approve`); return; }
    if (r.ui === 'new_fitting') { const n = a.work.newFitting(tk!, ''); await a.work.saveFitting(tk!, n); a.go(`/t/${id}/note/${n.id}`); return; }
    if (r.ui) return;
    a.usage.count('pin_answered');
    let next: FittingRec = { ...f!, ...(r.fitting as Partial<FittingRec>) };
    if (r.clauseDecision) next = a.work.markRemark(next, r.clauseDecision.clauseId);
    await put(next);
  }

  async function confirm() {
    a.usage.count('lines_confirm_start');
    try { await a.work.confirm(tk!, f!); a.usage.count('lines_confirm_end'); ai?.afterConfirm?.(id, fid); a.go(`/t/${id}`, true); } catch { setError(t('s9.blocked.pins')); }
  }

  function showQuote(l: Line) {
    if (l.quoteStart < 0) return;
    setFlash([l.quoteStart, l.quoteEnd]);
    setTimeout(() => setFlash(null), 900);
    document.querySelector(`[data-start="${l.quoteStart}"]`)?.scrollIntoView?.({ block: 'center' });
  }

  useEffect(() => {
    const key = (e: KeyboardEvent) => {
      if ((e.target as HTMLElement)?.closest?.('input,textarea,select,[role=dialog]')) return;
      if (e.key === 'j' || e.key === 'k') { e.preventDefault(); setFocus((x) => Math.max(0, Math.min(f!.lines.length - 1, x + (e.key === 'j' ? 1 : -1)))); }
      if (e.key === 'e' && !locked && f!.lines[focus]) { e.preventDefault(); setEditor({ line: f!.lines[focus] }); }
      if (/^[1-4]$/.test(e.key) && pins) {
        const l = f!.lines[focus];
        const p = l && (pins.lines[l.id] ?? [])[0];
        const id_ = p?.answers[Number(e.key) - 1];
        if (p && id_) { e.preventDefault(); void answer(l, p, id_); }
      }
      if (e.key === 'Enter' && (e.ctrlKey || e.metaKey) && canConfirm) { e.preventDefault(); void confirm(); }
    };
    window.addEventListener('keydown', key);
    return () => window.removeEventListener('keydown', key);
  });

  const footer = t('s6.footer', { lines: live.length, pins: pins?.red ?? 0, dropped: f.dropped.length });

  return (
    <>
      <TopBar title={t('s6.title')} back={`/t/${id}`} />
      <div class="page">
        <div class="board">
          <div class="stack">
            <p class="soft">{t('s5.title', { n: f.seq })} · {tk.number}{locked ? ` · ${t('s6.locked')}` : ''}</p>
            <Note f={f} boxed={boxed} flash={flash} />
            {needsManualReview(f.noteText) && <p class="band" role="status" data-testid="manual-review">{t('s6.manualReview')}</p>}
            {progress && (
              <div class="notice row" role="status"><span class="grow">{t('s6.reading', { i: progress.part, n: progress.of })}</span>
                <button type="button" class="btn" onClick={() => ai?.stop(fid)}>{t('s6.stop')}</button></div>
            )}
            {readNothing && <p class="notice">{t('s6.empty')}</p>}
            {!locked && !progress && ai?.rest?.(fid) && (
              <div class="notice row end" role="status">
                <button type="button" class="btn main" onClick={() => ai.readRest?.(id, fid)}>{t('s6.readRest')}</button>
              </div>
            )}
            {!locked && ai?.proposal?.(fid) && (
              <div class="notice row end" role="status" data-testid="new-lines">
                <button type="button" class="btn main" onClick={() => void ai.useNew?.(id, fid)}>{t('s6.useNew')}</button>
              </div>
            )}
            {ai?.error?.(fid) === 's6.signalLost' ? (
              <div class="notice row" role="alert" data-testid="read-error">
                <span class="grow">{t('s6.signalLost', { n: f.review.clauses.filter((c) => !c.lineIds.length).length })}</span>
                {!locked && <button type="button" class="btn" onClick={() => ai.startRead(id, fid)}>{t('common.tryAgain')}</button>}
              </div>
            ) : ai?.error?.(fid) === 'err.deviceQuota' ? (
              // Spec 5c: the phone has read all it can for now. The cloud for this note (not in Device model only), or by hand.
              <div class="notice stack" role="alert" data-testid="read-error">
                <span>{t('err.deviceQuota')}</span>
                {!locked && (
                  <div class="row">
                    {a.cloudAllowed.value && !a.repo.shop()?.deviceOnly && (
                      <button type="button" class="btn" onClick={() => ai.startRead(id, fid, { cloud: true })}>{t('s6.useCloud')}</button>
                    )}
                    <button type="button" class="btn" onClick={() => setEditor({})}>{t('s5.byHand')}</button>
                  </div>
                )}
              </div>
            ) : ai?.error?.(fid) === 'err.deviceMissing' ? (
              // Spec 5c: the model is gone. "Open" goes to S0.
              <div class="notice" data-testid="read-error">
                {a.gate.value.kind === 'ready' || a.gate.value.kind === 'missing'
                  ? <div class="row" role="status">
                    <span class="grow">{t('err.deviceMissing')}</span>
                    <button type="button" class="btn" onClick={() => a.go('/model')}>{t('s15.open')}</button>
                  </div>
                  : <ReadModelNotice />}
              </div>
            ) : ai?.error?.(fid) && <p class="notice" role="alert" data-testid="read-error">{t(ai.error(fid)!)}</p>}
            {!locked && f.review.clauses.filter((c) => boxed.has(c.id)).map((c) => (
              <div key={c.id} class="card boxed" data-testid="boxed">
                <div class="row"><PinIcon colour="red" /><span class="grow">{f.noteText.slice(c.start, c.end)}</span></div>
                <p class="err">{t('pin.R6')}</p>
                <div class="row">
                  <button type="button" class="btn" disabled={full} onClick={() => setEditor({ clause: c })}><Icon name="add" />{t('s6.addLine')}</button>
                  <button type="button" class="btn" onClick={() => put(a.work.markRemark(f, c.id))}>{t('s6.remark')}</button>
                </div>
              </div>
            ))}
          </div>
          <div class="stack">
            {f.lines.map((l, i) => {
              const lp = pins?.lines[l.id] ?? [];
              const unit = l.unit === 'none' ? '' : l.unit;
              return (
                <article key={l.id} class={`card slide-in ${l.status === 'rejected' ? 'struck' : ''} ${i === focus ? 'focused' : ''}`} data-testid="line-card" onFocusCapture={() => setFocus(i)}>
                  <div class="row">
                    <strong class="grow">{lineName(l)}</strong>
                    {l.origin === 'manual' ? <SourceChip by="manual" /> : <SourceChip by={l.origin} />}
                  </div>
                  <div class="row">
                    {l.amount !== undefined && <span class="amount">{l.nm !== undefined && unit ? amountText(l.nm, unit) : String(l.inputText ?? l.amount)}</span>}
                    {!unit && l.amount !== undefined && <span class="soft">?</span>}
                    {l.basis !== 'unstated' && <span class="chip">{t(`s6.basis.${l.basis}`)}</span>}
                  </div>
                  {l.quote && <button type="button" class="btn link start small" onClick={() => showQuote(l)}>“{l.quote}”</button>}
                  {l.remark && <p class="soft">{l.remark}</p>}
                  {l.status !== 'rejected' && lp.map((p, k) => (
                    <div key={k} class="stack snug">
                      <div class="row snug"><PinIcon colour={p.colour === 'red' ? 'red' : 'blue'} /><span class={p.colour === 'red' ? 'err' : ''}>{pinText(p)}</span></div>
                      <div class="chips">{p.answers.map((ans) => (
                        <button key={ans} type="button" class="chip" onClick={() => answer(l, p, ans)}>{answerLabel(ans, p, l)}</button>
                      ))}</div>
                    </div>
                  ))}
                  {!locked && l.status !== 'rejected' && (
                    <div class="row end">
                      <button type="button" class="btn" onClick={() => setEditor({ line: l })}><Icon name="edit" />{t('common.edit')}</button>
                      <button type="button" class="btn" onClick={() => put(a.work.removeLine(f, l.id))}><Icon name="delete" />{t('common.remove')}</button>
                    </div>
                  )}
                </article>
              );
            })}
            {pins?.fitting.map((p, k) => (
              <div key={k} class="card"><div class="row"><PinIcon colour="blue" /><span>{pinText(p)}</span></div>
                <div class="chips">{p.answers.map((ans) => <button key={ans} type="button" class="chip" onClick={() => answer(undefined, p, ans)}>{answerLabel(ans, p)}</button>)}</div></div>
            ))}
            {!progress && (
              <div class="row">
                <span class="grow" data-testid="footer">{f.dropped.length ? <button type="button" class="btn link" onClick={() => setDroppedOpen(true)}>{footer}</button> : footer}</span>
              </div>
            )}
            {error && <p class="err" role="alert">{error}</p>}
            {!locked && full && <p class="notice" role="status" data-testid="line-cap">{t('s6.cap')}</p>}
            {!locked && !canConfirm && !progress && <p id="confirm-why" class="help">{t(pins && !pins.canConfirm ? 's6.why.pins' : 's6.why.noLines')}</p>}
            {!locked && (
              <div class="row end">
                <button type="button" class="btn" disabled={full} onClick={() => setEditor({})}>{t('s6.addLine')}</button>
                {ai && f.noteText && <button type="button" class="btn" onClick={() => ai.startRead(id, fid)}>{t('s6.readAgain')}</button>}
                <button type="button" class="btn main" disabled={!canConfirm} aria-busy={!!progress} aria-describedby={!canConfirm && !progress ? 'confirm-why' : undefined} onClick={confirm}>{t('s6.confirm')}</button>
              </div>
            )}
          </div>
        </div>
      </div>
      {editor && <LineEditor tk={tk} f={f} open={editor} onClose={() => setEditor(null)} onSave={async (next) => { await put(next); setEditor(null); }} />}
      {droppedOpen && (
        <Sheet title={t('s6.droppedTitle')} onClose={() => setDroppedOpen(false)}>
          {f.dropped.map((d, i) => <div key={i} class="card"><p>“{d.quote}”</p><p class="soft">{t(`s6.dropped.${d.reason}`)}</p></div>)}
          <button type="button" class="btn" onClick={() => setDroppedOpen(false)}>{t('common.close')}</button>
        </Sheet>
      )}
    </>
  );
}
