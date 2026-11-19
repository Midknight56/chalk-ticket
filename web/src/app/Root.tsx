// Picks the screen for the route. No shop yet means the first run (S1).
import { BadRecords } from '../screens/BadRecords';
import { t } from '../strings';
import { useApp, match } from './app';
import { Nav } from '../ui/Nav';
import { S00ModelGate } from '../screens/S00ModelGate';
import { S01FirstRun } from '../screens/S01FirstRun';
import { S02Queue } from '../screens/S02Queue';
import { S03NewTicket } from '../screens/S03NewTicket';
import { S04Ticket } from '../screens/S04Ticket';
import { S05Note } from '../screens/S05Note';
import { S06Review } from '../screens/S06Review';
import { S08Compare } from '../screens/S08Compare';
import { S09Approve } from '../screens/S09Approve';
import { S10Paper } from '../screens/S10Paper';
import { S11Pickup } from '../screens/S11Pickup';
import { S12History } from '../screens/S12History';
import { S13Prices } from '../screens/S13Prices';
import { S14Ledger } from '../screens/S14Ledger';
import { S15Settings } from '../screens/S15Settings';
import { S16About } from '../screens/S16About';
import { S17WhatGoesUp } from '../screens/S17WhatGoesUp';
import { S18CustomerCopy } from '../screens/S18CustomerCopy';
import { S19Customers } from '../screens/S19Customers';
import { S20Choose } from '../screens/S20Choose';
import { More } from '../screens/More';
import { WhatGoesUp } from '../screens/S17WhatGoesUp';
import { swState } from './sw';

// eslint-disable-next-line @typescript-eslint/no-explicit-any
type Screen = (p: any) => preact.JSX.Element;
const ROUTES: [string, Screen][] = [
  ['/queue', S02Queue],
  ['/new', S03NewTicket],
  ['/t/:id/edit', S03NewTicket],
  ['/t/:id/choose', S20Choose],
  ['/t/:id', S04Ticket],
  ['/t/:id/note/:fid', S05Note],
  ['/t/:id/review/:fid', S06Review],
  ['/t/:id/compare', S08Compare],
  ['/t/:id/approve', S09Approve],
  ['/t/:id/v/:vid', S10Paper],
  ['/t/:id/copy', S18CustomerCopy],
  ['/t/:id/pickup', S11Pickup],
  ['/history', S12History],
  ['/prices', S13Prices],
  ['/ledger', S14Ledger],
  ['/settings', S15Settings],
  ['/about', S16About],
  ['/sent', S17WhatGoesUp],
  ['/customers', S19Customers],
  ['/model', S00ModelGate],
  ['/more', More],
  ['/bad-records', BadRecords],
];

export function Root() {
  const a = useApp();
  if (!a.repo.shop()) return <div class="shell"><main class="main"><S01FirstRun /></main></div>;
  const path = a.route.value === '/' ? '/queue' : a.route.value;
  let body: preact.JSX.Element | null = null;
  for (const [pattern, Screen] of ROUTES) {
    const p = match(pattern, path);
    if (p) { body = <Screen key={path} {...p} />; break; }
  }
  return (
    <div class="shell">
      <Nav path={path} />
      <main class="main">
        {a.repo.saveFailed() && <div class="band err no-print" role="alert"><p>{t('err.notSaved')}</p></div>}
        {swState.noShell.value && <div class="band no-print" role="status"><p>{t('err.offlineFirstVisit')}</p></div>}
        {swState.updateReady.value && (
          <div class="band no-print" role="status">
            <button type="button" class="btn" onClick={() => swState.apply()}>{t('update.afterSave')}</button>
          </div>
        )}
        {a.sync.value.kind === 'busy' && (
          <div class="band err no-print" role="alert" data-testid="sync-busy">
            <p>{t('err.serviceQuota')}</p>
            <button type="button" class="btn" onClick={() => a.go('/settings')}>{t('s15.backup')}</button>
          </div>
        )}
        {a.repo.storageFull() && (
          <div class="band err no-print" role="alert">
            <p>{t('err.storage')}</p>
            <button type="button" class="btn" onClick={() => a.go('/settings')}>{t('s15.backup')}</button>
          </div>
        )}
        {body ?? <S02Queue />}
      </main>
      {a.consent.value && (
        <WhatGoesUp text={a.consent.value.text} repair={a.consent.value.repair} fallback={a.consent.value.fallback} canRemember={a.consent.value.canRemember} onSend={(dontShow) => a.consent.value?.answer('send', dontShow)}
          onSkip={() => a.consent.value?.answer('not_now')} onDeviceOnly={() => a.consent.value?.answer('private')} />
      )}
    </div>
  );
}
