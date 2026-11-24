// S17. What goes up: the exact text that will leave the device, and its size, before it leaves.
// The route shows the read only form (the last thing sent). The sending form is the WhatGoesUp sheet.
import { useState } from 'preact/hooks';
import { useApp } from '../app/app';
import { t } from '../strings';
import { Sheet, TopBar } from '../ui/parts';
import { timeText } from '../ui/format';

export const bytesOf = (text: string) => new TextEncoder().encode(text).length;

function Body({ text, repair, fallback }: { text: string; repair?: string | undefined; fallback?: boolean | undefined }) {
  const n = bytesOf(text);
  return (
    <>
      <p>{t(fallback ? 's17.introFallback' : 's17.intro')}</p>
      <pre class="payload mono" tabIndex={0} data-testid="payload">{text}</pre>
      <p>{t('s17.size', { n })}</p>
      {repair && <>
        <p>{t('s17.repair')}</p>
        <pre class="payload mono" tabIndex={0} data-testid="payload-repair">{repair}</pre>
        <p class="help">{t('s17.repairFill')}</p>
      </>}
      <p class="soft">{t('s17.notSent')}</p>
      <p class="help">{t('s17.check')}</p>
      <p class="help">{t('s17.appText', { n: n + (repair ? bytesOf(repair) : 0) })}</p>
    </>
  );
}

/** The sending form: Send, Not this time, Device model only. Consent is bound to this exact text (16.A7). */
export function WhatGoesUp({ text, repair, fallback, canRemember, onSend, onSkip, onDeviceOnly }: { text: string; repair?: string | undefined; fallback?: boolean | undefined; canRemember?: boolean | undefined; onSend: (dontShow: boolean) => void; onSkip: () => void; onDeviceOnly: () => void }) {
  const [dontShow, setDontShow] = useState(false);
  return (
    <Sheet title={t('s17.title')} onClose={onSkip}>
      <Body text={text} repair={repair} fallback={fallback} />
      {canRemember && (
        <label class="row">
          <input type="checkbox" checked={dontShow} onChange={(e) => setDontShow((e.target as HTMLInputElement).checked)} />
          <span>{t('s17.dontShow')}</span>
        </label>
      )}
      <div class="row end">
        <button type="button" class="btn" onClick={onDeviceOnly}>{t('s0.deviceOnly')}</button>
        <button type="button" class="btn" onClick={onSkip}>{t('s17.notThisTime')}</button>
        <button type="button" class="btn main" onClick={() => onSend(dontShow)}>{t(fallback ? 's17.sendIfNeeded' : 's17.send')}</button>
      </div>
    </Sheet>
  );
}

export function S17WhatGoesUp() {
  const a = useApp();
  const last = a.lastPayload.value;
  return (
    <>
      <TopBar title={t('s17.title')} back="/settings" />
      <div class="page">
        {last ? <div class="card"><Body text={last.text} /><p class="soft">{t('s17.lastAt', { time: timeText(last.at) })}</p></div>
          : <p class="card">{t('s17.nothing')}</p>}
        <div class="row end"><button type="button" class="btn" onClick={() => a.back('/settings')}>{t('common.close')}</button></div>
      </div>
    </>
  );
}
