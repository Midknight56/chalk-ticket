// A select draws the kit's down arrow in place of the browser's, on every screen.
import { readFileSync } from 'node:fs';
import { expect, it } from 'vitest';
import { Select } from '../../src/ui/parts';

type Node = { type: unknown; props: Record<string, unknown> & { children?: unknown } };
const css = readFileSync('src/ui/theme.css', 'utf8');
const rule = (sel: string) => css.split('\n').find((l) => l.startsWith(sel + ' {')) ?? '';

it('the Select wraps a select with the down arrow after it', () => {
  const wrap = Select({ id: 'x', children: 'a' }) as unknown as Node;
  expect(wrap.props.class).toBe('select-wrap');
  const [select, icon] = wrap.props.children as Node[];
  expect(select.type).toBe('select');
  expect(select.props.id).toBe('x');
  expect((icon.props as { name: string }).name).toBe('keyboard_arrow_down');
});

it('the browser arrow is off and the kit arrow sits inside the right edge, not in the way of a tap', () => {
  expect(rule('.select-wrap > select')).toMatch(/appearance:\s*none/);
  expect(rule('.select-wrap > .icon')).toMatch(/position:\s*absolute/);
  expect(rule('.select-wrap > .icon')).toMatch(/pointer-events:\s*none/);
});
