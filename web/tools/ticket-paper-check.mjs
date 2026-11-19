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
    const r = spawnSync(python, ['-I', '-c', 'import sys,pypdf; r=pypdf.PdfReader(sys.argv[1]); print(len(r.pages)); print(chr(10).join(pg.extract_text() for pg in r.pages))', file], { encoding: 'utf8', windowsHide: true });
    if (r.status !== 0) { fails.push(`${p.name}: pypdf failed: ${r.stderr.trim().split('\n').pop()}`); continue; }
    const [pages, ...rest] = r.stdout.split('\n');
    const text = rest.join('\n').replace(/\s+/g, ' ');
    const missing = [];
    const doubled = [];
    for (let i = 1; i <= ROWS; i++) {
      const n = text.split(`row ${String(i).padStart(2, '0')}`).length - 1;
      if (n === 0) missing.push(i); else if (n > 1) doubled.push(i);
    }
    for (const must of [data.number, data.versionId]) if (!text.includes(must)) fails.push(`${p.name}: "${must}" is not on the paper`);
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
