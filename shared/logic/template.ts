// C12: fills shared/ticket-template/ticket.html, the same way on every platform (Android logic/TicketHtml.kt, iPhone next).
// {{name}} is escaped text. {{#name}}...{{/name}}: a list repeats the part once per item, any other value that is not
// empty shows the part once. {{^name}}...{{/name}} shows the part only when the value is empty. {{.}} is the list item.
// A name not found on the item is looked up outside it. Nothing else: no script, no raw HTML.

type Ctx = unknown;

const ESC: Record<string, string> = { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' };
const esc = (s: string) => s.replace(/[&<>"']/g, (c) => ESC[c]);

function lookup(stack: Ctx[], name: string): unknown {
  if (name === '.') return stack[stack.length - 1];
  for (let i = stack.length - 1; i >= 0; i--) {
    const c = stack[i];
    if (c && typeof c === 'object' && !Array.isArray(c) && name in (c as object)) return (c as Record<string, unknown>)[name];
  }
  return undefined;
}

const empty = (v: unknown) => v === undefined || v === null || v === false || v === '' || (Array.isArray(v) && v.length === 0);

/** The index just past the {{/name}} that closes a part opened before `from`, and where that tag starts. */
function close(tpl: string, name: string, from: number): { start: number; end: number } {
  let depth = 1;
  const re = /\{\{([#^/])\s*([\w.]+)\s*\}\}/g;
  re.lastIndex = from;
  for (let m = re.exec(tpl); m; m = re.exec(tpl)) {
    if (m[2] !== name) continue;
    if (m[1] === '/') { if (--depth === 0) return { start: m.index, end: m.index + m[0].length }; } else depth++;
  }
  throw new Error(`ticket template: {{${name}}} is not closed`);
}

function render(tpl: string, stack: Ctx[]): string {
  let out = '';
  let i = 0;
  const re = /\{\{([#^]?)\s*([\w.]+)\s*\}\}/g;
  for (let m = re.exec(tpl); m; m = re.exec(tpl)) {
    out += tpl.slice(i, m.index);
    const [whole, kind, name] = m;
    const v = lookup(stack, name);
    if (!kind) {
      out += empty(v) || typeof v === 'object' ? '' : esc(String(v));
      i = m.index + whole.length;
      continue;
    }
    const c = close(tpl, name, m.index + whole.length);
    const body = tpl.slice(m.index + whole.length, c.start);
    if (kind === '^') out += empty(v) ? render(body, stack) : '';
    else if (Array.isArray(v)) out += v.map((item) => render(body, [...stack, item])).join('');
    else if (!empty(v)) out += render(body, [...stack, v]);
    i = c.end;
    re.lastIndex = c.end;
  }
  return out + tpl.slice(i);
}

export function fillTemplate(tpl: string, data: Record<string, unknown>): string {
  return render(tpl, [data]);
}
