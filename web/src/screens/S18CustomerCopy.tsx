// S18. Customer copy: what will be done, in the customer's language. The instructions are a fixed code table.
import { useEffect, useState } from 'preact/hooks';
import type { CopyResult } from '../ai/copy';
import { printPage, useApp } from '../app/app';
import { ReadModelNotice } from './S00ModelGate';
import { t } from '../strings';
import { BottomBar, Empty, Switch, TopBar } from '../ui/parts';
import { dueText } from '../ui/format';
import { useStackTable } from '../ui/fit';
import { copyDate, copyRows, DICT, type CopyLine, type Lang } from '../data/copy';
import { sentenceFor } from '@shared/logic/sentences';

const LANGS: [Lang, string][] = [['en', 'English'], ['es', 'Español'], ['fr', 'Français']];

export function S18CustomerCopy({ id }: { id: string }) {
  const a = useApp();
  const tk = a.repo.ticket(id);
  const [lang, setLang] = useState<Lang>('en');
  const [made, setMade] = useState<Partial<Record<Lang, CopyResult | 'writing'>>>({});
  const [typed, setTyped] = useState<Partial<Record<Lang, string>>>({});
  // 16.A4: the name only after "Include customer name" in this share step; off each time the copy opens.
  const [includeName, setIncludeName] = useState(false);
  const ai = a.ai.value;
  const stack = useStackTable();
  if (!tk) return <><TopBar title={t('s18.title')} /><div class="page"><Empty><p>{t('s4.error')}</p></Empty></div></>;
  const v = tk.currentVersionId && !tk.stale ? a.repo.versions(id).find((x) => x.id === tk.currentVersionId) : undefined;
  const lines: CopyLine[] = v ? v.lines : a.work.stateLines(id).map((l) => ({ ...l, unit: l.unit === 'none' ? undefined : l.unit, sentence: sentenceFor(l) }));
  const d = DICT[lang];
  const customer = includeName && tk.customerRef ? a.repo.customer(tk.customerRef) : undefined;
  const sentences = lines.filter((l) => !('remark' in l && l.remark)).map((l) => l.sentence);
  function writeCopy() {
    if (lang === 'en' || !ai?.makeCopy || !sentences.length) return;
    const l = lang;
    setMade((m) => ({ ...m, [l]: 'writing' }));
    void ai.makeCopy(sentences, l).then((r) => setMade((m) => ({ ...m, [l]: r }))).catch(() => setMade((m) => ({ ...m, [l]: { status: 'failed' } })));
  }
  useEffect(() => { if (!made[lang]) writeCopy(); }, [lang]);
  const cur = lang === 'en' ? undefined : made[lang];
  const deviceTimedOut = cur && cur !== 'writing' && cur.status === 'deviceTimeout';
  const gate = a.gate.value;
  const checkFailed = gate.kind === 'error' && gate.reason === 'check_failed';
  const copyBlocked = cur && cur !== 'writing' && (cur.status === 'failed' || cur.status === 'needsSignal');
  const canType = deviceTimedOut || copyBlocked && (checkFailed || !!typed[lang]);
  const explanation = canType ? typed[lang] ?? '' : '';
  const langName = lang === 'es' ? 'Spanish' : 'French';
  const rows = copyRows(lines, lang);
  // 16.A6: the Spanish and French dictionaries carry "Check this translation." until a language review sets reviewed.
  const unchecked = lang !== 'en' && !d.reviewed;
  const canShare = typeof navigator !== 'undefined' && 'share' in navigator;
  // The copy as the customer reads it: header, then one row per line with its warning.
  const shareText = [
    d.fixed.title,
    t('s18.head', { number: d.fixed.number, ticket: tk.number, ready: d.fixed.ready, due: copyDate(tk.dueDate, lang) }),
    ...(customer ? [customer.name] : []),
    ...rows.flatMap((r) => [[r.part, r.op, r.side, r.amount].filter(Boolean).join(' '), ...(r.warning ? [r.warning] : [])]),
    ...(unchecked ? [d.fixed.checkTranslation] : []),
    ...(explanation.trim() ? [explanation.trim()] : []),
  ].join('\n');
  return (
    <>
      <TopBar title={t('s18.title')} back={`/t/${id}`} />
      <div class="page">
        <div class="chips no-print" role="group">
          {LANGS.map(([k, name]) => <button key={k} type="button" class="chip" aria-pressed={lang === k} lang={k} onClick={() => setLang(k)}>{name}</button>)}
        </div>
        {tk.customerRef && <div class="no-print"><Switch label={t('s10.includeName')} checked={includeName} onChange={setIncludeName} /></div>}
        {unchecked && <p class="err no-print" lang="en" data-testid="check-translation">{t('s18.checkTranslation')}</p>}
        <article class="card receipt" lang={lang} data-testid="copy">
          <header class="receipt-head stack hair">
            <h2>{d.fixed.title}</h2>
            <p><span>{d.fixed.number}</span> <span class="mono">{tk.number}</span> · {d.fixed.ready} {copyDate(tk.dueDate, lang)}</p>
            {customer && <p>{customer.name}</p>}
          </header>
          {!v && <p class="err">{d.fixed.notApproved}</p>}
          <div class="table-wrap" ref={stack}>
            <table class="price-table">
              <thead><tr><th>{d.fields.part}</th><th>{d.fields.action}</th><th>{d.fields.side}</th><th>{d.fields.amount}</th></tr></thead>
              <tbody>{rows.map((r, i) => (
                <>
                  <tr key={i}><td data-head={d.fields.part}>{r.part}</td><td data-head={d.fields.action}>{r.op}</td><td data-head={d.fields.side}>{r.side}</td><td class="mono" data-head={d.fields.amount}>{r.amount}</td></tr>
                  {r.warning && <tr key={`w${i}`}><td colSpan={4} class="err">{r.warning}</td></tr>}
                </>
              ))}</tbody>
            </table>
          </div>
          {unchecked && <p class="help">{d.fixed.checkTranslation}</p>}
          {cur && cur !== 'writing' && cur.status === 'ok' ? (
            <div class="stack snug" data-testid="copy-explained">{cur.sentences.map((s, i) => <p key={i}>{s}</p>)}</div>
          ) : lang !== 'en' && <div class="stack soft" lang="en">{lines.map((l, i) => <p key={i} class="help">{l.sentence}</p>)}</div>}
          {cur === 'writing' && <p class="help no-print" role="status" lang="en">{t('s18.writing', { language: langName })}</p>}
          {cur && cur !== 'writing' && cur.status === 'ok' && cur.device && <p class="err" lang="en">{t('s18.deviceNote')}</p>}
          {cur && cur !== 'writing' && cur.status === 'failed' && <p class="err no-print" lang="en">{t('s18.failed')}</p>}
          {!checkFailed && cur && cur !== 'writing' && cur.status === 'needsSignal' && <p class="soft no-print" lang="en">{t('s18.needsSignal')}</p>}
          {cur && cur !== 'writing' && (cur.status === 'failed' || cur.status === 'needsSignal') &&
            (a.gate.value.kind === 'ready' ? <button type="button" class="btn no-print" onClick={writeCopy}>{t('common.tryAgain')}</button>
              : <ReadModelNotice />)}
          {canType && <>
            {deviceTimedOut && <p class="err no-print" role="status">{d.fixed.deviceTimeout}</p>}
            <label class="field no-print">
              {d.fixed.typeExplanation}
              <textarea value={explanation} onInput={(e) => {
                const value = e.currentTarget.value;
                setTyped((m) => ({ ...m, [lang]: value }));
              }} />
            </label>
            {explanation.trim() && <p class="copy-typed-print">{explanation.trim()}</p>}
          </>}
        </article>
        {/* Spec S18 controls "Print", "Share". The one main action is Share where the browser can share. */}
        {canShare ? (
          <>
            <div class="row no-print"><button type="button" class="btn" onClick={() => printPage(a)}>{t('common.print')}</button></div>
            <BottomBar>
              <button type="button" class="btn main"
                onClick={() => navigator.share({ title: `${t('app.name')} ${tk.number}`, text: shareText }).catch(() => {})}>{t('common.share')}</button>
            </BottomBar>
          </>
        ) : (
          <BottomBar><button type="button" class="btn main" onClick={() => printPage(a)}>{t('common.print')}</button></BottomBar>
        )}
      </div>
    </>
  );
}
