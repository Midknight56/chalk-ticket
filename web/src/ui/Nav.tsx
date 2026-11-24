// Bottom bar on phones, left rail at 900 px and wider: Queue, Prices, More.
import { useEffect, useRef } from 'preact/hooks';
import { t } from '../strings';
import { Icon } from './Icon';

const TABS: [string, string, string[], string][] = [
  ['/queue', 'nav.queue', ['/queue', '/new', '/t/'], 'confirmation_number'],
  ['/prices', 'nav.prices', ['/prices'], 'sell'],
  ['/more', 'nav.more', ['/more', '/history', '/ledger', '/settings', '/about', '/sent', '/customers', '/model'], 'more_horiz'],
];

/**
 * R-44 (spec 4173): the bottom bar grows with the text size, so the room kept for it under the page (--nav-h) is its
 * measured height, not one line's. 0 while it is hidden (a text field in use) or a left rail (900 px and wider).
 */
function useNavHeight() {
  const ref = useRef<HTMLElement>(null);
  useEffect(() => {
    const el = ref.current;
    if (!el || typeof ResizeObserver === 'undefined') return;
    const root = document.documentElement;
    const set = () => {
      const fixed = getComputedStyle(el).position === 'fixed';
      root.style.setProperty('--nav-h', `${fixed ? el.getBoundingClientRect().height : 0}px`);
    };
    const ro = new ResizeObserver(set);
    ro.observe(el);
    set();
    return () => { ro.disconnect(); root.style.removeProperty('--nav-h'); };
  }, []);
  return ref;
}

export function Nav({ path }: { path: string }) {
  const ref = useNavHeight();
  return (
    <nav ref={ref} class="nav no-print" aria-label="Main">
      {TABS.map(([to, key, owns, icon]) => {
        const on = owns.some((o) => path.startsWith(o));
        return <a key={to} href={`#${to}`} aria-current={on ? 'page' : undefined}><Icon name={icon} fill={on} /><span>{t(key)}</span></a>;
      })}
    </nav>
  );
}
