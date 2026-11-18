// S11. Pickup: close the ticket when the garment leaves. The amount is a note; the app takes no payment.
import { useState } from 'preact/hooks';
import { useApp } from '../app/app';
import { t } from '../strings';
import { Empty, TopBar } from '../ui/parts';
import { money } from '../ui/format';
import { currencyDigits } from '@shared/logic/price';
import { parsePriceField } from '@shared/logic/units';

export function S11Pickup({ id }: { id: string }) {
  const a = useApp();
  const tk = a.repo.ticket(id);
  const v = tk?.currentVersionId ? a.repo.versions(id).find((x) => x.id === tk.currentVersionId) : undefined;
  const shop = a.repo.shop()!;
  const digits = currencyDigits(shop.currency);
  const total = v?.totalMinor ?? 0;
  const [paid, setPaid] = useState((total / 10 ** digits).toFixed(digits));
  const [remark, setRemark] = useState('');
  const [err, setErr] = useState('');
  if (!tk) return <><TopBar title={t('s11.title')} /><div class="page"><Empty><p>{t('s4.error')}</p></Empty></div></>;

  async function done() {
    const r = parsePriceField(paid, digits);
    if (!r.ok) { setErr(t('s11.err')); return; }
    a.usage.count('pickup_start');
    try { await a.work.pickUp(tk!, r.minor, remark); a.usage.count('pickup_end'); a.go('/queue', true); } catch { setErr(t('s11.err')); }
  }

  return (
    <>
      <TopBar title={t('s11.title')} back={`/t/${id}`} />
      <div class="page">
        <div class="card">
          <span class="big-num mono">{tk.number}</span>
          <p class="amount">{t('s4.total')}: {money(total, shop.currency)}</p>
        </div>
        <label class="field">{t('s11.paid')}
          <input inputMode="decimal" value={paid} onInput={(e) => { setPaid((e.target as HTMLInputElement).value); setErr(''); }} />
          {err && <span class="err">{err}</span>}
        </label>
        <label class="field">{t('s7.remark')}<input value={remark} maxLength={280} onInput={(e) => setRemark((e.target as HTMLInputElement).value)} /></label>
        <div class="row end">
          <button type="button" class="btn" onClick={() => a.back(`/t/${id}`)}>{t('common.back')}</button>
          <button type="button" class="btn main" onClick={done}>{t('s11.now')}</button>
        </div>
      </div>
    </>
  );
}
