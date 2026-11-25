// S2. Queue: every open ticket by due date, filters, search, and New ticket.
import { badRecords } from '../data/badRecords';
import { useCallback, useEffect, useRef, useState } from 'preact/hooks';
import { useFitHint } from '../ui/fit';
import { useApp } from '../app/app';
import { t } from '../strings';
import { Empty, GarmentIcon, ListCard, PinIcon, StatusPill, TopBar } from '../ui/parts';
import { Icon } from '../ui/Icon';
import { dueText, money } from '../ui/format';
import { isOverdue, todayLocal } from '@shared/logic/dates';
import type { QueueFilter } from '../data/work';
import type { Ticket } from '../data/types';

const FILTERS: [QueueFilter, string][] = [['toRead', 's2.filter.toRead'], ['toApprove', 's2.filter.toApprove'], ['toSew', 's2.filter.toSew'], ['ready', 's2.filter.ready'], ['all', 's2.filter.all']];

export function TicketCard({ tk, onOpen }: { tk: Ticket; onOpen: () => void }) {
  const a = useApp();
  const today = todayLocal(new Date(a.work.stamp()));
  const out = a.work.isOutOfDate(tk);
  // The customer and the price S4 shows for this ticket: the name when it is on this device, the approved total
  // while that version is current.
  const customer = tk.customerRef ? a.repo.customer(tk.customerRef) : undefined;
  const v = tk.currentVersionId && !out ? a.repo.versions(tk.id).find((x) => x.id === tk.currentVersionId) : undefined;
  return (
    <ListCard testId="ticket-card" onOpen={onOpen} icon={<GarmentIcon garment={tk.garment} />}
      title={<><span class="big-num mono num-card">{tk.number}</span>{out && <span class="stamp">{t('s2.outOfDate')}</span>}</>}
      lines={<>
        {customer && <strong class="wrap">{customer.name}</strong>}
        <span class="wrap">{tk.label || t(`garment.${tk.garment}`)}</span>
        {isOverdue(tk.dueDate, today, tk.state)
          ? <span class="overdue due"><Icon name="schedule" />{dueText(tk.dueDate)}</span>
          : <span class="soft">{dueText(tk.dueDate)}</span>}
      </>}
      {...(v ? { amount: money(v.totalMinor, v.currency) } : {})}
      status={<>
        <StatusPill state={tk.state} />
        {tk.openPins > 0 && <span class="chip red"><PinIcon colour="red" size={14} />{tk.openPins}</span>}
      </>} />
  );
}

const PAGE = 50;

export function S02Queue() {
  const a = useApp();
  const [filter, setFilter] = useState<QueueFilter>('all');
  const [q, setQ] = useState('');
  // 16.A15: page 50 at a time in due date and id order; a search looks in the loaded pages until "Search all tickets".
  const [shown, setShown] = useState(PAGE);
  const [all, setAll] = useState(false);
  const [failed, setFailed] = useState(false);
  const search = useRef<HTMLInputElement | null>(null);
  const fitHint = useFitHint();
  const searchRef = useCallback((el: HTMLInputElement | null) => { search.current = el; fitHint(el); }, [fitHint]);
  let list: Ticket[] = [];
  let more = false;
  try {
    const every = a.work.queue(filter, '');
    const loaded = new Set(every.slice(0, shown).map((x) => x.id));
    list = a.work.queue(filter, q).filter((x) => all || loaded.has(x.id));
    more = !q.trim() && every.length > shown;
  } catch { if (!failed) setFailed(true); }
  // A4 (spec 136): reads the tickets saved on this device again; it never blocks the screen.
  async function refresh() {
    try { await a.repo.reload(); } catch { /* the list stays as it was */ }
    a.rev.value++;
  }
  async function searchAll() {
    setAll(true);
    if (!a.online.value || !a.searchAccount) return;
    try { await a.searchAccount(q); } catch { /* the device's own matches still show */ }
  }
  const any = a.repo.tickets().some((x) => x.state !== 'picked_up' && x.state !== 'cancelled');

  useEffect(() => {
    const key = (e: KeyboardEvent) => {
      const typing = (e.target as HTMLElement)?.closest?.('input,textarea,select');
      if (typing) return;
      if (e.key === 'n' || e.key === 'N') { e.preventDefault(); a.go('/new'); }
      if (e.key === '/') { e.preventDefault(); search.current?.focus(); }
    };
    window.addEventListener('keydown', key);
    return () => window.removeEventListener('keydown', key);
  }, []);

  return (
    <>
      <TopBar title={t('s2.title')} />
      <div class="page">
        {badRecords.value.length > 0 && (
          <div class="band err no-print" role="status">
            <span>{t('err.cannotOpen')}</span>
            <button type="button" class="btn" onClick={() => a.go('/bad-records')}>{t('s15.open')}</button>
          </div>
        )}
        {failed ? (
          <Empty><p>{t('s2.error')}</p><button type="button" class="btn main" onClick={() => setFailed(false)}>{t('common.tryAgain')}</button></Empty>
        ) : !any ? (
          <Empty>
            <svg viewBox="0 0 120 80" class="empty-art" aria-hidden="true">
              <path d="M10 10 H95 L110 25 V70 H10 Z" fill="var(--card)" stroke="currentColor" stroke-width="3" stroke-linejoin="round" />
              <circle cx="96" cy="24" r="4" fill="none" stroke="currentColor" stroke-width="3" />
              <path d="M22 34 H70 M22 46 H84 M22 58 H58" stroke="currentColor" stroke-width="3" stroke-dasharray="6 4" />
            </svg>
            <p>{t('s2.empty')}</p>
            <button type="button" class="btn main" onClick={() => a.go('/new')}>{t('s2.new')}</button>
            <button type="button" class="btn" onClick={() => void refresh()}>{t('s2.refresh')}</button>
          </Empty>
        ) : (
          <>
            <div class="row">
              <span class="search-box grow search"><Icon name="search" />
                <input ref={searchRef} class="input" type="search" placeholder={t('s2.search')} aria-label={t('s2.search')} value={q}
                  onInput={(e) => { setQ((e.target as HTMLInputElement).value); setAll(false); }} /></span>
              <button type="button" class="btn main" onClick={() => a.go('/new')}><Icon name="add" />{t('s2.new')}</button>
            </div>
            <div class="chips scroll" role="toolbar">
              {FILTERS.map(([f, k]) => <button key={f} type="button" class="chip" aria-pressed={filter === f} onClick={() => setFilter(f)}>{t(k)}</button>)}
            </div>
            <div class="list-group">
              {list.map((tk) => <TicketCard key={tk.id} tk={tk} onOpen={() => a.go(`/t/${tk.id}`)} />)}
            </div>
            {more && <button type="button" class="btn" onClick={() => setShown(shown + PAGE)}>{t('s2.loadMore')}</button>}
            {q.trim() && !all && <button type="button" class="btn" onClick={() => void searchAll()}>{t('s2.searchAll')}</button>}
            {q.trim() && all && !a.online.value && <p class="hint" role="status">{t('s2.searchOffline')}</p>}
            <button type="button" class="btn" onClick={() => void refresh()}>{t('s2.refresh')}</button>
          </>
        )}
      </div>
    </>
  );
}
