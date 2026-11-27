// R-45 (spec C): a 60 line job ticket prints with no missing line on an 80 mm roll, A6, A5 and Letter. Fills the shared
// page (shared/ticket-template/ticket.html) from shared/fixtures/ticket/long-60.json, prints it to PDF in headless
// Chromium at each paper size, reads the PDF text back (pypdf), and fails when any row number is missing or doubled, or
// when the page is wider than the paper. Android and iPhone print the same page. Headless, muted, one browser:
//   npm run paper:check
import { createRequire } from 'node:module';
import { mkdtempSync, readFileSync, rmSync } from 'node:fs';
import { join, resolve } from 'node:path';
import { tmpdir } from 'node:os';
import { spawnSync } from 'node:child_process';
import { fillTemplate } from '../../shared/logic/template.ts';

const web = resolve(import.meta.dirname, '..');
const shared = resolve(web, '..', 'shared');
const { chromium } = createRequire(resolve(web, 'package.json'))('playwright');
const tpl = readFileSync(join(shared, 'ticket-template', 'ticket.html'), 'utf8');
const data = JSON.parse(readFileSync(join(shared, 'fixtures', 'ticket', 'long-60.json'), 'utf8'));
const html = fillTemplate(tpl, data);
const ROWS = data.rows.length;

// Paper sizes in mm. The roll is printed in 297 mm lengths; a roll printer cuts where the page ends.
const PAPERS = [
  { name: '80 mm roll', w: 80, h: 297 },
  { name: 'A6', w: 105, h: 148 },
  { name: 'A5', w: 148, h: 210 },
  { name: 'Letter', w: 215.9, h: 279.4 },
];
const MARGIN = 5; // @page { margin: 5mm } in the page
const PX = 96 / 25.4;
const python = process.env.PYTHON ?? 'python';
const out = mkdtempSync(join(tmpdir(), 'paper-check-'));
const fails = [];
const browser = await chromium.launch({ headless: true, args: ['--mute-audio'] });
try {
  const page = await browser.newPage();
  for (const p of PAPERS) {
    await page.setViewportSize({ width: Math.floor((p.w - 2 * MARGIN) * PX), height: 800 });
    await page.emulateMedia({ media: 'print' });
    await page.setContent(html, { waitUntil: 'load' });
    const wide = await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth);
    if (wide > 1) fails.push(`${p.name}: the page is ${wide}px wider than the paper`);
    const file = join(out, `${p.name.replace(/\W+/g, '-')}.pdf`);
    await page.pdf({ path: file, width: `${p.w}mm`, height: `${p.h}mm`, printBackground: true });
    // A form feed between pages, so a row cut by a page break can be seen.
    const r = spawnSync(python, ['-I', '-c', 'import sys,pypdf; r=pypdf.PdfReader(sys.argv[1]); print(len(r.pages)); print(chr(12).join(pg.extract_text() for pg in r.pages))', file], { encoding: 'utf8', windowsHide: true });
    if (r.status !== 0) { fails.push(`${p.name}: pypdf failed: ${r.stderr.trim().split('\n').pop()}`); continue; }
    const [pages, ...rest] = r.stdout.split('\n');
    const sheets = rest.join('\n').split('\f').map((t) => t.replace(/\s+/g, ' '));
    const text = sheets.join(' ');
    // 28.7: each row is one block that a page break never cuts. So one page holds the row's number tag ("row 07") and,
    // in order just before it, every other word of the row (part, then amounts). Narrow cells wrap, and the PDF text
    // can put the mark's words between them, so other words may sit in between, up to WINDOW words back.
    const WINDOW = 24;
    const cutRows = [];
    data.rows.forEach((row, i) => {
      const words = [row.part, row.both ?? row.right, row.both ? '' : row.left].filter(Boolean).join(' ').split(/\s+/);
      const tag = words.splice(-2); // ["row", "07"]
      const whole = sheets.some((t) => {
        const tok = t.trim().split(' ');
        for (let j = 0; j < tok.length - 1; j++) {
          if (tok[j] !== tag[0] || tok[j + 1] !== tag[1]) continue;
          let k = words.length - 1;
          for (let x = j - 1; x >= Math.max(0, j - WINDOW) && k >= 0; x--) if (tok[x] === words[k]) k--;
          if (k < 0) return true;
        }
        return false;
      });
      if (!whole) cutRows.push(i + 1);
    });
    if (cutRows.length) fails.push(`${p.name}: rows not whole on one page (cut by a page break or a word split) ${cutRows.join(', ')}`);
    const missing = [];
    const doubled = [];
    for (let i = 1; i <= ROWS; i++) {
      const n = text.split(`row ${String(i).padStart(2, '0')}`).length - 1;
      if (n === 0) missing.push(i); else if (n > 1) doubled.push(i);
    }
    const code = data.version.trim().split(/\s+/).at(-1);
    for (const must of [data.number, code]) if (!text.includes(must)) fails.push(`${p.name}: "${must}" is not on the paper`);
    if (text.includes(data.versionId)) fails.push(`${p.name}: the internal version ID is on the paper`);
    if (missing.length) fails.push(`${p.name}: rows missing ${missing.join(', ')}`);
    if (doubled.length) fails.push(`${p.name}: rows doubled ${doubled.join(', ')}`);
    console.log(`${p.name}: ${pages.trim()} pages, ${ROWS - missing.length} of ${ROWS} rows, ${wide > 1 ? `${wide}px too wide` : 'fits the width'}`);
  }
} finally {
  await browser.close();
  rmSync(out, { recursive: true, force: true });
}
if (fails.length) { console.log(`ticket-paper-check: FAIL ${fails.join('; ')}`); process.exit(1); }
console.log(`ticket-paper-check: PASS (${ROWS} rows on ${PAPERS.length} paper sizes)`);
