// The More tab: History, Ledger, Settings, the model screen and About.
import { useApp } from '../app/app';
import { t } from '../strings';
import { TopBar } from '../ui/parts';

const ITEMS: [string, string][] = [['/history', 's12.title'], ['/ledger', 's14.title'], ['/settings', 's15.title'], ['/model', 's0.title'], ['/customers', 's19.title'], ['/about', 's16.title']];

export function More() {
  const a = useApp();
  return (
    <>
      <TopBar title={t('more.title')} />
      <div class="page">
        {ITEMS.map(([to, key]) => <button key={to} type="button" class="btn" onClick={() => a.go(to)}>{t(key)}</button>)}
        <a class="btn" href="/privacy" target="_blank" rel="noopener">{t('more.privacy')}</a>
      </div>
    </>
  );
}
