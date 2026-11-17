// S18. Customer copy: what will be done, in the customer's language. The instructions are a fixed code table.
import { useState } from 'preact/hooks';
import { useApp } from '../app/app';
import { t } from '../strings';
import { Empty, TopBar } from '../ui/parts';
import { dueText } from '../ui/format';
import { copyRows, DICT, type CopyLine, type Lang } from '../data/copy';
import { sentenceFor } from '@shared/logic/sentences';

const LANGS: [Lang, string][] = [['en', 'English'], ['es', 'Español'], ['fr', 'Français']];

export function S18CustomerCopy({ id }: { id: string }) {
  const a = useApp();
  const tk = a.repo.ticket(id);
  const [lang, setLang] = useState<Lang>('en');
  if (!tk) return <><TopBar title={t('s18.title')} /><div class="page"><Empty><p>{t('s4.error')}</p></Empty></div></>;
  const v = tk.currentVersionId && !tk.stale ? a.repo.versions(id).find((x) => x.id === tk.currentVersionId) : undefined;
  const lines: CopyLine[] = v ? v.lines : a.work.stateLines(id).map((l) => ({ ...l, unit: l.unit === 'none' ? undefined : l.unit, sentence: sentenceFor(l) }));
  const d = DICT[lang];
  const rows = copyRows(lines, lang);
  return (
    <>
      <TopBar title={t('s18.title')} back={`/t/${id}`} />
      <div class="page">
        <div class="chips no-print" role="group">
          {LANGS.map(([k, name]) => <button key={k} type="button" class="chip" aria-pressed={lang === k} lang={k} onClick={() => setLang(k)}>{name}</button>)}
        </div>
        <article class="card" lang={lang} data-testid="copy">
          <h2>{d.fixed.title}</h2>
          <p><span>{d.fixed.number}</span> <span class="mono">{tk.number}</span> · {d.fixed.ready} {dueText(tk.dueDate)}</p>
          {!v && <p class="err">{d.fixed.notApproved}</p>}
          <div class="table-wrap">
            <table class="price-table">
              <thead><tr><th>{d.fields.part}</th><th>{d.fields.action}</th><th>{d.fields.side}</th><th>{d.fields.amount}</th></tr></thead>
              <tbody>{rows.map((r, i) => (
                <>
                  <tr key={i}><td>{r.part}</td><td>{r.op}</td><td>{r.side}</td><td class="mono">{r.amount}</td></tr>
                  {r.warning && <tr key={`w${i}`}><td colSpan={4} class="err">{r.warning}</td></tr>}
                </>
              ))}</tbody>
            </table>
          </div>
          {lang !== 'en' && <div class="stack soft" lang="en">{lines.map((l, i) => <p key={i} class="help">{l.sentence}</p>)}</div>}
          {lang !== 'en' && !a.online.value && <p class="soft">{t('s18.needsSignal')}</p>}
        </article>
        <div class="row no-print">
          <button type="button" class="btn main" onClick={() => window.print()}>{t('common.print')}</button>
        </div>
      </div>
    </>
  );
}
