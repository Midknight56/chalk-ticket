// S3. New ticket (and "Edit garment and due date" from S4).
import { useEffect, useState } from 'preact/hooks';
import { useApp } from '../app/app';
import { t } from '../strings';
import { useFitHint } from '../ui/fit';
import { GarmentIcon, Sheet, Switch, TopBar } from '../ui/parts';
import type { Garment } from '@shared/logic/types';

const GARMENTS: Garment[] = ['trousers', 'jeans', 'skirt', 'dress', 'jacket', 'coat', 'shirt', 'other'];

export function S03NewTicket({ id }: { id?: string }) {
  const fitHint = useFitHint();
  const a = useApp();
  const old = id ? a.repo.ticket(id) : undefined;
  const [number, setNumber] = useState(() => old?.number ?? a.work.freeNumber());
  const [garment, setGarment] = useState<Garment | null>(old?.garment ?? null);
  const [label, setLabel] = useState(old?.label ?? '');
  const [cut, setCut] = useState(0);
  const [due, setDue] = useState(old?.dueDate ?? a.work.defaultDue());
  const [rush, setRush] = useState(old?.rush ?? false);
  const [cust, setCust] = useState({ name: '', phone: '', email: '' });
  const [sheet, setSheet] = useState(false);
  const [busy, setBusy] = useState(false);
  useEffect(() => { if (!old) a.usage.count('ticket_new_start'); }, []);

  function onLabel(v: string) {
    setCut(v.length > 60 ? v.length : 0);
    setLabel(v.slice(0, 60));
  }

  async function save(write: boolean) {
    if (!garment) return;
    setBusy(true);
    try {
      if (old) {
        await a.work.editTicket(old, { garment, label, dueDate: due, rush });
        a.back(`/t/${old.id}`);
        return;
      }
      const tk = await a.work.newTicket({ garment, label, dueDate: due, rush, number, ...(cust.name.trim() ? { customer: cust } : {}) });
      a.usage.count('ticket_new_end');
      if (write) {
        const f = a.work.newFitting(tk, '');
        await a.work.saveFitting(tk, f);
        a.go(`/t/${tk.id}/note/${f.id}`, true);
      } else a.go(`/t/${tk.id}`, true);
    } finally { setBusy(false); }
  }

  return (
    <>
      <TopBar title={old ? t('s4.menu.editGarment') : t('s3.title')} />
      <div class="page">
        <div class="row">
          <span class="big-num mono" data-testid="ticket-number">{t('s3.number', { number })}</span>
          {!old && <button type="button" class="btn" onClick={() => setNumber(a.work.freeNumber())}>{t('s3.newNumber')}</button>}
        </div>
        <div class="garment-grid" role="group" aria-label={t('s3.pickGarment')}>
          {GARMENTS.map((g) => (
            <button key={g} type="button" class={`btn tile ${garment === g ? 'main' : ''}`} aria-pressed={garment === g} onClick={() => setGarment(g)}>
              <GarmentIcon garment={g} />
              <span>{t(`garment.${g}`)}</span>
            </button>
          ))}
        </div>
        <label class="field">{t('s3.label')}
          <input ref={fitHint} aria-label={t('s3.label')} value={label} placeholder={t('s3.labelHint')} onInput={(e) => onLabel((e.target as HTMLInputElement).value)} />
          <span class="help">{t('s3.labelHelper')}</span>
          {cut > 0 && <span class="err">{t('s3.labelCut', { n: cut })}</span>}
        </label>
        <label class="field">{t('s3.due')}
          <input type="date" aria-label={t('s3.due')} value={due} onInput={(e) => setDue((e.target as HTMLInputElement).value || due)} />
        </label>
        <Switch label={t('s3.rush')} checked={rush} onChange={setRush} />
        {!old && <button type="button" class="btn" onClick={() => setSheet(true)}>{t('s3.customer')}{cust.name ? `: ${cust.name}` : ''}</button>}
        {!garment && <p class="help" id="s3-why">{t('s3.why.garment')}</p>}
        <div class="row end">
          <button type="button" class="btn" onClick={() => a.back()}>{t('common.cancel')}</button>
          <button type="button" class="btn" disabled={!garment || busy} aria-describedby={!garment ? 's3-why' : undefined} aria-busy={busy} onClick={() => save(false)}>{t('common.save')}</button>
          {!old && <button type="button" class="btn main" disabled={!garment || busy} aria-describedby={!garment ? 's3-why' : undefined} aria-busy={busy} onClick={() => save(true)}>{t('s3.saveAndWrite')}</button>}
        </div>
      </div>
      {sheet && (
        <Sheet title={t('s3.customer')} onClose={() => setSheet(false)}>
          {(['name', 'phone', 'email'] as const).map((k) => (
            <label key={k} class="field">{t(`s3.customer.${k}`)}
              <input type={(k === 'email' ? 'email' : k === 'phone' ? 'tel' : 'text') as 'text'} value={cust[k]} maxLength={k === 'name' ? 80 : 120}
                onInput={(e) => setCust({ ...cust, [k]: (e.target as HTMLInputElement).value })} />
            </label>
          ))}
          <div class="row end"><button type="button" class="btn main" onClick={() => setSheet(false)}>{t('common.done')}</button></div>
        </Sheet>
      )}
    </>
  );
}
