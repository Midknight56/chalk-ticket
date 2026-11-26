// S13. Prices: the shop's own price list, typed once or pasted.
import { useRef, useState } from 'preact/hooks';
import { useApp } from '../app/app';
import { t } from '../strings';
import { waitMessageKey } from '../ui/waitMessage';
import { Ask, Empty, Select, Sheet, TopBar } from '../ui/parts';
import type { PriceImport } from '../ai/prices';
import { money } from '../ui/format';
import { currencyDigits } from '@shared/logic/price';
import limits from '@shared/rules/limits.json';
import { parsePriceField } from '@shared/logic/units';
import garments from '@shared/rules/garments.json';
import parts from '@shared/rules/parts.json';
import ops from '@shared/rules/ops.json';
import type { PriceRow } from '../data/types';

const GARMENTS = Object.keys(garments.garments);
const PART = parts.parts as Record<string, { shown: string }>;
const OPS = ops.ops as Record<string, { shown: string }>;
type SortKey = 'label' | 'garment' | 'part' | 'op' | 'priceMinor';

function Editor({ row, onClose }: { row?: PriceRow; onClose: () => void }) {
  const a = useApp();
  const shop = a.repo.shop()!;
  const d = currencyDigits(shop.currency);
  const [v, setV] = useState({
    label: row?.label ?? '', garment: row?.garment ?? 'any', part: row?.part ?? 'any', op: row?.op ?? 'shorten',
    price: row ? (row.priceMinor / 10 ** d).toFixed(d) : '', chargeScope: row?.chargeScope ?? 'whole_garment',
  });
  const [err, setErr] = useState('');
  const [ask, setAsk] = useState(false);
  async function save() {
    const p = parsePriceField(v.price, d);
    if (!v.label.trim()) { setErr(t('s13.col.job')); return; }
    if (!p.ok || p.minor < 1) { setErr(t('s13.pin.check')); return; }
    await a.work.savePrice({ ...(row ? { id: row.id } : {}), label: v.label.trim(), garment: v.garment as PriceRow['garment'], part: v.part, op: v.op, priceMinor: p.minor, chargeScope: v.chargeScope as PriceRow['chargeScope'] });
    onClose();
  }
  const sel = (k: 'garment' | 'part' | 'op' | 'chargeScope', label: string, opts: [string, string][]) => (
    <label class="field">{label}
      <Select value={v[k]} onChange={(e) => setV({ ...v, [k]: (e.target as HTMLSelectElement).value })}>{opts.map(([val, txt]) => <option key={val} value={val}>{txt}</option>)}</Select>
    </label>
  );
  return (
    <Sheet title={row ? row.label : t('s13.add')} onClose={onClose}>
      <label class="field">{t('s13.col.job')}<input value={v.label} maxLength={60} onInput={(e) => setV({ ...v, label: (e.target as HTMLInputElement).value })} /></label>
      {sel('garment', t('s13.col.garment'), [['any', t('s13.any')], ...GARMENTS.map((g) => [g, t(`garment.${g}`)] as [string, string])])}
      {sel('part', t('s13.col.part'), [['any', t('s13.any')], ...Object.keys(PART).map((p) => [p, PART[p].shown] as [string, string])])}
      {sel('op', t('s13.col.do'), Object.keys(OPS).filter((o) => o !== 'cancel').map((o) => [o, OPS[o].shown] as [string, string]))}
      {sel('chargeScope', t('s13.col.scope'), [['whole_garment', t('s13.scope.whole_garment')], ['each_side', t('s13.scope.each_side')], ['both', t('s13.scope.both')]])}
      <label class="field">{t('s13.col.price')} ({shop.currency})<input inputMode="decimal" value={v.price} onInput={(e) => setV({ ...v, price: (e.target as HTMLInputElement).value })} /></label>
      {err && <p class="err">{err}</p>}
      <div class="row end">
        {row && <button type="button" class="btn danger" onClick={() => setAsk(true)}>{t('common.remove')}</button>}
        <button type="button" class="btn" onClick={onClose}>{t('common.cancel')}</button>
        <button type="button" class="btn main" onClick={save}>{t('common.save')}</button>
      </div>
      {ask && row && <Ask text={t('s13.removeAsk')} onNo={() => setAsk(false)} onYes={async () => { await a.repo.deletePriceRow(row.id); onClose(); }} />}
    </Sheet>
  );
}

type ReviewItem = { kind: 'heading'; line: string } | { kind: 'notImported'; line: string } | { kind: 'rows'; rows: PriceImport['rows'] };

/** 16.A6: the review in the order of the list; each found row once, at its first line; rows on no line at the end. */
function importReview(found: PriceImport): ReviewItem[] {
  const byId = new Map(found.rows.map((r) => [r.id, r]));
  const shown = new Set<string>();
  const out: ReviewItem[] = [];
  for (const l of found.lines ?? []) {
    if (l.kind === 'heading' || l.kind === 'notImported') { out.push(l.kind === 'heading' ? { kind: 'heading', line: l.line } : { kind: 'notImported', line: l.line }); continue; }
    const rows = l.rowIds.filter((id) => !shown.has(id) && byId.has(id)).map((id) => byId.get(id)!);
    rows.forEach((r) => shown.add(r.id));
    if (rows.length) out.push({ kind: 'rows', rows });
  }
  const rest = found.rows.filter((r) => !shown.has(r.id));
  if (rest.length) out.push({ kind: 'rows', rows: rest });
  return out;
}

export function S13Prices() {
  const a = useApp();
  const shop = a.repo.shop()!;
  const [edit, setEdit] = useState<PriceRow | 'new' | null>(null);
  const [paste, setPaste] = useState(false);
  const [text, setText] = useState('');
  const saving = useRef(false);
  const [found, setFound] = useState<PriceImport | null>(() => { const f = a.ai.value?.takeFoundPrices?.() ?? null; return f; });
  const [keep, setKeep] = useState<Record<string, boolean>>(() => Object.fromEntries((found?.rows ?? []).map((x) => [x.id, !x.pins.includes('check')])));
  const [busy, setBusy] = useState(false);
  const [note, setNote] = useState('');
  const [capHit, setCapHit] = useState(false);
  const ai = a.ai.value;
  function keepFile() {
    const url = URL.createObjectURL(new Blob([JSON.stringify(found, null, 2)], { type: 'application/json' }));
    const link = document.createElement('a');
    link.href = url;
    link.download = 'chalk-ticket-price-import.json';
    link.click();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
  }

  async function readList() {
    if (!ai?.readPrices) return;
    if (!a.online.value) { ai.queuePrices?.(text); setPaste(false); setText(''); setNote(t('s13.queued')); return; }
    setBusy(true);
    try {
      const r = await ai.readPrices(text);
      if (r.waiting) ai.queuePrices?.(text);
      // 16.A6: a row whose price needs a pick starts with Keep off.
      setKeep(Object.fromEntries(r.rows.map((x) => [x.id, !x.pins.includes('check')])));
      setFound(r);
      setPaste(false);
    } catch { setNote(t('s13.partFailed')); } finally { setBusy(false); }
  }
  async function saveFound() {
    // R-35 (spec 4164): a second tap while this save runs adds nothing.
    if (saving.current) return;
    const kept = found!.rows.filter((r) => keep[r.id]);
    // R-35: a row keeps its import row's id, so the same review saved again (a resumed import) is skipped, not added.
    const have = new Set(a.repo.priceRows().map((r) => r.id));
    const add = kept.filter((r) => !have.has(r.id));
    // 16.A15 S13: at most 2000 rows; past that nothing is saved and the draft stays.
    if (a.repo.priceRows().length + add.length > limits.priceRowsMax) { setCapHit(true); return; }
    saving.current = true;
    try {
      for (const r of add) await a.work.savePrice({ id: r.id, label: r.label, garment: r.garment, part: r.part, op: r.op, priceMinor: r.priceMinor, chargeScope: 'whole_garment', quote: r.quote, origin: 'cloud' });
    } finally { saving.current = false; }
    setNote(t('s13.done', { added: kept.length, dropped: found!.dropped + found!.rows.length - kept.length }));
    setFound(null);
  }
  const [sort, setSort] = useState<SortKey>('label');
  const rows = a.repo.priceRows().slice().sort((x, y) => (x[sort] < y[sort] ? -1 : x[sort] > y[sort] ? 1 : 0));
  const cols: [SortKey, string][] = [['label', 's13.col.job'], ['garment', 's13.col.garment'], ['part', 's13.col.part'], ['op', 's13.col.do'], ['priceMinor', 's13.col.price']];
  return (
    <>
      <TopBar title={t('s13.title')} />
      <div class="page">
        <div class="row">
          <button type="button" class="btn main" onClick={() => (a.repo.priceRows().length >= limits.priceRowsMax ? setNote(t('s13.cap')) : setEdit('new'))}>{t('s13.add')}</button>
          <button type="button" class="btn" disabled={shop.deviceOnly} onClick={() => setPaste(true)}>{t('s13.paste')}</button>
        </div>
        {shop.deviceOnly && <p class="soft">{t('s13.deviceOnly')}</p>}
        {note && <p class="help" role="status">{note}</p>}
        {rows.length === 0 ? <Empty><p>{t('s13.empty')}</p></Empty> : (
          <div class="table-wrap">
            <table class="price-table">
              <thead><tr>{cols.map(([k, s], i) => <th key={k} class={i > 0 && i < cols.length - 1 ? 'wide-col' : undefined} aria-sort={sort === k ? 'ascending' : 'none'}><button type="button" class="btn link" onClick={() => setSort(k)}>{t(s)}</button></th>)}</tr></thead>
              <tbody>{rows.map((r) => (
                <tr key={r.id} data-testid="price-row" class="clickable" onClick={() => setEdit(r)}>
                  <td><button type="button" class="btn link cell-link" onClick={(e) => { e.stopPropagation(); setEdit(r); }}>{r.label}</button>
                    <span class="narrow-sub help">{[r.garment === 'any' ? t('s13.any') : t(`garment.${r.garment}`), r.part === 'any' ? t('s13.any') : PART[r.part]?.shown, OPS[r.op]?.shown].join(' · ')}</span></td>
                  <td class="wide-col">{r.garment === 'any' ? t('s13.any') : t(`garment.${r.garment}`)}</td>
                  <td class="wide-col">{r.part === 'any' ? t('s13.any') : PART[r.part]?.shown}</td>
                  <td class="wide-col">{OPS[r.op]?.shown}</td>
                  <td class="mono">{money(r.priceMinor, r.currency)}</td>
                </tr>
              ))}</tbody>
            </table>
          </div>
        )}
      </div>
      {edit && <Editor row={edit === 'new' ? undefined : edit} onClose={() => setEdit(null)} />}
      {paste && (
        <Sheet title={t('s13.paste')} onClose={() => setPaste(false)}>
          <textarea class="input" aria-label={t('s13.paste')} maxLength={20000} value={text} onInput={(e) => setText((e.target as HTMLTextAreaElement).value)} />
          {!a.online.value && <p class="soft">{t('common.needsSignal')}</p>}
          {!text.trim() && <p class="help" id="paste-why">{t('s13.why.empty')}</p>}
          <div class="row end">
            <button type="button" class="btn" onClick={() => setPaste(false)}>{t('common.cancel')}</button>
            <button type="button" class="btn main" disabled={!text.trim() || !ai?.readPrices || busy} aria-busy={busy || !ai?.readPrices} aria-describedby={!text.trim() ? 'paste-why' : undefined} onClick={() => void readList()}>{a.online.value ? t('s13.read') : t('s5.readLater')}</button>
          </div>
          {busy && <p class="help" role="status">{t('s13.loading')}</p>}
        </Sheet>
      )}
      {found && (
        <Sheet title={t('s13.read')} onClose={() => { setFound(null); setCapHit(false); }}>
          {importReview(found).map((it, i) => it.kind === 'heading' ? (
            <p key={`h${i}`} class="soft ruled" data-testid="import-heading">{it.line}</p>
          ) : it.kind === 'notImported' ? (
            <div key={`n${i}`} class="row ruled" data-testid="import-skipped">
              <span class="grow help">"{it.line}"</span>
              <span class="err">{t('s13.notImported')}</span>
            </div>
          ) : it.rows.map((r) => (
            <label key={r.id} class="row ruled" data-testid="import-row">
              <input type="checkbox" checked={!!keep[r.id]} onChange={(e) => setKeep({ ...keep, [r.id]: (e.target as HTMLInputElement).checked })} />
              <span class="grow stack snug">
                <span>{r.label}</span>
                <span class="help">"{r.quote}"</span>
                {r.pins.map((p) => <span key={p} class="err">{t(p === 'check' ? 's13.pin.check' : 's13.pin.twoPrices')}</span>)}
              </span>
              <span class="mono">{money(r.priceMinor, shop.currency)}</span>
            </label>
          )))}
          {found.dropped > 0 && <p class="help">{t('s13.dropped', { n: found.dropped })}</p>}
          {found.failedBlocks > 0 && <p class="err">{t('s13.partFailed')}</p>}
          {found.waiting && <p class="help">{t(waitMessageKey(a))}</p>}
          {capHit && <p class="err" role="alert">{t('s13.cap')}</p>}
          {capHit && <button type="button" class="btn" onClick={keepFile}>{t('s13.keepFile')}</button>}
          <div class="row end">
            <button type="button" class="btn" onClick={() => setFound(null)}>{t('common.cancel')}</button>
            <button type="button" class="btn main" disabled={!found.rows.some((r) => keep[r.id])} onClick={() => void saveFound()}>{t('s13.saveRows')}</button>
          </div>
        </Sheet>
      )}
    </>
  );
}
