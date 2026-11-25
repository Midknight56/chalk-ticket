// R-44 (spec 4173): on a 320 px wide phone, with the largest text and the keyboard open, every control can be reached.
// Every screen of layout.routes.json opens in headless Chromium at 320 x 568. The text is then made twice as big
// (Chrome on Android goes up to 200% text; the app sets its sizes in px, so each element's own size is doubled, as
// that setting does). A screen with a text field gets the keyboard: the field is focused and the screen is 308 px
// high (568 less a 260 px keyboard). Each control that shows is scrolled to, and must then sit inside the screen with
// nothing on top of it. The page must not scroll sideways.
//
// Also: words and headings stay whole, no text is cut, the text to be sent hides nothing to the side, a sheet's title
// keeps 12 px from the sheet's top, and a button that is off says why. Sheets the screen list does not open are added.
//
// Usage: node web/tests/e2e/reach-320.mjs [--only <route name>] [--no-build]
// Exit: 0 pass, 1 fail, 2 setup error, 3 not run (a game is up, or free memory under 8 GB).
// Headless and muted. Builds the test build, starts its own preview server on a free port, and stops it.
import { execSync } from 'node:child_process';
import { mkdirSync, readFileSync } from 'node:fs';
import { join, resolve } from 'node:path';
import { holdIfGameUp } from '../../../tools/gates/_common.mjs';
import { loadChromium, runStep, startServer, stopServer, waitForMemory, slug } from '../../../tools/gates/_browser.mjs';

const root = resolve(import.meta.dirname, '..', '..', '..');
const argv = process.argv.slice(2);
const only = argv.includes('--only') ? argv[argv.indexOf('--only') + 1] : null;
const W = 320, H = 568, KEYBOARD = 260, TEXT = 2;

/** Doubles each element's own text size, as Android's largest text does to px sizes. */
function bigText(scale) {
  const els = [...document.querySelectorAll('body *')];
  const sizes = els.map((el) => parseFloat(getComputedStyle(el).fontSize));
  els.forEach((el, i) => { if (sizes[i]) el.style.setProperty('font-size', `${sizes[i] * scale}px`, 'important'); });
}

/** Scrolls to each control that shows and returns a line for each one that cannot be reached. */
async function reach(page) {
  return page.evaluate(() => {
    const out = [];
    // A ticket number is one word: its letters must end inside its own box, never run off the paper's right edge.
    for (const el of document.querySelectorAll('.big-num')) {
      const range = document.createRange();
      range.selectNodeContents(el);
      const text = range.getBoundingClientRect();
      const box = el.getBoundingClientRect();
      if (box.width > 0 && text.right > box.right + 0.5) out.push(`ticket number runs past its box: "${(el.textContent ?? '').trim()}" ${Math.round(text.right)} of ${Math.round(box.right)}`);
    }
    const doc = document.documentElement;
    if (doc.scrollWidth > doc.clientWidth + 1) {
      // Names the deepest element that reaches past the screen, so the fix knows where to look.
      let widest = null;
      for (const el of document.querySelectorAll('body *')) {
        const r = el.getBoundingClientRect();
        if (r.right > doc.clientWidth + 1 && ![...el.children].some((c) => c.getBoundingClientRect().right > doc.clientWidth + 1)) { widest = el; break; }
      }
      const what = widest ? `${widest.tagName.toLowerCase()}${widest.className ? `.${String(widest.className).trim().split(/\s+/).join('.')}` : ''} "${(widest.textContent || '').trim().slice(0, 40)}"` : 'unknown';
      out.push(`page scrolls sideways: ${doc.scrollWidth} px wide on a ${doc.clientWidth} px screen, from ${what}`);
    }
    // Words stay whole (one of 14 or more characters, a model name or a link, may wrap), no heading splits a word, no text
    // is cut by the screen or by a box that hides what overflows it, the text to be sent hides nothing to the side, and a
    // sheet's title keeps 12 px from the sheet's top.
    {
      const width = doc.clientWidth;
      const walker = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT);
      for (let node = walker.nextNode(); node; node = walker.nextNode()) {
        const el = node.parentElement;
        if (!node.data.trim() || el.closest('textarea, option, select, script, style, [hidden], [inert], [aria-hidden=true], .sr-only, .print-only')) continue;
        const style = getComputedStyle(el);
        if (style.visibility === 'hidden' || !el.getClientRects().length || el.getBoundingClientRect().width <= 1) continue;
        const heading = el.closest('h1, h2, h3');
        for (const match of node.data.matchAll(/\S+/g)) {
          const range = document.createRange();
          range.setStart(node, match.index);
          range.setEnd(node, match.index + match[0].length);
          const rects = [...range.getClientRects()].filter((r) => r.width > 0);
          if (!rects.length) continue;
          if ((heading || match[0].length < 14) && new Set(rects.map((r) => Math.round(r.top))).size > 1) out.push(`split ${heading ? 'heading' : 'word'} "${match[0]}"`);
          for (let box = el; box; box = box.parentElement) {
            const cs = getComputedStyle(box);
            if (cs.overflowX === 'auto' || cs.overflowX === 'scroll') break;
            const clips = cs.overflowX === 'hidden' || cs.overflowX === 'clip';
            const edge = box === document.body || box === doc ? { left: 0, right: width } : clips ? box.getBoundingClientRect() : null;
            if (edge && rects.some((r) => r.right > edge.right + 1 || r.left < edge.left - 1)) { out.push(`cut text "${match[0]}"`); break; }
          }
        }
      }
      for (const box of document.querySelectorAll('.payload')) {
        if (box.closest('[inert]') || !box.getClientRects().length) continue;
        if (box.scrollWidth > box.clientWidth + 1) out.push(`the text to be sent hides ${box.scrollWidth - box.clientWidth} px to the side`);
        if (box.scrollHeight > box.clientHeight + 1) out.push(`the text to be sent shows ${box.clientHeight} of its ${box.scrollHeight} px: the box is squashed or scrolls inside the sheet`);
      }
      const sheet = [...document.querySelectorAll('[role=dialog]')].at(-1);
      const title = sheet?.querySelector('h2');
      if (sheet && title) {
        const body = sheet.querySelector('.sheet-body') ?? sheet;
        body.scrollTop = 0;
        const gap = title.getBoundingClientRect().top - sheet.getBoundingClientRect().top;
        if (gap < 11.5) out.push(`the sheet title sits ${Math.round(gap)} px under the sheet's top`);
      }
    }
    // A button that is off says why: its aria-describedby names words that show (a loading button is marked aria-busy).
    for (const b of (([...document.querySelectorAll('[role=dialog]')].at(-1)) ?? document).querySelectorAll('button:disabled')) {
      if (b.closest('[inert]') || !b.getClientRects().length || b.getAttribute('aria-busy') === 'true') continue;
      const why = (b.getAttribute('aria-describedby') ?? '').split(' ').map((id) => id && document.getElementById(id)).filter(Boolean)
        .some((el) => el.textContent.trim() && el.getClientRects().length && el.getBoundingClientRect().width > 1);
      if (!why) out.push(`off with no reason: "${b.textContent.trim()}"`);
    }
    // An input's hint shows whole inside its box: on one line in a one line box, within the box's height in a note box.
    {
      const probe = document.createElement('div');
      probe.setAttribute('aria-hidden', 'true');
      document.body.appendChild(probe);
      for (const el of document.querySelectorAll('input[placeholder], textarea[placeholder]')) {
        if (el.closest('[inert], [hidden]') || !el.getClientRects().length || el.value || !el.placeholder.trim()) continue;
        const cs = getComputedStyle(el);
        const hint = getComputedStyle(el, '::placeholder');
        const room = el.clientWidth - parseFloat(cs.paddingLeft) - parseFloat(cs.paddingRight);
        const note = el.tagName === 'TEXTAREA';
        probe.style.cssText = `position:absolute;left:0;top:0;visibility:hidden;font-family:${hint.fontFamily};font-size:${hint.fontSize};font-weight:${hint.fontWeight};letter-spacing:${hint.letterSpacing};line-height:${hint.lineHeight};` + (note ? `width:${room}px;white-space:pre-wrap;overflow-wrap:break-word;` : 'width:max-content;white-space:pre;');
        probe.textContent = el.placeholder;
        const box = probe.getBoundingClientRect();
        const high = el.clientHeight - parseFloat(cs.paddingTop) - parseFloat(cs.paddingBottom);
        if (!note && box.width > room + 1) out.push(`the hint "${el.placeholder.slice(0, 40)}" is cut: ${Math.round(box.width)} px in ${Math.round(room)}`);
        if (note && box.height > high + 1) out.push(`the hint "${el.placeholder.slice(0, 40)}" is cut: ${Math.round(box.height)} px high in ${Math.round(high)}`);
      }
      probe.remove();
    }
    // No row hides a control off to its side: a row of chips or buttons wraps, so each is seen without a sideways drag
    // that nothing on the screen asks for.
    for (const row of document.querySelectorAll('body *')) {
      if (row.closest('[inert], [hidden], .payload, .table-wrap') || !row.getClientRects().length) continue;
      if (!['auto', 'scroll'].includes(getComputedStyle(row).overflowX) || row.scrollWidth <= row.clientWidth + 1) continue;
      const box = row.getBoundingClientRect();
      const hidden = [...row.querySelectorAll('button, a[href], input, select, [role=button], [role=tab]')]
        .filter((c) => { const r = c.getBoundingClientRect(); return r.width > 0 && (r.right > box.right + 1 || r.left < box.left - 1); });
      if (hidden.length) out.push(`off to the side of its row: ${hidden.map((c) => `"${c.textContent.trim().slice(0, 24)}"`).join(', ')}`);
    }
    const sel = 'button, a[href], input:not([type=hidden]), textarea, select, [role=button], [role=switch], [role=tab], summary';
    // With a sheet open, only the sheet is in use: the page behind it is not.
    const dialogs = [...document.querySelectorAll('[role=dialog], [role=alertdialog]')];
    const scope = dialogs.at(-1) ?? document;
    const name = (el) => (el.getAttribute('aria-label') || el.textContent || el.getAttribute('placeholder') || el.tagName).trim().replace(/\s+/g, ' ').slice(0, 50);
    for (const el of scope.querySelectorAll(sel)) {
      if (el.disabled || el.closest('[inert], [aria-hidden=true], .print-only')) continue;
      const cs = getComputedStyle(el);
      if (cs.display === 'none' || cs.visibility === 'hidden' || !el.getClientRects().length) continue;
      if (el.closest('details:not([open])') && el.tagName !== 'SUMMARY') continue;
      el.scrollIntoView({ block: 'center', inline: 'center' });
      const r = el.getBoundingClientRect();
      const vw = window.visualViewport?.width ?? innerWidth, vh = window.visualViewport?.height ?? innerHeight;
      if (r.width < 1 || r.height < 1) continue;
      if (r.left < -0.5 || r.right > vw + 0.5) { out.push(`past the side: "${name(el)}" ${Math.round(r.left)} to ${Math.round(r.right)} of ${Math.round(vw)}`); continue; }
      if (r.top < -0.5 || r.bottom > vh + 0.5) {
        // Taller than the screen: reachable when some of it shows and can be pressed.
        if (r.height <= vh) { out.push(`out of reach: "${name(el)}" ${Math.round(r.top)} to ${Math.round(r.bottom)} of ${Math.round(vh)}`); continue; }
      }
      const x = Math.min(Math.max(r.left + r.width / 2, 1), vw - 1);
      const y = Math.min(Math.max(r.top + Math.min(r.height, vh) / 2, 1), vh - 1);
      const hit = document.elementFromPoint(x, y);
      if (!hit || !(el === hit || el.contains(hit) || hit.contains(el) || (el.labels && [...el.labels].some((l) => l.contains(hit))))) {
        out.push(`covered: "${name(el)}" under ${hit ? `${hit.tagName.toLowerCase()}${hit.className ? `.${String(hit.className).split(' ')[0]}` : ''} "${name(hit)}"` : 'nothing'}`);
      }
    }
    return out;
  });
}

/** Sheets the screen list (layout.routes.json) does not open: each is reached by real taps from a seeded screen. */
const seeded = (screen, ...clicks) => ({
  path: '/',
  steps: [{ eval: screen }, ...clicks.flatMap((c) => (c.startsWith('wait:') ? [{ waitFor: c.slice(5) }] : [{ click: c }]))],
});
const button = (name) => `role=button[name="${name}"] >> nth=0`;
/** The first customer renamed to one long word, then [clicks]: a sheet title made of the user's own words. */
const renamed = (...clicks) => {
  const r = seeded("window.__chalkSeed('customers')", button('Edit'), 'wait:[role=dialog] input');
  r.steps.push({ fill: ['[role=dialog] input >> nth=0', 'Aacounterrevolutionaries'] }, { click: '[role=dialog] >> role=button[name="Save"]' }, { wait: 500 });
  r.steps.push(...clicks.map((c) => (c.startsWith('wait:') ? { waitFor: c.slice(5) } : { click: c })));
  return r;
};
const EXTRA_SHEETS = [
  { name: 'sheet: ticket customer', ...seeded("window.__chalkSeed('ticket')", 'wait:[data-testid=garment-map]', button('More actions'), button('Customer'), 'wait:[role=dialog] input') },
  { name: 'sheet: cancel ticket ask', ...seeded("window.__chalkSeed('ticket')", 'wait:[data-testid=garment-map]', button('More actions'), button('Cancel ticket'), 'wait:[role=dialog]') },
  { name: 'sheet: remove all customers ask', ...seeded("window.__chalkSeed('customers')", button('Remove all'), 'wait:[role=dialog]') },
  { name: 'sheet: remove a customer ask', ...seeded("window.__chalkSeed('customers')", button('Remove'), 'wait:[role=dialog]') },
  { name: 'sheet: what goes up, a long link', path: '/', steps: [{ eval: "window.__chalkSeed('', { empty: true, path: '/prices' })" }, { click: button('Paste your price list') }, { fill: ['[role=dialog] textarea', 'Hem 18.00 see https://example.test/price-lists/alterations-and-repairs-2026-winter-edition/a1b2c3d4e5f6a1b2c3d4e5f6'] }, { click: button('Read the list') }, { waitFor: '[data-testid=payload]' }] },
  { name: 'sheet: a long customer name', ...renamed(button('Edit'), 'wait:[role=dialog] input') },
  { name: 'sheet: remove a long customer name', ...renamed(button('Remove'), 'wait:[role=dialog]') },
  { name: 'sheet: older shops', ...seeded("window.__chalkSeed('settings')", button('Older shops'), 'wait:[role=dialog]') },
];

async function main() {
  holdIfGameUp('reach_320');
  if (process.exitCode) return;
  const notRun = await waitForMemory('reach_320', 8, 10);
  if (notRun) { console.log(notRun); process.exitCode = 3; return; }
  const cfg = JSON.parse(readFileSync(join(root, 'layout.routes.json'), 'utf8'));
  const routes = [...cfg.routes, ...EXTRA_SHEETS].filter((r) => !only || r.name === only);
  const { chromium, error } = loadChromium(join(root, 'web'));
  if (error) { console.log(`reach_320: SETUP ERROR: ${error}`); process.exitCode = 2; return; }
  if (!argv.includes('--no-build')) execSync('npm --prefix web run build:test', { cwd: root, stdio: 'ignore', windowsHide: true });
  const outDir = join(root, 'web', 'test-results', 'reach-320');
  mkdirSync(outDir, { recursive: true });
  const server = await startServer('npm --prefix web run preview:test -- --port {port} --strictPort', 'http://127.0.0.1:{port}', root);
  const browser = await chromium.launch({ headless: true, args: ['--mute-audio'] });
  const fails = [];
  try {
    for (const route of routes) {
      const ctx = await browser.newContext({ viewport: { width: W, height: H }, deviceScaleFactor: 2, isMobile: true, hasTouch: true });
      const page = await ctx.newPage();
      try {
        await page.goto(server.url + route.path);
        await page.waitForSelector(route.waitFor ?? cfg.waitFor ?? 'main', { timeout: 15_000 });
        for (const step of route.steps ?? []) await runStep(page, step);
        await page.waitForTimeout(route.settleMs ?? cfg.settleMs ?? 300);
        // A sheet opens at its title, at normal size: a focus on a button far down would scroll the words away unread.
        const past = await page.evaluate(() => {
          const sheet = [...document.querySelectorAll('[role=dialog]')].at(-1);
          const title = sheet?.querySelector('h2');
          return sheet && title ? Math.round(Math.max(sheet.getBoundingClientRect().top, 0) - title.getBoundingClientRect().top) : 0;
        });
        if (past > 1) fails.push(`${route.name}: the sheet opens ${past} px past its title`);
        await page.evaluate(bigText, TEXT);
        const inSheet = (await page.$('[role=dialog], [role=alertdialog]')) ? '[role=dialog] ' : '';
        const field = await page.$(inSheet ? `${inSheet}textarea, ${inSheet}input:not([type=checkbox]):not([type=radio]):not([type=hidden]):not([type=file])` : 'textarea:not([disabled]), input[type=text]:not([disabled]), input[type=search], input[type=tel], input[type=email], input[type=number]:not([disabled]), input:not([type]):not([disabled])');
        let keyboard = false;
        if (field && await field.isVisible()) {
          await field.focus();
          await page.setViewportSize({ width: W, height: H - KEYBOARD });
          keyboard = true;
        }
        await page.waitForTimeout(150);
        const lines = await reach(page);
        if (lines.length) {
          await page.screenshot({ path: join(outDir, `${slug(route.name)}.png`) });
          for (const l of lines) fails.push(`${route.name}${keyboard ? ' (keyboard open)' : ''}: ${l}`);
        }
      } catch (e) {
        fails.push(`${route.name}: could not open: ${String(e.message).split('\n')[0]}`);
      } finally {
        await ctx.close();
      }
    }
  } finally {
    await browser.close();
    stopServer(server);
  }
  if (fails.length) {
    console.log(`reach_320: FAIL (${fails.length})`);
    for (const f of fails) console.log(`  ${f}`);
    console.log(`  pictures: ${outDir}`);
    process.exitCode = 1;
  } else console.log(`reach_320: PASS (${routes.length} screens at 320 px, text 200%, keyboard open where there is a field)`);
}

main().catch((e) => { console.log(`reach_320: SETUP ERROR: ${e.message}`); process.exitCode = 2; });
