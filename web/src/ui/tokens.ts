// The palette, from shared/rules/tokens.json. One file per platform; a swap is one value.
import tokens from '@shared/rules/tokens.json';

export type PaletteId = keyof typeof tokens.palettes;
export type Palette = (typeof tokens.palettes)[PaletteId];
export const PALETTES = tokens.palettes;
export const SHIPS = tokens.ships as PaletteId;
export const SPACE = tokens.space;
export const MOTION = tokens.motion;

const VARS: (keyof Palette)[] = ['paper', 'card', 'ink', 'inkSoft', 'main', 'mainPressed', 'onMain', 'red', 'onRed', 'blue', 'blueBg', 'leaf', 'leafBg', 'line', 'lineSoft', 'redBg'];

const DARK_PAIR: Partial<Record<PaletteId, PaletteId>> = { tape: 'tapeDark' };
const dark = () => typeof matchMedia === 'function' && matchMedia('(prefers-color-scheme: dark)').matches;

/** Writes the palette as CSS variables on the root element; a palette with a dark pair uses it when the phone is in dark mode. */
export function applyPalette(id: PaletteId = SHIPS, root: HTMLElement = document.documentElement): void {
  const shown = dark() ? DARK_PAIR[id] ?? id : id;
  root.style.colorScheme = shown === id ? 'light' : 'dark';
  if (typeof matchMedia === 'function' && !root.dataset.watching) {
    root.dataset.watching = '1';
    matchMedia('(prefers-color-scheme: dark)').addEventListener('change', () => applyPalette(id, root));
  }
  const p = PALETTES[shown];
  for (const k of VARS) root.style.setProperty(`--${k}`, String(p[k]));
  root.style.setProperty('--font-head', `'${p.fontHead}', serif`);
  root.style.setProperty('--font-head-weight', String(p.fontHeadWeight));
  root.style.setProperty('--corner', `${p.corner}px`);
  root.dataset.palette = shown;
  root.dataset.button = p.button;
}
