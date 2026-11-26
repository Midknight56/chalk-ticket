// A line's name, the same on Review lines and Compare: "Shorten · leg hem · Left".
import ops from '@shared/rules/ops.json';
import parts from '@shared/rules/parts.json';
import { t } from '../strings';

const OPS = ops.ops as Record<string, { shown: string }>;
const PART = parts.parts as Record<string, { shown: string }>;

export const lineName = (l: { op: string; part: string; side: string }) =>
  `${OPS[l.op]?.shown ?? l.op} · ${PART[l.part]?.shown ?? l.part}${l.side !== 'none' ? ` · ${t(`side.${l.side}`)}` : ''}`;

/** A label that starts with a part's name starts with a capital. */
export const capital = (words: string) => words.charAt(0).toUpperCase() + words.slice(1);
