// S14. Ledger: per feature, how many answers came from this device, the cloud, or are waiting.
import { signal } from '@preact/signals';
import { useApp } from '../app/app';
import { t } from '../strings';
import { TopBar } from '../ui/parts';
import { timeText } from '../ui/format';
import { useStackTable } from '../ui/fit';
import { waitMessageKey } from '../ui/waitMessage';

export interface LedgerRow { feature: 'read' | 'second' | 'prices' | 'copy'; device: number; cloud: number; waiting: number }
export interface LedgerCall { at: string; feature: LedgerRow['feature']; source: 'device' | 'cloud'; model?: string; ms: number }
export interface LedgerView { rows: LedgerRow[]; last: LedgerCall[]; bytesUp: number }

/** Filled by the kit ledger once the model calls are set up. */
export const ledgerView = signal<LedgerView>({
  rows: (['read', 'second', 'prices', 'copy'] as const).map((feature) => ({ feature, device: 0, cloud: 0, waiting: 0 })), last: [], bytesUp: 0,
});

export function S14Ledger() {
  const a = useApp();
  const stack = useStackTable();
  const ai = a.ai.value;
  const superseded = ai?.superseded?.() ?? [];
  const v = ledgerView.value;
  const empty = v.rows.every((r) => !r.device && !r.cloud && !r.waiting);
  return (
    <>
      <TopBar title={t('s14.title')} back="/more" />
      <div class="page">
        <p class="card">{t('s14.card')}</p>
        {empty && <p class="soft">{t('s14.empty')}</p>}
        <div class="table-wrap" ref={stack}>
          <table class="price-table">
            <thead><tr><th /><th>{t('s14.device')}</th><th>{t('s14.cloud')}</th><th>{t('s14.waiting')}</th></tr></thead>
            <tbody>{v.rows.map((r) => (
              <tr key={r.feature} data-testid="ledger-row"><td>{t(`s14.f.${r.feature}`)}</td><td class="mono" data-head={t('s14.device')}>{r.device}</td><td class="mono" data-head={t('s14.cloud')}>{r.cloud}</td><td data-head={t('s14.waiting')}><span class="mono">{r.waiting}</span>{r.waiting > 0 && <p class="soft">{t(waitMessageKey(a))}</p>}</td></tr>
            ))}</tbody>
          </table>
        </div>
        {superseded.length > 0 && (
          <section class="card" data-testid="superseded">
            {superseded.map((x) => (
              <div key={x.fittingId} class="stack" data-testid={`superseded:${x.fittingId}`}>
                <p><strong>{t('s14.f.read')}</strong> <span class="mono">{a.repo.ticket(x.ticketId)?.number ?? ''}</span></p>
                <p class="soft">{t('s14.superseded')}</p>
                <div class="row end">
                  {x.returned && ai?.proposal?.(x.fittingId) && (
                    <button type="button" class="btn main" onClick={() => a.go(`/t/${x.ticketId}/review/${x.fittingId}`)}>{t('s14.reviewReturned')}</button>
                  )}
                  <button type="button" class="btn danger" onClick={() => ai?.dropSuperseded?.(x.fittingId)}>{t('common.remove')}</button>
                </div>
              </div>
            ))}
          </section>
        )}
        {v.last.length > 0 && (
          <section class="card">
            <h2>{t('s14.last')}</h2>
            {v.last.slice(0, 20).map((c, i) => (
              <p key={i} class="row"><span class="soft">{timeText(c.at)}</span><span>{t(`s14.f.${c.feature}`)}</span>
                <span class={`chip ${c.source}`}>{t(`chip.source.${c.source}`)}</span>{c.model && <span class="mono name-wrap">{c.model}</span>}<span class="mono">{c.ms} ms</span></p>
            ))}
          </section>
        )}
        <p>{t('s14.bytes')}: <span class="mono">{v.bytesUp}</span></p>
      </div>
    </>
  );
}
