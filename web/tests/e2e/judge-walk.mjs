// Judge walk: docs/JUDGES.md "Test steps (web)" followed word for word on a deployed build, as a stranger would.
// Each step presses only the buttons the text names. When the screen needs something the text does not name, the
// walk does it so the next step can run, and the step FAILS with what was missing. Fresh headless profile through the
// kit's chrome_side (muted, never in front). Writes walk.json and one picture per step to OUT.
//   BASE=<url> OUT=<folder> node tests/e2e/judge-walk.mjs
import { mkdtempSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { chromium } from '@playwright/test';
import { holdIfGameUp } from '../../../tools/gates/_common.mjs';
import { startSideChrome } from '../../../tools/gates/chrome_side.mjs';
const { PHONE, measure, covered, noBuiltInModel } = await import('./phone-layout.mjs');
const MOBILE = process.env.PHONE === '1'; // phone size: 390 x 844, touch, phone browser name
const layoutAll = [];

holdIfGameUp('judge-walk');
const BASE = (process.env.BASE ?? 'https://chalk-ticket-mk--judges-tht4ihx7.web.app').replace(/\/$/, '');
const OUT = process.env.OUT ?? mkdtempSync(join(tmpdir(), 'chalk-walk-'));
const side = await startSideChrome({ profile: mkdtempSync(join(tmpdir(), 'chalk-walk-profile-')), port: 4177, width: 1280, height: 900, name: 'judge-walk' });
const rows = [];
const errors = [];
let page;
const t0 = Date.now();
const secs = () => ((Date.now() - t0) / 1000).toFixed(1);
let firstAnswer = null;

const role = (r, name) => page.getByRole(r, { name, exact: true });
const visible = async (loc, ms = 8000) => loc.first().waitFor({ state: 'visible', timeout: ms }).then(() => true).catch(() => false);
const press = async (name, ms = 8000) => {
  const b = page.getByRole('button', { name, exact: true }).first();
  if (!(await visible(b, ms))) return false;
  await b.click({ timeout: ms }).catch(() => undefined);
  return true;
};
const textShown = async (s, ms = 8000) => visible(page.getByText(s, { exact: false }), ms);

/** One step: [run] returns { happened, missing[] }; a step passes with nothing missing. */
async function step(n, says, run) {
  let happened = '';
  let missing = [];
  try { ({ happened, missing = [] } = await run()); } catch (e) { happened = `error: ${e.message.split('\n')[0]}`; missing.push('the step could not finish'); }
  const shot = `step-${String(n).replace(/\W/g, '_')}.png`;
  await page.screenshot({ path: join(OUT, shot), fullPage: true }).catch(() => undefined);
  const layout = MOBILE ? await measure(page).catch((e) => [`measure failed: ${e.message}`]) : [];
  // At both sizes: every enabled button on the screen must be the top element at its centre, or a stranger cannot press it.
  const cover = await covered(page).catch((e) => [`covered check failed: ${e.message.split('\n')[0]}`]);
  missing.push(...cover);
  layoutAll.push({ step: n, shot, layout, covered: cover, buttonsChecked: cover.checked ?? 0 });
  writeFileSync(join(OUT, 'layout.json'), JSON.stringify(layoutAll, null, 2));
  if (layout.length) console.log(`  layout step ${n}: ${layout.join(' | ')}`);
  rows.push({ step: n, says, happened, pass: missing.length === 0, missing, shot: join(OUT, shot), at: secs() });
  console.log(`${missing.length ? 'FAIL' : 'PASS'} step ${n} at ${secs()} s: ${happened}${missing.length ? ' | missing: ' + missing.join('; ') : ''}`);
}

/** The "What goes up" box the cloud read opens before it sends (S17); the text says to press [press]. */
async function answerBox(missing, press = 'Send') {
  const d = page.getByRole('dialog', { name: 'What goes up' });
  if (await visible(d, 6000)) {
    const b = role('button', press);
    if (await b.count()) await b.click(); else missing.push(`the What goes up box has no ${press} button`);
  } else missing.push('the text names a What goes up box, and none showed');
}
const readDone = () => Promise.race([
  page.getByTestId('line-card').first().waitFor({ timeout: 90000 }).then(() => 'lines'),
  page.getByTestId('read-error').waitFor({ timeout: 90000 }).then(() => 'error'),
]).catch(() => 'timeout');
const mainText = async () => (await page.locator('main').innerText()).replace(/\s+/g, ' ');

try {
  let browser;
  for (let i = 0; i < 20 && !browser; i++) { try { browser = await chromium.connectOverCDP(side.cdp); } catch { await new Promise((r) => setTimeout(r, 500)); } }
  const ctx = MOBILE ? await browser.newContext(PHONE) : browser.contexts()[0];
  if (MOBILE) await noBuiltInModel(ctx);
  page = MOBILE ? await ctx.newPage() : (ctx.pages()[0] ?? await ctx.newPage());
  page.on('console', (m) => { if (m.type() === 'error') errors.push(m.text().replace(/[0-9a-f]{8}-[0-9a-f-]{27}/gi, '<masked>').slice(0, 200)); });
  await page.goto(`${BASE}/`);

  await step(1, 'The first screen shows three cards. Press Skip, or Next to read them.', async () => {
    const ok = await press('Skip', 15000);
    return { happened: ok ? 'three cards; Skip pressed' : 'no Skip button', missing: ok ? [] : ['no Skip button'] };
  });
  await step(2, 'Under Your unit, press cm. Press Start.', async () => {
    const unit = await textShown('Your unit');
    const a = await press('cm');
    const b = await press('Start');
    const m = [];
    if (!unit) m.push('no "Your unit" heading');
    if (!a) m.push('no cm button');
    if (!b) m.push('no Start button');
    return { happened: `Your unit ${unit ? 'shown' : 'not shown'}; cm ${a}; Start ${b}`, missing: m };
  });
  await step(3, 'The Model screen says whether this computer can read notes by itself. Press Done. (Without the model: press Use the cloud for now.)', async () => {
    await page.waitForTimeout(1500);
    const said = (await mainText()).slice(0, 220);
    const done = await press('Done', 4000);
    const m = [];
    if (!done) {
      const cloud = await press('Use the cloud for now', 4000);
      if (!cloud) m.push('neither Done nor "Use the cloud for now" is on the screen');
    }
    return { happened: `screen said: "${said}"; ${done ? 'Done pressed' : 'Use the cloud for now pressed'}`, missing: m };
  });
  await step(4, 'On Queue, press New ticket. Pick Trousers. Press Save and write the note.', async () => {
    const m = [];
    if (!(await press('New ticket'))) m.push('no New ticket button');
    if (!(await press('Trousers'))) m.push('no Trousers button');
    if (!(await press('Save and write the note'))) m.push('no "Save and write the note" button');
    return { happened: m.length ? 'stopped' : 'note screen open', missing: m };
  });
  await step(5, 'Type: Take in waist 2 cm. Shorten left leg 1.5 cm, right leg 2 cm. Press Read note. A box called What goes up shows the exact words. Press Send.', async () => {
    const m = [];
    const box = page.getByRole('textbox').first();
    await box.fill('Take in waist 2 cm. Shorten left leg 1.5 cm, right leg 2 cm.');
    if (!(await press('Read note'))) m.push('no Read note button');
    await answerBox(m);
    const r = await readDone();
    if (r === 'lines' && firstAnswer === null) firstAnswer = secs();
    if (r !== 'lines') m.push(`the read ended in ${r}`);
    return { happened: `read: ${r} at ${secs()} s`, missing: m };
  });
  await step(6, 'Review lines shows each line beside its words and a chip (On this device, In the cloud or By hand). A blue pin "Left 1.5 cm, right 2 cm. On purpose?": press Yes. A red pin "Check what should be done.": press Shorten. Then press Confirm lines. The second reader asks in a What goes up box: press Send or Not this time. The ticket opens.', async () => {
    const m = [];
    const txt = await mainText();
    const chip = /On this device|In the cloud|By hand/.exec(txt)?.[0];
    if (!chip) m.push('no source chip on the lines');
    const blue = txt.includes('On purpose?');
    const red = txt.includes('Check what should be done.');
    if (!blue) m.push('no "On purpose?" pin');
    if (!red) m.push('no "Check what should be done." pin');
    if (blue && !(await press('Yes'))) m.push('no Yes on the blue pin');
    if (red && !(await press('Shorten'))) m.push('no Shorten on the red pin');
    const c = role('button', 'Confirm lines');
    await c.click({ timeout: 10000 }).catch(() => m.push('Confirm lines did not turn on'));
    await answerBox(m, 'Not this time');
    const ticket = await visible(role('button', 'Approve'), 8000);
    if (!ticket) m.push('the ticket did not open');
    return { happened: `chip ${chip ?? 'none'}; blue pin ${blue}; red pin ${red}; ticket ${ticket ? 'open' : 'not open'}`, missing: m };
  });
  await step(7, 'Press Approve. Choose Cut or Turn up, keep cloth. Hold Hold to approve. The Ticket opens. Press Print. Then press Back to return to the ticket.', async () => {
    const m = [];
    if (!(await press('Approve'))) m.push('no Approve button');
    const cut = role('button', 'Cut');
    const n = await cut.count();
    if (!n) m.push('no Cut choice');
    for (let i = 0; i < n; i++) await cut.nth(i).click();
    const hold = role('button', 'Hold to approve');
    if (await visible(hold)) { await hold.hover(); await page.mouse.down(); await page.waitForTimeout(1800); await page.mouse.up(); } else m.push('no Hold to approve');
    const print = await visible(role('button', 'Print'), 15000);
    if (!print) m.push('the ticket with Print did not open');
    else {
      const [popup] = await Promise.all([page.waitForEvent('popup', { timeout: 3000 }).catch(() => null), role('button', 'Print').first().click()]);
      await popup?.close().catch(() => undefined);
      if (!(await press('Back'))) m.push('no Back button');
    }
    return { happened: `Cut chips ${n}; ticket ${print ? 'opened, Print pressed, Back pressed' : 'not opened'}`, missing: m };
  });
  await step(8, 'On the ticket, press New fitting. Type Waist now 1 in total. Press Read note, then Send. Two pins: "Last time: 2 cm. Now: 1 in (2.54 cm)." and "Check what should be done.". Press Take in and Keep 1 in. Press Confirm lines, then Send or Not this time. On the ticket, press Compare.', async () => {
    const m = [];
    if (!(await press('New fitting'))) { m.push('no New fitting button'); return { happened: 'stopped', missing: m }; }
    await page.getByRole('textbox').first().fill('Waist now 1 in total.');
    if (!(await press('Read note'))) m.push('no Read note button');
    await answerBox(m);
    const r = await readDone();
    const txt = await mainText();
    const unit = txt.includes('Last time: 2 cm. Now: 1 in (2.54 cm).'); // word for word, as JUDGES.md quotes it
    const check = txt.includes('Check what should be done.');
    if (!unit) m.push('no unit change pin');
    if (!check) m.push('no "Check what should be done." pin');
    if (check && !(await press('Take in'))) m.push('no Take in on the pin');
    if (unit && !(await press('Keep 1 in'))) m.push('no Keep 1 in on the pin');
    await role('button', 'Confirm lines').click({ timeout: 10000 }).catch(() => m.push('Confirm lines did not turn on'));
    await answerBox(m, 'Not this time');
    const cmp = await press('Compare', 8000);
    if (!cmp) m.push('no Compare button on the ticket');
    const shows = cmp ? (await mainText()).slice(0, 200) : '';
    if (cmp && /Nothing to compare/.test(shows)) m.push('Compare says there is nothing to compare');
    return { happened: `read ${r}; unit pin ${unit}; check pin ${check}; Compare ${cmp}${cmp ? `: "${shows.slice(0, 120)}"` : ''}`, missing: m };
  });
  await step('More', 'More, Ledger: which side answered each call. More, Model. More, Settings, Delete my data: it asks twice, press Yes, then type DELETE.', async () => {
    const m = [];
    const go = async (where) => { await page.goto(`${BASE}/#/more`); return press(where, 5000) || visible(page.getByRole('link', { name: where }), 1000).then(async (v) => { if (v) await page.getByRole('link', { name: where }).first().click(); return v; }); };
    const ledger = await go('Ledger');
    const ltxt = ledger ? await mainText() : '';
    if (!ledger) m.push('no Ledger in More');
    else if (!/device|cloud/i.test(ltxt)) m.push('the ledger does not say which side answered');
    const model = await go('Model');
    if (!model) m.push('no Model in More');
    const settings = await go('Settings');
    if (!settings) m.push('no Settings in More');
    let del = false;
    if (settings) { del = await press('Delete my data', 5000) && await press('Yes', 4000) && await textShown('Type DELETE', 4000); }
    if (!del) m.push('Delete my data, Yes, did not ask to type DELETE');
    return { happened: `Ledger ${ledger}; Model ${model}; Settings ${settings}; delete asks DELETE ${del}`, missing: m };
  });
  await browser.close();
} catch (e) {
  console.log('WALK STOPPED', e.message.split('\n')[0]);
  process.exitCode = 1;
} finally {
  await side.stop();
}
const summary = { base: BASE, firstAnswerSeconds: firstAnswer, consoleErrors: errors.slice(0, 10), rows };
writeFileSync(join(OUT, 'walk.json'), JSON.stringify(summary, null, 2));
console.log(`first AI answer: ${firstAnswer ?? 'none'} s from opening the link; pictures and walk.json in ${OUT}`);
console.log(`console errors: ${errors.length}`);
