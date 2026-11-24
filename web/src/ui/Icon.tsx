// A Material Symbols icon from the app's own table (icons.gen.ts, made by hybrid-kit tools/icons.mjs from
// shared/tables/icons.json). Never alone: a word sits beside it. Its size is set in theme.css.
import { ICONS } from './icons.gen';

const paths = ICONS as Record<string, string>;

export function Icon({ name, fill = false, class: cls }: { name: string; fill?: boolean; class?: string }) {
  const d = (fill && paths[`${name}-fill`]) || paths[name];
  if (!d) return null;
  return (
    <svg class={cls ? `icon ${cls}` : 'icon'} viewBox="0 -960 960 960" aria-hidden="true" focusable="false" data-icon={name}>
      <path d={d} fill="currentColor" />
    </svg>
  );
}
