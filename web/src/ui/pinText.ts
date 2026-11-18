// The words of a pin and of each answer chip, filled from the pin's values (6f, shared/rules/pins.json).
import pins from '@shared/rules/pins.json';
import { t } from '../strings';
import ops from '@shared/rules/ops.json';
import { fill, whereOf } from '@shared/logic/sentences';
import { parseKey } from '@shared/logic/state';
import { parseNumbers } from '@shared/logic/units';
import type { Pin } from '@shared/logic/pins';
import type { Line } from '@shared/logic/types';

const P = pins.pins as Record<string, { colour: string; text: string; sameNumber?: string; answers: string[] }>;
const W = pins.answerWords as Record<string, string>;
const OPS = ops.ops as Record<string, { shown: string }>;
const vars = (p: Pin) => p.vars as Record<string, string | number>;

export function pinText(p: Pin): string {
  const row = P[p.rule];
  if (!row) return p.rule;
  if (p.rule === 'R5' && vars(p).same) return row.sameNumber ?? row.text;
  return fill(row.text, vars(p));
}

export function answerLabel(id: string, p: Pin, line?: Pick<Line, 'quote'>): string {
  const [head, arg] = id.includes(':') ? [id.slice(0, id.indexOf(':')), id.slice(id.indexOf(':') + 1)] : [id, ''];
  switch (head) {
    case 'num': return parseNumbers(line?.quote ?? '')[Number(arg)]?.text ?? arg;
    case 'place': return `${line?.quote ?? ''} (${Number(arg) + 1})`;
    case 'op': return OPS[arg]?.shown ?? arg;
    case 'target': { const k = parseKey(arg); return whereOf(k.part, k.side); }
    // R27 chips (spec line 3274): "Whole part", "From knee", "Other".
    case 'extent': return t(arg === 'whole' ? 'extent.whole' : arg === 'knee' ? 'extent.knee' : 'extent.other');
    case 'scope': return (pins.scopeWords as Record<string, string>)[arg === 'total' ? 'total_reduction' : arg] ?? arg;
    case 'drop_planned': return W.cancel_choice;
    case 'none_of_these': return W.cancel_none;
    case 'two_lines': return W.split_sides;
    case 'use_finished': return fill(W.use_finished, { amount: vars(p).finished ?? '' });
    case 'use_change': return fill(W.use_change, { amount: vars(p).change ?? '' });
    default: return fill(W[head] ?? head, vars(p));
  }
}
