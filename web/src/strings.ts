// Every word on screen comes from shared/rules/strings.en.json, filled by code.
import S from '@shared/rules/strings.en.json';
import { fill } from '@shared/logic/sentences';

const strings = S as Record<string, string>;
export function t(key: string, vars: Record<string, string | number> = {}): string {
  const s = strings[key];
  if (s === undefined) throw new Error(`no string ${key}`);
  return fill(s, vars);
}
export const has = (key: string) => key in strings;
