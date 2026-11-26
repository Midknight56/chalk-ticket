// S0. Model gate: can this browser read notes by itself, and get the model if it can.
import { useApp } from '../app/app';
import { t } from '../strings';
import { Switch, TopBar } from '../ui/parts';

export function S00ModelGate() {
  const a = useApp();
  const g = a.gate.value;
  const shop = a.repo.shop()!;
  const first = a.route.value.includes('first=1');
  // Before the settings are fetched the region is not known: the shop's own switch stays, and the words say why.
  const unknown = !a.cloudKnown.value && !a.cloudAllowed.value;
  const locked = !unknown && !a.cloudAllowed.value;
  const done = () => (first ? a.go('/queue', true) : a.back('/queue'));

  const checkFailed = g.kind === 'error' && g.reason === 'check_failed';
  let state: string;
  if (g.kind === 'ready') state = t('s0.ready');
  else if (g.kind === 'canDownload') state = t('s0.canDownload');
  else if (g.kind === 'downloading') state = g.pct === undefined ? t('s0.downloadingNoPct') : t('s0.downloading', { pct: g.pct });
  else if (g.kind === 'error') state = t(checkFailed ? 'gate.check_failed' : 's0.error');
  else if (!a.online.value) state = t('s0.noSignalMissing');
  else state = g.reason === 'hardware' ? t('s0.web.hardware') : t('s0.web.noModel');

  return (
    <>
      <TopBar title={t('s0.title')} />
      <div class="page">
        <div class="card">
          <h2 data-testid="gate-state" aria-live="polite">{state}</h2>
          {g.kind === 'downloading' && (
            g.pct === undefined
              ? <progress aria-label={t('s0.downloadingNoPct')} class="bar" />
              : <progress max={100} value={g.pct} aria-label={state} class="bar" />
          )}
          <h3>{t('s0.whatThisMeans')}</h3>
          <p>{t('s16.model')}</p>
          {g.kind === 'missing' && g.reason !== 'hardware' && <p class="soft link-wrap">{t('s0.web.nano4')}</p>}
        </div>
        <div class="row">
          {(g.kind === 'canDownload' || g.kind === 'error') && a.ai.value && (
            <button type="button" class="btn main" onClick={() => checkFailed ? a.ai.value?.refresh?.() : a.ai.value?.download()}>{g.kind === 'error' ? t('common.tryAgain') : t('s0.get')}</button>
          )}
          {g.kind !== 'ready' && !shop.deviceOnly && a.cloudAllowed.value && <button type="button" class="btn" onClick={done}>{t('s0.useCloud')}</button>}
        </div>
        <div class="card">
          <Switch label={t('s0.deviceOnly')} help={locked ? t('s15.cloudOffRegion') : unknown ? t('common.needsSignal') : t('s0.deviceOnlyExplain')} checked={shop.deviceOnly || locked} disabled={locked}
            onChange={(v) => { if (v) a.usage.count('private_on'); else a.usage.count('private_off'); void a.work.updateShop({ deviceOnly: v }); }} />
        </div>
        <div class="row end"><button type="button" class="btn main" onClick={done}>{t(checkFailed ? 'gate.type_it' : 'common.done')}</button></div>
      </div>
    </>
  );
}

export function ReadModelNotice({ missing = 'err.deviceMissing' }: { missing?: string }) {
  const a = useApp();
  const gate = a.gate.value;
  if (gate.kind === 'ready') return null;
  const checkFailed = gate.kind === 'error' && gate.reason === 'check_failed';
  const words = gate.kind === 'canDownload' ? t('s0.canDownload')
    : gate.kind === 'error' ? t(checkFailed ? 'gate.check_failed' : 's0.error')
      : gate.kind === 'downloading' ? gate.pct === undefined ? t('s0.downloadingNoPct') : t('s0.downloading', { pct: gate.pct })
        : t(missing);
  return <div class="stack" role="status">
    <p>{words}</p>
    {(gate.kind === 'canDownload' || gate.kind === 'error') && <button type="button" class="btn" onClick={() => {
      if (checkFailed && a.ai.value?.refresh) a.ai.value.refresh();
      else if (!checkFailed && a.ai.value) a.ai.value.download();
      else a.go('/model');
    }}>{t(gate.kind === 'error' ? 'common.tryAgain' : 's0.get')}</button>}
  </div>;
}
