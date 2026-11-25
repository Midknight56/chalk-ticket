// S1. First run: three cards, then the unit and the money, then Start.
import { useEffect, useState } from 'preact/hooks';
import { useApp, deletedNotice, clearDeleted } from '../app/app';
import { ShopExistsError } from '../data/work';
import { t } from '../strings';
import { Ruler, Select, useTopFit } from '../ui/parts';
import { CURRENCIES, deviceCurrency } from '../ui/currency';

// Web says "this device": the app may run on a computer (clarity check, 17 Nov).
const CARDS = ['s1.card1.web', 's1.card2', 's1.card3'];

export function S01FirstRun() {
  const a = useApp();
  const top = useTopFit();
  const [step, setStep] = useState(0);
  const [unit, setUnit] = useState<'cm' | 'in' | null>(null);
  const [currency, setCurrency] = useState(deviceCurrency());
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  useEffect(() => { a.usage.count('tour_start'); }, []);

  async function start() {
    if (!unit) return;
    setBusy(true);
    try {
      await a.work.startShop({ unit, currency });
      clearDeleted();
      a.usage.count('tour_end');
      a.go('/model?first=1', true);
    } catch (e) {
      // Another tab started the shop first: nothing was written here, and the app opens that shop.
      if (e instanceof ShopExistsError) { a.go('/', true); return; }
      setError(t('s1.error'));
    } finally { setBusy(false); }
  }

  return (
    <>
      <header class="top" ref={top}><div class="top-row"><h1>{t('app.name')}</h1></div><Ruler /></header>
      <div class="page">
        {deletedNotice.value && <p class="band no-print" role="status">{t('s15.deleted')}</p>}
        {step < CARDS.length ? (
          <div class="stack">
            <div class="first-cards">
              {CARDS.map((k, i) => (
                <div key={k} class="card" data-active={i === step} hidden={i !== step} data-wide-show>
                  <span class="step-num">{i + 1}</span>
                  <h2>{t(k)}</h2>
                </div>
              ))}
            </div>
            <div class="row end">
              <button type="button" class="btn" onClick={() => setStep(CARDS.length)}>{t('common.skip')}</button>
              <button type="button" class="btn main" onClick={() => setStep(step + 1)}>{t('common.next')}</button>
            </div>
          </div>
        ) : (
          <div class="stack">
            <h2>{t('s1.unit')}</h2>
            <div class="row">
              {(['cm', 'in'] as const).map((u) => (
                <button key={u} type="button" class={`btn grow btn-xl ${unit === u ? 'main' : ''}`} aria-pressed={unit === u} onClick={() => setUnit(u)}>{u}</button>
              ))}
            </div>
            <label class="field">{t('s1.money')}
              <Select value={currency} onChange={(e) => setCurrency((e.target as HTMLSelectElement).value)}>
                {CURRENCIES.map((c) => <option key={c} value={c}>{c}</option>)}
              </Select>
            </label>
            <p class="help">{t('s1.customerNote')}</p>
            <p class="help">{t('s1.age')}</p>
            {error && <p class="err" role="alert">{error}</p>}
            <button type="button" class="btn main" disabled={!unit || busy} onClick={start} aria-describedby={!unit ? 's1-pick-unit' : undefined}>{t('s1.start')}</button>
            {!unit && <p class="help" id="s1-pick-unit">{t('s1.pickUnit')}</p>}
          </div>
        )}
      </div>
    </>
  );
}
