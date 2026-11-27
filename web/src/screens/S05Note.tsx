// S5. Fitting note: type the note the way a tailor writes it, then have it read or add lines by hand.
import { useEffect, useRef, useState } from 'preact/hooks';
import { useApp } from '../app/app';
import { ReadModelNotice } from './S00ModelGate';
import { NotePreview } from './S17WhatGoesUp';
import { readPromptFor } from '../ai/read';
import { t } from '../strings';
import { Ask, BottomBar, Empty, TopBar } from '../ui/parts';
import limits from '@shared/rules/limits.json';
import { needsManualReview } from '@shared/logic/chunk';

const MAX = limits.noteMaxChars;
type Who = 'device' | 'cloud' | 'deviceOnly' | 'deviceOnlyWait' | 'none';

export function S05Note({ id, fid }: { id: string; fid: string }) {
  const a = useApp();
  const tk = a.repo.ticket(id);
  const f = tk ? a.repo.fittings(id).find((x) => x.id === fid) : undefined;
  const [text, setText] = useState(f?.noteText ?? '');
  const [saved, setSaved] = useState<'idle' | 'saving' | 'saved' | 'failed'>('idle');
  const [ask, setAsk] = useState(false);
  const [over, setOver] = useState(false);
  const [preview, setPreview] = useState<string | null>(null);
  const box = useRef<HTMLTextAreaElement>(null);
  const timer = useRef<ReturnType<typeof setTimeout> | undefined>(undefined);

  const shop = a.repo.shop()!;
  const m = a.model.value;
  const online = a.online.value;
  const cloudOk = a.cloudAllowed.value && !shop.deviceOnly;
  const who: Who = shop.deviceOnly
    ? (m.kind === 'ready' ? 'deviceOnly' : m.kind === 'downloading' ? 'deviceOnlyWait' : 'none')
    : m.kind === 'ready' ? 'device' : online && cloudOk ? 'cloud' : 'none';

  async function persist(value: string) {
    if (!tk || !f) return null;
    const cur = a.repo.fittings(id).find((x) => x.id === fid) ?? f;
    if (cur.status === 'confirmed') return cur;
    const next = a.work.setNote(tk, { ...cur, lines: cur.lines }, value);
    setSaved('saving');
    try { await a.work.saveFitting(tk, next); setSaved('saved'); return next; } catch { setSaved('failed'); return null; }
  }

  function onType(v: string) {
    setOver(v.length > MAX);
    const cut = v.slice(0, MAX);
    setText(cut);
    clearTimeout(timer.current);
    timer.current = setTimeout(() => { void persist(cut); }, 800);
  }
  useEffect(() => () => clearTimeout(timer.current), []);

  function insert(word: string) {
    const el = box.current;
    const at = el?.selectionStart ?? text.length;
    const end = el?.selectionEnd ?? at;
    const pre = text.slice(0, at);
    const add = `${pre && !/\s$/.test(pre) ? ' ' : ''}${word} `;
    onType(pre + add + text.slice(end));
    requestAnimationFrame(() => { el?.focus(); const p = pre.length + add.length; el?.setSelectionRange(p, p); });
  }

  async function go(read: boolean) {
    clearTimeout(timer.current);
    const next = await persist(text);
    if (!next) return;
    setText(next.noteText);
    a.go(`/t/${id}/review/${fid}${read ? '?read=1' : ''}`, true);
  }

  async function back() {
    if (text.trim()) { setAsk(true); return; }
    if (tk && f && f.status === 'draft' && !f.lines.length) await a.work.discardDraft(tk, fid);
    a.back(`/t/${id}`);
  }

  useEffect(() => {
    const key = (e: KeyboardEvent) => { if (e.key === 'Enter' && (e.ctrlKey || e.metaKey) && text.trim() && who !== 'none' && who !== 'deviceOnlyWait') { e.preventDefault(); void go(true); } };
    window.addEventListener('keydown', key);
    return () => window.removeEventListener('keydown', key);
  });

  if (!tk || !f) {
    return <><TopBar title={t('s6.title')} /><div class="page"><Empty><p>{t('s4.error')}</p><button type="button" class="btn main" onClick={() => a.go('/queue', true)}>{t('s4.backToQueue')}</button></Empty></div></>;
  }
  const title = t('s5.title', { n: f.seq });
  const chips = t('s5.chips').split('|');
  const whoLine = who === 'device' ? <p>{t('s5.who.device')}</p>
    : who === 'cloud' ? <p>{t('s5.who.cloud')} {text.trim() && (
      <button type="button" class="btn link" onClick={() => {
        const note = a.work.prepareNote(tk, text);
        setPreview(readPromptFor(tk.garment, a.work.stateLines(id), note, shop.unit, true));
      }}>{t('s5.who.cloudLink')}</button>
    )}</p>
      : who === 'deviceOnly' ? <p>{t('s5.who.deviceOnly')}</p>
        : <ReadModelNotice missing={online ? 'err.deviceMissing' : 's5.who.none'} />;
  const queued = who === 'none' && !shop.deviceOnly && !online && cloudOk;

  return (
    <>
      <TopBar title={title} onBack={back}>
        <span class="soft saved">{saved === 'saving' ? t('s5.saving') : saved === 'saved' ? t('s5.saved') : saved === 'failed' ? t('s5.notSaved') : ''}</span>
      </TopBar>
      <div class="page">
        <textarea ref={box} class="input" aria-label={title} placeholder={t('s5.hint')} value={text} rows={8}
          onInput={(e) => onType((e.target as HTMLTextAreaElement).value)} />
        <div class="row"><span class="soft grow count">{t('s5.count', { n: text.length })}</span>{over && <span class="err">{t('s5.tooLong')}</span>}</div>
        <div class="chips units" role="toolbar" aria-label="Shorthand">
          {chips.map((c) => <button key={c} type="button" class="chip" onClick={() => insert(c)}>{c}</button>)}
        </div>
        {needsManualReview(text) && <p class="band" role="status" data-testid="manual-review">{t('s6.manualReview')}</p>}
        <p class="help">{t('s5.privacy')}</p>
        {whoLine}
        <BottomBar>
          <div class="row actions">
          <button type="button" class="btn" onClick={() => go(false)}>{t('s5.byHand')}</button>
          {who !== 'none' && who !== 'deviceOnlyWait' && <button type="button" class="btn main" disabled={!text.trim()} onClick={() => go(true)}>{t('s5.read')}</button>}
          {queued && <button type="button" class="btn main" disabled={!text.trim()} onClick={async () => { await persist(text); await a.ai.value?.queueRead(id, fid); a.go(`/t/${id}`, true); }}>{t('s5.readLater')}</button>}
          {who === 'none' && !queued && <button type="button" class="btn main" disabled>{t('s5.read')}</button>}
          </div>
        </BottomBar>
      </div>
      {preview !== null && <NotePreview text={preview} onClose={() => setPreview(null)} />}
      {ask && (
        <Ask text={t('s5.keepAsk')} yes={t('s5.keep')} no={t('s5.discard')} onClose={() => setAsk(false)}
          onYes={async () => { setAsk(false); await persist(text); a.back(`/t/${id}`); }}
          onNo={async () => { setAsk(false); if (f.status === 'draft') await a.work.discardDraft(tk, fid); a.back(`/t/${id}`); }} />
      )}
    </>
  );
}
