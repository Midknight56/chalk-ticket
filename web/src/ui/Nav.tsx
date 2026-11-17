// Bottom bar on phones, left rail at 900 px and wider: Queue, Prices, More.
import { t } from '../strings';

const TABS: [string, string, string[]][] = [
  ['/queue', 'nav.queue', ['/queue', '/new', '/t/']],
  ['/prices', 'nav.prices', ['/prices']],
  ['/more', 'nav.more', ['/more', '/history', '/ledger', '/settings', '/about', '/sent', '/customers', '/model']],
];

export function Nav({ path }: { path: string }) {
  return (
    <nav class="nav no-print" aria-label="Main">
      {TABS.map(([to, key, owns]) => (
        <a key={to} href={`#${to}`} aria-current={owns.some((o) => path.startsWith(o)) ? 'page' : undefined}>{t(key)}</a>
      ))}
    </nav>
  );
}
