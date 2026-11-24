// S8. Compare fittings: what changed between two fittings, with every unit change worked out.
import { useState } from 'preact/hooks';
import { printPage, useApp } from '../app/app';
import { t } from '../strings';
import { Empty, Select, TopBar } from '../ui/parts';
import { compareRows, type CompareRow } from '../data/compare';

const GROUPS: CompareRow['kind'][] = ['changed', 'new', 'carried', 'dropped'];

export function S08Compare({ id }: { id: string }) {
  const a = useApp();
  const tk = a.repo.ticket(id);
  const confirmed = tk ? a.repo.fittings(id).filter((f) => f.status === 'confirmed') : [];
  const [from, setFrom] = useState(confirmed.length > 1 ? confirmed[confirmed.length - 2].seq : 1);
  const [to, setTo] = useState(confirmed.length ? confirmed[confirmed.length - 1].seq : 1);
  if (!tk) return <><TopBar title={t('s8.title')} /><div class="page"><Empty><p>{t('s4.error')}</p></Empty></div></>;
  const rows = confirmed.length > 1 ? compareRows(a.repo.fittings(id), from, to, a.repo.shop()!.unit) : [];
  const fittingOf = (lineId?: string) => (lineId ? a.repo.fittings(id).find((f) => f.lines.some((l) => l.id === lineId)) : undefined);

  return (
    <>
      <TopBar title={t('s8.title')} back={`/t/${id}`}>
        <button type="button" class="btn no-print" onClick={() => printPage(a)}>{t('common.print')}</button>
      </TopBar>
      <div class="page">
        {confirmed.length < 2 ? <Empty><p>{t('s8.empty')}</p></Empty> : (
          <>
            <div class="row">
              {([[from, setFrom], [to, setTo]] as const).map(([v, set], i) => (
                <label key={i} class="field grow">{t('s4.fittingRow', { n: '' }).trim()}
                  <Select value={v} onChange={(e) => set(Number((e.target as HTMLSelectElement).value))}>
                    {confirmed.map((f) => <option key={f.id} value={f.seq}>{t('s4.fittingRow', { n: f.seq })}</option>)}
                  </Select>
                </label>
              ))}
            </div>
            {GROUPS.map((g) => {
              const list = rows.filter((r) => r.kind === g);
              if (!list.length) return null;
              return (
                <section key={g} class="card">
                  <h2>{t(`s8.${g}`)}</h2>
                  {list.map((r) => (
                    <button key={r.key} type="button" class="card click compare-row" data-testid="compare-row"
                      onClick={() => { const f = fittingOf(r.lineId); if (f) a.go(`/t/${id}/review/${f.id}`); }}>
                      <strong>{r.where}</strong>
                      <span class="compare-cols"><span class="mono">{r.before || '—'}</span><span class="mono">{r.after || '—'}</span></span>
                    </button>
                  ))}
                </section>
              );
            })}
          </>
        )}
      </div>
    </>
  );
}
