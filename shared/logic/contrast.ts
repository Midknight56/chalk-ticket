// WCAG contrast ratio between two colours (#RRGGBB). Used by the palette test (T-45).
function lum(hex: string): number {
  const c = [1, 3, 5].map((i) => parseInt(hex.slice(i, i + 2), 16) / 255)
    .map((v) => (v <= 0.04045 ? v / 12.92 : ((v + 0.055) / 1.055) ** 2.4));
  return 0.2126 * c[0] + 0.7152 * c[1] + 0.0722 * c[2];
}
export function contrast(a: string, b: string): number {
  const [x, y] = [lum(a), lum(b)].sort((p, q) => q - p);
  return (x + 0.05) / (y + 0.05);
}
/** Text on fill pairs every screen uses, as [text key, fill key]. */
export const PAIRS: [string, string][] = [
  ['ink', 'paper'], ['ink', 'card'], ['inkSoft', 'paper'], ['inkSoft', 'card'], ['onMain', 'main'],
  ['onMain', 'mainPressed'], ['onRed', 'red'], ['red', 'paper'], ['red', 'card'], ['blue', 'blueBg'],
  ['blue', 'paper'], ['leaf', 'leafBg'], ['leaf', 'paper'], ['ink', 'redBg'], ['red', 'redBg'],
];
