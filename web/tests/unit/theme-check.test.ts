// The redesign is a theme swap (lead ruling e3d2975): no colour, px size or font number inside a screen or a
// part file. Colours, sizes, radii, spacing and type live in src/ui/theme.css and shared/rules/tokens.json.
import { describe, expect, it } from 'vitest';
import { readdirSync, readFileSync } from 'node:fs';
import { join } from 'node:path';

const ROOTS = ['src/screens', 'src/ui', 'src/app'];
const ALLOWED = new Set(['src/ui/tokens.ts', 'src/ui/theme.css']);
const RULES: [string, RegExp][] = [
  ['hex colour', /#[0-9a-fA-F]{3,8}\b(?![\w-])/],
  ['rgb or hsl colour', /\b(?:rgba?|hsla?)\(/],
  ['px size', /\d(?:\.\d+)?px\b/],
  ['raw style number', /style=\{\{[^}]*\b(?:fontSize|width|height|gap|padding|margin|minHeight|lineHeight|borderRadius)\s*:\s*['"]?\d/],
];

function files(dir: string): string[] {
  return readdirSync(dir, { withFileTypes: true }).flatMap((d) => (d.isDirectory() ? files(join(dir, d.name)) : [join(dir, d.name).split('\\').join('/')]));
}

export function offenders(): string[] {
  const out: string[] = [];
  for (const f of ROOTS.flatMap(files).filter((x) => /\.(tsx?|css)$/.test(x) && !ALLOWED.has(x))) {
    readFileSync(f, 'utf8').split('\n').forEach((line, i) => {
      if (/^\s*\/\//.test(line)) return;
      for (const [name, re] of RULES) if (re.test(line)) out.push(`${f}:${i + 1} ${name}`);
    });
  }
  return out;
}

describe('theme check', () => {
  it('catches a raw colour and a px size (control)', () => {
    const line = `<p style={{ color: '#C8281E', padding: '8px' }} />`;
    expect(RULES.some(([, re]) => re.test(line))).toBe(true);
  });
  it('no screen or part file holds a raw colour, px size or style number', () => {
    expect(offenders()).toEqual([]);
  });
});
