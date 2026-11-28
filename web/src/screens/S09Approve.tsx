// S9. Approve: one last look in plain words, with the price, then a deliberate act.
import { useEffect, useRef, useState } from 'preact/hooks';
import { useApp } from '../app/app';
import { t } from '../strings';
import { waitMessageKey } from '../ui/waitMessage';
import { Ask, BottomBar, Empty, PinIcon, Switch, TopBar } from '../ui/parts';
import { Icon } from '../ui/Icon';
import { money } from '../ui/format';
import { whereOf } from '@shared/logic/sentences';
import { currencyDigits, linePrice } from '@shared/logic/price';
import { parsePriceField } from '@shared/logic/units';
import { MOTION } from '../ui/tokens';

function HoldToApprove({ disabled, why, onDone }: { disabled: boolean; why?: string; onDone: () => void }) {
  const [p, setP] = useState(0);
  const raf = useRef(0);
  const start = useRef(0);
  const stop = () => { cancelAnimationFrame(raf.current); start.current = 0; setP(0); };
  const begin = () => {
    if (disabled || start.current) return;
    start.current = performance.now();
    const step = (now: number) => {
      const x = Math.min(1, (now - start.current) / MOTION.chalkMs);
      setP(x);
      if (x >= 1) { start.current = 0; onDone(); return; }
      raf.current = requestAnimationFrame(step);
    };
    raf.current = requestAnimationFrame(step);
  };
  useEffect(() => () => cancelAnimationFrame(raf.current), []);
  return (
    <button type="button" class="btn hold" disabled={disabled} aria-describedby={disabled ? why : 'hold-help'}
      onPointerDown={begin} onPointerUp={stop} onPointerLeave={stop} onPointerCancel={stop}
      onKeyDown={(e) => { if (e.key === ' ' && !e.repeat) { e.preventDefault(); begin(); } }} onKeyUp={(e) => { if (e.key === ' ') stop(); }}>
      <span class="chalk" style={{ width: `${p * 100}%` }} />
      <span class="hold-label"><Icon name="touch_app" />{t('s9.hold')}</span>
    </button>
  );
}

export function S09Approve({ id }: { id: string }) {
  const a = useApp();
  const tk = a.repo.ticket(id);
  const [prices, setPrices] = useState<Record<string, number>>({});
  const [editing, setEditing] = useState<string | null>(null);
  const [priceText, setPriceText] = useState('');
  const [agreed, setAgreed] = useState(false);
  const [ask, setAsk] = useState(false);
  const [error, setError] = useState('');
  if (!tk) return <><TopBar title={t('s9.title')} /><div class="page"><Empty><p>{t('s4.error')}</p></Empty></div></>;
  const shop = a.repo.shop()!;
  const lines = a.work.stateLines(id);
  const draft = a.work.approvalDraft(tk, prices);
  // 16.A5: two equally specific rows match a line: the tailor picks one (or types a price) before approval.
  const tie = Object.keys(draft.choose).find((k) => !(k in prices));
  const block = a.work.approvalBlock(tk) ?? (tie ? t('s9.chooseRow') : null);
  const last = a.repo.fittings(id).filter((f) => f.status === 'confirmed').pop();
  const sr = last?.secondReader;
  const srText = !sr ? t('s9.sr.off')
    : sr.status === 'off' ? t(sr.at && shop.secondReader && !shop.deviceOnly ? 's9.sr.notAsked' : 's9.sr.off')
    : sr.status === 'agreed' ? t('s9.sr.matches')
    : sr.status === 'differs' ? t('s9.sr.differs', { n: sr.diffs.filter((d) => !d.kept).length }) : sr.status === 'failed' ? t('s9.sr.failed')
    : !sr.at ? t('s9.sr.notChecked')
    : a.online.value ? t('s10.sr', { state: t(waitMessageKey(a)) }) : t('s9.sr.waiting');

  async function keepMine(diffId: string) {
    const cur = a.repo.fittings(id).find((f) => f.id === last!.id)!;
    const diffs = cur.secondReader.diffs.map((d) => (d.id === diffId ? { ...d, kept: true } : d));
    await a.work.saveFitting(a.repo.ticket(id)!, { ...cur, secondReader: { ...cur.secondReader, diffs, kept: diffs.every((d) => d.kept) } });
  }
  async function fixInNew(quote: string) {
    const t0 = a.repo.ticket(id)!;
    const f = a.work.newFitting(t0, quote);
    await a.work.saveFitting(t0, f);
    a.go(`/t/${id}/note/${f.id}`);
  }

  async function approve() {
    setError('');
    a.usage.count('approve_start');
    try {
      const v = await a.work.approve(a.repo.ticket(id)!, a.work.approvalDraft(a.repo.ticket(id)!, prices), { agreed });
      a.usage.count('approve_end');
      a.noteApproval(v.id);
      a.go(`/t/${id}/v/${v.id}`, true);
    } catch { a.usage.count('approve_fail'); setError(t('s9.error')); }
  }

  function savePrice(key: string) {
    const r = parsePriceField(priceText, currencyDigits(shop.currency));
    if (r.ok) setPrices({ ...prices, [key]: r.minor });
    setEditing(null);
  }

  return (
    <>
      <TopBar title={t('s9.title')} back={`/t/${id}`} />
      <div class="page">
        <section class="card">
          <h2>{tk.number}</h2>
          {lines.map((l, i) => {
            const vl = draft.lines[i];
            const needs = l.op === 'shorten' && l.kind === 'change' && l.nm !== undefined;
            const cut = a.work.cutOf(tk, l);
            return (
              <div key={vl.key} class="stack snug ruled" data-testid="approve-line">
                <div class="row"><span class="grow">{vl.sentence}</span>
                  {editing === vl.key ? (
                    <span class="row snug">
                      <input class="input price-input" inputMode="decimal" aria-label={t('s13.col.price')} value={priceText}
                        onInput={(e) => setPriceText((e.target as HTMLInputElement).value)} onKeyDown={(e) => { if (e.key === 'Enter') savePrice(vl.key); }} />
                      <button type="button" class="btn" onClick={() => savePrice(vl.key)}>{t('common.ok')}</button>
                    </span>
                  ) : (
                    <button type="button" class="btn mono" onClick={() => { setEditing(vl.key); setPriceText((vl.priceMinor / 10 ** currencyDigits(shop.currency)).toFixed(currencyDigits(shop.currency))); }}>
                      {vl.priceMinor ? money(vl.priceMinor, shop.currency) : t('s4.noPrice')}</button>
                  )}
                </div>
                {draft.choose[vl.key] && !(vl.key in prices) && (
                  <div class="chips" role="group" aria-label={t('s9.chooseRow')}>
                    {draft.choose[vl.key].map((r) => (
                      <button key={r.id} type="button" class="chip" data-testid="price-choice"
                        onClick={() => setPrices({ ...prices, [vl.key]: linePrice(l.side, r) })}>
                        {money(linePrice(l.side, r), shop.currency)} · {r.label}</button>
                    ))}
                  </div>
                )}
                {needs && (
                  <div class="chips" role="group" aria-label={whereOf(l.part, l.side)}>
                    <button type="button" class="chip" aria-pressed={cut === 'cut'} onClick={() => a.work.setCut(tk, l, 'cut')}>{t('s9.cut')}</button>
                    <button type="button" class="chip" aria-pressed={cut === 'turn_up'} onClick={() => a.work.setCut(tk, l, 'turn_up')}>{t('s9.turnUp')}</button>
                  </div>
                )}
                {cut === 'cut' && <p class="err">{t('fixed.cut')}</p>}
              </div>
            );
          })}
        </section>
        <section class="card">
          <table class="money-table"><tbody>
            <tr><td>{t('s4.subtotal')}</td><td>{money(draft.totals.subtotalMinor, shop.currency)}</td></tr>
            {tk.rush && <tr><td>{t('s4.rush')}</td><td>{money(draft.totals.rushMinor, shop.currency)}</td></tr>}
            <tr><td>{t('s4.tax')}</td><td>{money(draft.totals.taxMinor, shop.currency)}</td></tr>
            <tr><td><strong>{t('s4.total')}</strong></td><td class="amount">{money(draft.totals.totalMinor, shop.currency)}</td></tr>
          </tbody></table>
          {!draft.totals.capOk && <p class="err" id="approve-cap">{t('s9.capTotal')}</p>}
        </section>
        <section class="card">
          <div class="row"><PinIcon colour="blue" /><span data-testid="second-reader">{srText}</span></div>
          {sr?.sameModel && <p class="help">{t('s9.sr.sameModel')}</p>}
          {sr?.status === 'differs' && sr.diffs.filter((d) => !d.kept).map((d) => (
            <div key={d.id} class="stack snug ruled" data-testid="sr-diff">
              <p>{d.text}</p>
              <p class="quote">"{d.quote}"</p>
              <div class="row">
                <button type="button" class="btn" onClick={() => void keepMine(d.id)}>{t('ans.keep_mine')}</button>
                <button type="button" class="btn" onClick={() => void fixInNew(d.quote)}>{t('ans.fix_new_fitting')}</button>
              </div>
            </div>
          ))}
          <Switch label={t('s9.agreed')} checked={agreed} onChange={setAgreed} />
          <button type="button" class="btn" onClick={() => a.go(`/t/${id}/copy`)}>{t('s9.copy')}</button>
        </section>
        {block && <p class="err" role="status" id="approve-block" data-testid="approve-block">{block}</p>}
        {block === t('s4.linkedFull') && (
          <button type="button" class="btn main" onClick={async () => { const n = await a.work.linkedTicket(a.repo.ticket(id)!); a.go(`/t/${n.id}`); }}>{t('s4.linkedFull')}</button>
        )}
        {error && <p class="err" role="alert">{error}</p>}
        <p id="hold-help" class="sr">{t('s9.hold')}</p>
        <BottomBar>
          <HoldToApprove disabled={!!block || !draft.totals.capOk} why={block ? 'approve-block' : 'approve-cap'} onDone={approve} />
          <button type="button" class="btn" disabled={!!block || !draft.totals.capOk} aria-describedby={block ? 'approve-block' : !draft.totals.capOk ? 'approve-cap' : undefined} onClick={() => setAsk(true)}>{t('s9.confirmApprove')}</button>
        </BottomBar>
      </div>
      {ask && <Ask text={t('s9.confirmAsk')} onNo={() => setAsk(false)} onYes={() => { setAsk(false); void approve(); }} />}
    </>
  );
}
