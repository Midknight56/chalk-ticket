// S4. Ticket: what is to be done now, the fittings it came from, the approved versions, the price.
import { useEffect, useState } from 'preact/hooks';
import { useApp } from '../app/app';
import { t } from '../strings';
import { Ask, Empty, GarmentMap, PriceRows, Sheet, SourceChip, StatusPill, TopBar } from '../ui/parts';
import { dueText, timeText } from '../ui/format';
import { sentenceFor } from '@shared/logic/sentences';
import type { FittingRec, Ticket } from '../data/types';

function by(f: FittingRec): 'device' | 'cloud' | 'manual' | 'unknown' {
  return f.readBy === 'device' ? 'device' : f.readBy === 'cloud' || f.readBy === 'mixed' ? 'cloud' : f.readBy === 'unknown' ? 'unknown' : 'manual';
}

export function S04Ticket({ id }: { id: string }) {
  const a = useApp();
  const tk = a.repo.ticket(id);
  const [menu, setMenu] = useState(false);
  const [ask, setAsk] = useState(false);
  const [custSheet, setCustSheet] = useState(false);
  const [workAsk, setWorkAsk] = useState(false);

  const fittings = tk ? a.repo.fittings(id) : [];
  const versions = tk ? a.repo.versions(id).slice().reverse() : [];
  const draft = fittings.find((f) => f.status === 'draft');
  const confirmed = fittings.filter((f) => f.status === 'confirmed');
  const closed = tk?.state === 'picked_up' || tk?.state === 'cancelled';
  const notCached = !!tk && a.work.notCached(tk);
  const forked = !!tk && a.work.forkOf(tk).forked;
  const full = !!tk && !draft && a.work.fittingsFull(tk);
  const canApprove = !!tk && !closed && !draft && confirmed.length > 0 && tk.state === 'fitted' && !notCached && !forked;
  // Why Approve is off, in one line under the buttons. The bands above already explain "not saved" and "two devices".
  const approveWhy = !tk || canApprove || notCached || forked || tk.state === 'cancelled' ? null
    : ['approved', 'in_work', 'ready', 'picked_up'].includes(tk.state) ? 's4.why.approved'
    : draft ? 's4.why.draft' : confirmed.length === 0 ? 's4.why.noFitting' : null;
  const lines = tk ? a.work.stateLines(id) : [];

  // A second reading still waiting is asked again when the ticket opens, and when the signal, the cloud setting or the
  // waiting reading itself arrives while it is open.
  const ai = a.ai.value;
  const waiting = confirmed.filter((f) => f.secondReader.status === 'waiting').length;
  useEffect(() => { if (waiting) ai?.ticketOpened?.(id); }, [ai, id, waiting, a.cloudAllowed.value, a.online.value]);

  async function linked(target: Ticket) {
    const n = await a.work.linkedTicket(target);
    a.go(`/t/${n.id}`);
  }

  async function newFitting(target: Ticket, afterWork = false) {
    if (!draft && !afterWork && (target.state === 'in_work' || target.state === 'ready')) { setWorkAsk(true); return; }
    if (!draft && a.work.fittingsFull(target)) { await linked(target); return; }
    if (draft) { a.go(draft.lines.length || draft.readBy !== 'none' ? `/t/${id}/review/${draft.id}` : `/t/${id}/note/${draft.id}`); return; }
    const f = a.work.newFitting(target, '');
    await a.work.saveFitting(target, f);
    a.go(`/t/${target.id}/note/${f.id}`);
  }

  useEffect(() => {
    if (!tk) return;
    const key = (e: KeyboardEvent) => {
      if ((e.target as HTMLElement)?.closest?.('input,textarea,select,[role=dialog]')) return;
      const k = e.key.toLowerCase();
      if (k === 'f' && !closed) { e.preventDefault(); void newFitting(tk); }
      if (k === 'c' && confirmed.length > 1) { e.preventDefault(); a.go(`/t/${id}/compare`); }
      if (k === 'a' && canApprove) { e.preventDefault(); a.go(`/t/${id}/approve`); }
      if (k === 'p' && tk.currentVersionId) { e.preventDefault(); a.go(`/t/${id}/v/${tk.currentVersionId}`); }
    };
    window.addEventListener('keydown', key);
    return () => window.removeEventListener('keydown', key);
  });

  if (!tk) {
    return (
      <>
        <TopBar title={t('s4.ticket')} />
        <div class="page"><Empty><p>{t('s4.error')}</p><button type="button" class="btn main" onClick={() => a.go('/queue', true)}>{t('s4.backToQueue')}</button></Empty></div>
      </>
    );
  }

  const customer = tk.customerRef ? a.repo.customer(tk.customerRef) : undefined;
  const shop = a.repo.shop()!;
  const draftTotals = lines.length ? a.work.approvalDraft(tk).totals : null;
  const pinsOpen = draft ? a.work.pins(tk, draft) : null;
  const mapLines = [
    ...lines.map((l) => ({ id: l.sourceLineIds[0] ?? l.keys[0], part: l.part, side: l.side, red: false })),
    ...(draft && pinsOpen ? draft.lines.filter((l) => l.status !== 'rejected' && (pinsOpen.lines[l.id] ?? []).some((p) => p.colour === 'red'))
      .map((l) => ({ id: l.id, part: l.part, side: l.side, red: true })) : []),
  ];
  const sourceOf = (lineId: string) => fittings.find((f) => f.lines.some((l) => l.id === lineId));

  return (
    <>
      <TopBar title={`${t('s4.ticket')} ${tk.number}`} back="/queue">
        <button type="button" class="btn" aria-label={t('s4.moreActions')} onClick={() => setMenu(true)}>...</button>
      </TopBar>
      <div class="page">
        <div class="card">
          <div class="title-row">
            <StatusPill state={tk.state} />
            <span class="big-num mono">{tk.number}</span>
            {tk.rush && <span class="chip red">{t('s3.rush')}</span>}
          </div>
          <p>{t(`garment.${tk.garment}`)}{tk.label ? ` · ${tk.label}` : ''}</p>
          <p class="soft">{t('s3.due')}: {dueText(tk.dueDate)}</p>
          {customer && <p class="soft">{customer.name}</p>}
        </div>
        {notCached && <div class="band" role="status"><span>{t('s4.notCached')}</span></div>}
        {forked && (
          <div class="band" role="alert"><span>{t('s4.fork')}</span>
            <button type="button" class="btn" onClick={() => a.go(`/t/${id}/choose`)}>{t('s20.title')}</button></div>
        )}
        {tk.stale && (
          <div class="band" role="alert"><span>{a.work.detailsChanged(tk) ? t('s4.detailsChanged') : t('pin.R13')}</span>
            <button type="button" class="btn" onClick={() => a.go(`/t/${id}/approve`)}>{t('s4.approve')}</button></div>
        )}
        <div class="board">
          <div class="stack">
            <GarmentMap garment={tk.garment} lines={mapLines} onPick={(lid) => { const f = sourceOf(lid); if (f) a.go(`/t/${id}/review/${f.id}`); }} />
            <div class="row">
              {closed ? (
                tk.state === 'cancelled' && !fittings.length
                  ? <button type="button" class="btn main" onClick={() => a.work.setState(tk, 'draft')}>{t('s4.openAgain')}</button>
                  : <button type="button" class="btn main" onClick={() => linked(tk)}>{t('s4.startAnother')}</button>
              ) : (
                <button type="button" class="btn main" onClick={() => newFitting(tk)}>{draft ? t('s4.resume') : full ? t('s4.linkedFull') : t('s4.newFitting')}</button>
              )}
              <button type="button" class="btn" disabled={confirmed.length < 2} aria-describedby={confirmed.length < 2 ? 'compare-why' : undefined} onClick={() => a.go(`/t/${id}/compare`)}>{t('s4.compare')}</button>
              <button type="button" class="btn" disabled={!canApprove} aria-describedby={approveWhy ? 'approve-why' : undefined}
                onClick={() => a.go(`/t/${id}/approve`)}>{t('s4.approve')}</button>
            </div>
            {confirmed.length < 2 && <p id="compare-why" class="help">{t('s4.why.compare')}</p>}
            {approveWhy && <p id="approve-why" class="help">{t(approveWhy)}</p>}
          </div>
          <div class="stack">
            <section class="card">
              <h2>{t('s4.now')}</h2>
              {lines.length === 0 ? <p>{t('s4.empty')}</p> : (
                <ul class="stack plain">
                  {lines.map((l) => (
                    <li key={l.keys.join()}>
                      <button type="button" class="btn link start"
                        onClick={() => { const f = sourceOf(l.sourceLineIds[0]); if (f) a.go(`/t/${id}/review/${f.id}`); }}>{sentenceFor(l)}</button>
                    </li>
                  ))}
                </ul>
              )}
              {tk.remarks.length > 0 && <div class="stack tight"><h3>{t('s10.notes')}</h3>{tk.remarks.map((r, i) => <p key={i} class="soft">{r}</p>)}</div>}
            </section>
            <section class="card">
              <h2>{t('s4.price')}</h2>
              {draftTotals ? (
                <PriceRows currency={shop.currency} total={[t('s4.total'), draftTotals.totalMinor]} rows={[
                  [t('s4.subtotal'), draftTotals.subtotalMinor],
                  ...(tk.rush ? [[t('s4.rush'), draftTotals.rushMinor] as [string, number]] : []),
                  [t('s4.tax'), draftTotals.taxMinor],
                ]} />
              ) : <p class="soft">{t('s4.noPrice')}</p>}
            </section>
            <section class="card">
              <h2>{t('s4.fittings')}</h2>
              {fittings.map((f) => {
                const live = f.lines.filter((l) => l.status !== 'rejected').length;
                const red = f.status === 'draft' ? a.work.pins(tk, f).red : 0;
                return (
                  <button key={f.id} type="button" class="card click" data-testid="fitting-row"
                    onClick={() => a.go(f.status === 'draft' && !f.lines.length && f.readBy === 'none' ? `/t/${id}/note/${f.id}` : `/t/${id}/review/${f.id}`)}>
                    <span class="row"><strong>{t('s4.fittingRow', { n: f.seq })}</strong><span class="soft">{timeText(f.createdAt)}</span><SourceChip by={by(f)} /></span>
                    <span class="row soft"><span>{t('s4.lineCount', { n: live })}</span>{red > 0 && <span class="err">{t('s4.pinCount', { n: red })}</span>}
                      {f.status === 'confirmed' && <span>{t('s6.locked')}</span>}</span>
                  </button>
                );
              })}
            </section>
            <section class="card">
              <h2>{t('s4.ticket')}</h2>
              {versions.map((v) => (
                <button key={v.id} type="button" class="card click" onClick={() => a.go(`/t/${id}/v/${v.id}`)}>
                  <span class="row"><strong>{v.id === tk.currentVersionId && !tk.stale ? t('s4.versionCurrent', { n: v.n }) : t('s4.versionOld', { n: v.n })}</strong>
                    <span class="mono">{v.code}</span><span class="soft">{timeText(v.approvedAt)}</span></span>
                </button>
              ))}
            </section>
          </div>
        </div>
      </div>
      {menu && (
        <Sheet title={t('s4.ticket')} onClose={() => setMenu(false)}>
          <button type="button" class="btn" onClick={() => { setMenu(false); a.go(`/t/${id}/edit`); }}>{t('s4.menu.editGarment')}</button>
          <button type="button" class="btn" onClick={() => { setMenu(false); setCustSheet(true); }}>{t('s4.menu.customer')}</button>
          {!closed && <button type="button" class="btn danger" onClick={() => { setMenu(false); setAsk(true); }}>{t('s4.menu.cancel')}</button>}
          {a.work.needsRenumber(tk) && <button type="button" class="btn" onClick={async () => { setMenu(false); await a.work.renumber(tk); }}>{t('s4.menu.renumber')}</button>}
          <button type="button" class="btn" onClick={() => setMenu(false)}>{t('common.close')}</button>
        </Sheet>
      )}
      {ask && <Ask text={t('s4.cancelAsk', { number: tk.number })} onNo={() => setAsk(false)} onYes={async () => { setAsk(false); await a.work.setState(tk, 'cancelled'); a.go('/queue', true); }} />}
      {custSheet && <CustomerSheet tk={tk} onClose={() => setCustSheet(false)} />}
      {workAsk && (
        <Ask text={t('s4.workChanged.ask')} no={t('s4.workChanged.no')} yes={t('s4.workChanged.yes')} onClose={() => setWorkAsk(false)}
          onNo={async () => { setWorkAsk(false); await newFitting(await a.work.reviseAfterWork(tk), true); }}
          onYes={async () => { setWorkAsk(false); await linked(tk); }} />
      )}
    </>
  );
}

function CustomerSheet({ tk, onClose }: { tk: Ticket; onClose: () => void }) {
  const a = useApp();
  const old = tk.customerRef ? a.repo.customer(tk.customerRef) : undefined;
  const [c, setC] = useState({ name: old?.name ?? '', phone: old?.phone ?? '', email: old?.email ?? '' });
  async function save() {
    await a.work.setCustomer(tk, c);
    onClose();
  }
  return (
    <Sheet title={t('s3.customer')} onClose={onClose}>
      {(['name', 'phone', 'email'] as const).map((k) => (
        <label key={k} class="field">{t(`s3.customer.${k}`)}
          <input value={c[k]} type={(k === 'email' ? 'email' : k === 'phone' ? 'tel' : 'text') as 'text'} onInput={(e) => setC({ ...c, [k]: (e.target as HTMLInputElement).value })} />
        </label>
      ))}
      <div class="row end"><button type="button" class="btn" onClick={onClose}>{t('common.cancel')}</button><button type="button" class="btn main" onClick={save}>{t('common.save')}</button></div>
    </Sheet>
  );
}
