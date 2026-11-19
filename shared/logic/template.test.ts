// C12: the one job ticket page (shared/ticket-template/ticket.html) is filled the same way on web, Android and iPhone:
// {{name}} (escaped), {{#name}}...{{/name}} (a list repeats, a value shows once), {{^name}}...{{/name}} (only when empty),
// {{.}} (the list item). The golden is the exact page every platform must make from the same data.
import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { describe, expect, it } from 'vitest';
import { fillTemplate } from './template';

const shared = resolve(__dirname, '..');

describe('C12 ticket template fill', () => {
  it('fills a name and escapes it', () => {
    expect(fillTemplate('<p>{{a}}</p>', { a: `Navy <suit> & "co" 'x'` })).toBe('<p>Navy &lt;suit&gt; &amp; &quot;co&quot; &#39;x&#39;</p>');
  });
  it('a missing name is empty', () => {
    expect(fillTemplate('[{{nope}}]', {})).toBe('[]');
  });
  it('a list repeats with each item; {{.}} is the item', () => {
    expect(fillTemplate('{{#xs}}<{{.}}>{{/xs}}', { xs: ['a', 'b'] })).toBe('<a><b>');
    expect(fillTemplate('{{#rows}}[{{k}}]{{/rows}}', { rows: [{ k: 1 }, { k: 2 }] })).toBe('[1][2]');
  });
  it('a value shows its part once; empty, false, an empty list or a missing name show nothing', () => {
    expect(fillTemplate('{{#a}}yes {{a}}{{/a}}', { a: 'x' })).toBe('yes x');
    for (const a of ['', false, [], undefined, null]) expect(fillTemplate('{{#a}}yes{{/a}}', { a })).toBe('');
  });
  it('an inverted part shows only when empty', () => {
    expect(fillTemplate('{{^a}}none{{/a}}', { a: '' })).toBe('none');
    expect(fillTemplate('{{^a}}none{{/a}}', { a: 'x' })).toBe('');
  });
  it('inside a list a name not on the item comes from outside', () => {
    expect(fillTemplate('{{#rows}}{{k}}{{unit}} {{/rows}}', { unit: 'cm', rows: [{ k: 1 }, { k: 2 }] })).toBe('1cm 2cm ');
  });
  it('a part inside a part of another name works', () => {
    expect(fillTemplate('{{#t}}<h>{{t}}</h>{{#xs}}-{{.}}{{/xs}}{{/t}}', { t: 'Notes', xs: ['a', 'b'] })).toBe('<h>Notes</h>-a-b');
  });
  it('the job ticket filled from the golden data is the golden page', () => {
    const tpl = readFileSync(resolve(shared, 'ticket-template/ticket.html'), 'utf8');
    const data = JSON.parse(readFileSync(resolve(shared, 'fixtures/ticket/data.json'), 'utf8'));
    const want = readFileSync(resolve(shared, 'fixtures/ticket/filled.html'), 'utf8');
    expect(fillTemplate(tpl, data)).toBe(want);
  });
  it('R-45: 60 lines fill 60 rows, each line once', () => {
    const tpl = readFileSync(resolve(shared, 'ticket-template/ticket.html'), 'utf8');
    const data = JSON.parse(readFileSync(resolve(shared, 'fixtures/ticket/long-60.json'), 'utf8'));
    const html = fillTemplate(tpl, data);
    expect(html.match(/<div class="row"><span class="c part">/g)?.length).toBe(60);
    for (let i = 1; i <= 60; i++) expect(html.split(`row ${String(i).padStart(2, '0')}<`).length - 1, `row ${i}`).toBe(1);
  });
  it('28.7: each line of work is one block that a page break never cuts, not a table row', () => {
    const tpl = readFileSync(resolve(shared, 'ticket-template/ticket.html'), 'utf8');
    expect(tpl).not.toMatch(/<(table|tr|td|th)\b/);
    const rule = tpl.match(/\n\.row \{([^}]*)\}/)?.[1] ?? '';
    expect(rule).toMatch(/break-inside: avoid;/);
    expect(rule).toMatch(/page-break-inside: avoid;/);
    expect(tpl).toMatch(/\{\{#rows\}\}<div class="row">.*<\/div>\n\{\{\/rows\}\}/);
  });
});
