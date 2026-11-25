// S16. About: honest notes, in plain words.
import { useApp } from '../app/app';
import { t } from '../strings';
import { TopBar } from '../ui/parts';
import { USAGE_NAMES } from '../data/usage';

declare const __APP_VERSION__: string;
const version = typeof __APP_VERSION__ === 'string' ? __APP_VERSION__ : '0.1.0';

export function S16About() {
  useApp();
  const names = USAGE_NAMES;
  return (
    <>
      <TopBar title={t('s16.title')} back="/settings" />
      <div class="page">
        <section class="card">
          <h2>{t('app.name')}</h2>
          <p class="mono">{t('s16.version', { v: version })}</p>
          <p>{t('app.maker')}</p>
        </section>
        <section class="card">
          <p>{t('s16.model')}</p><p>{t('s16.code')}</p><p>{t('s16.you')}</p>
          <p>{t('s16.appCheck')}</p><p>{t('s16.data')}</p><p>{t('s16.terms')}</p>
        </section>
        <section class="card">
          <h2>{t('s16.usage')}</h2>
          {names.length ? <ul class="name-wrap" aria-label={t('s16.usage')}>
            {/* A long name breaks after an underscore first. */}
            {names.map((n) => <li key={n} class="mono">{n.split(/(?<=_)/).map((part, i) => <>{i > 0 && <wbr />}{part}</>)}</li>)}
          </ul> : null}
        </section>
        <section class="card">
          <h2>{t('s16.licences')}</h2>
          <p>{t('s16.noLicences')}</p>
        </section>
        <a class="btn" href="https://github.com/Midknight56/chalk-ticket" target="_blank" rel="noopener noreferrer">{t('s16.codeLink')}</a>
      </div>
    </>
  );
}
