// S12. History: picked up and cancelled tickets, newest first, 50 at a time.
import { useState } from 'preact/hooks';
import { useApp } from '../app/app';
import { t } from '../strings';
import { useFitHint } from '../ui/fit';
import { Empty, TopBar } from '../ui/parts';
import { TicketCard } from './S02Queue';

export function S12History() {
  const a = useApp();
  const [q, setQ] = useState('');
  const [shown, setShown] = useState(50);
  const all = a.work.history(q);
  const fitHint = useFitHint();
  return (
    <>
      <TopBar title={t('s12.title')} back="/more" />
      <div class="page">
        <input ref={fitHint} class="input" type="search" placeholder={t('s12.search')} aria-label={t('s12.search')} value={q} onInput={(e) => setQ((e.target as HTMLInputElement).value)} />
        {!a.online.value && <p class="soft">{t('s12.offline')}</p>}
        {all.length === 0 ? <Empty><p>{t('s12.empty')}</p></Empty> : (
          <div class="stack">{all.slice(0, shown).map((tk) => <TicketCard key={tk.id} tk={tk} onOpen={() => a.go(`/t/${tk.id}`)} />)}</div>
        )}
        {all.length > shown && <button type="button" class="btn" onClick={() => setShown(shown + 50)}>{t('s2.loadMore')}</button>}
      </div>
    </>
  );
}
