// The 47 labelled notes (spec 9g, 16.A14; g41 to g47 feed real wrong answers, decisions D9 and D10). A model answer (shared/fixtures/model-answers) goes through the real read,
// check, merge and pin code; the lines and the pins must equal the labels. This scores the code apart from any model.
import { describe, expect, it } from 'vitest';
import { readdirSync, readFileSync } from 'node:fs';
import { join } from 'node:path';
import { createKitConfig, createRouter, createMemoryStore, createManualSignal } from '@kit/index';
import { createFakeBackend } from '@kit/testing';
import { applyAnswer } from '@shared/logic/answer';
import { guard } from '../../src/data/schemas';
import { FEATURES, readNote, mergeRead } from '../../src/ai/read';
import { createRepo } from '../../src/data/repo';
import { createWork } from '../../src/data/work';

const DIR = join(__dirname, '..', '..', '..', 'shared', 'fixtures');
const ids = readdirSync(join(DIR, 'golden')).filter((f) => f.endsWith('.json')).map((f) => f.replace('.json', '')).sort();
const read = (d: string, id: string) => JSON.parse(readFileSync(join(DIR, d, `${id}.json`), 'utf8'));
const NOW = '2026-11-17T16:00:00.000Z';
const gate = { current: () => ({ kind: 'no_api' }), refresh: async () => ({ kind: 'no_api' }), get: async () => ({ kind: 'no_api' }), check: async () => ({ kind: 'no_api' }), subscribe: () => () => {} } as never;

async function run(id: string): Promise<string[]> {
  const gold = read('golden', id);
  const ans = read('model-answers', id);
  const backend = createFakeBackend();
  backend.setDeviceState('unavailable');
  const config = createKitConfig({
    defaults: { cloud_enabled: true, model_read_cloud: 'gemini-3.5-flash-lite' }, allowList: ['gemini-3.5-flash-lite'],
    source: { fetchAndActivate: async () => true, getString: () => undefined, hasFetched: () => true },
  });
  await config.fetch();
  const router = createRouter({ backend, config, gate, features: FEATURES, guard, signal: createManualSignal(true) });
  let k = 0;
  const repo = await createRepo(createMemoryStore());
  const work = createWork(repo, { now: () => new Date(NOW), pickNumber: () => (k++ * 7) % 31 });
  await work.startShop({ unit: 'cm', currency: 'USD' });
  const tk = await work.newTicket({ garment: gold.garment, label: '', dueDate: '2026-11-20', rush: false, ...(gold.customer ? { customer: { name: gold.customer } } : {}) });
  const bad: string[] = [];
  for (const [i, fit] of gold.fittings.entries()) {
    const where = `${id} fitting ${i + 1}`;
    let f = work.newFitting(repo.ticket(tk.id)!, fit.note);
    await work.saveFitting(repo.ticket(tk.id)!, f);
    backend.answer(f.noteText.slice(0, 40), [{ text: JSON.stringify({ lines: ans.fittings[i].lines }), source: 'cloud' }]);
    const earlier = work.stateLines(tk.id).map((l) => ({ part: l.part, op: l.op, side: l.side, ...(l.nm !== undefined ? { nm: l.nm } : {}) }));
    const r = await readNote(router, { note: f.noteText, clauses: f.review.clauses, garment: gold.garment, earlier, unit: repo.shop()!.unit, deviceReady: false, newId: () => `01JD${String(++k).padStart(22, '0')}` });
    f = mergeRead(repo.fittings(tk.id).find((x) => x.id === f.id)!, r, NOW);
    await work.saveFitting(repo.ticket(tk.id)!, f);
    f = repo.fittings(tk.id).find((x) => x.id === f.id)!;
    // Lines, field by field, in order.
    const want = fit.expect.lines;
    if (f.lines.length !== want.length) bad.push(`${where}: ${f.lines.length} lines, want ${want.length} (dropped ${JSON.stringify(r.dropped)})`);
    want.forEach((w: { part: string[]; op: string; side: string; unit: string; basis: string[]; amount?: number }, j: number) => {
      const l = f.lines[j];
      if (!l) return;
      const got = { part: l.part, op: l.op, side: l.side, unit: l.unit, basis: l.basis, amount: l.amount };
      if (!w.part.includes(l.part) || w.op !== l.op || w.side !== l.side || w.unit !== l.unit || !w.basis.includes(l.basis) || (w.amount ?? undefined) !== (l.amount ?? undefined)) {
        bad.push(`${where} line ${j + 1}: got ${JSON.stringify(got)} want ${JSON.stringify(w)}`);
      }
    });
    // Pins: every rule that fired on a line or the fitting, and R6 for a boxed sentence.
    const p = work.pins(repo.ticket(tk.id)!, f);
    const rules = new Set<string>([...Object.values(p.lines).flat().map((x) => x.rule), ...p.fitting.map((x) => x.rule)]);
    if (Object.keys(p.clauses).length) rules.add('R6');
    const got = [...rules].sort().join(',');
    const wantPins = [...fit.expect.pins].sort().join(',');
    if (got !== wantPins) bad.push(`${where} pins: got [${got}] want [${wantPins}]`);
    if (Object.keys(p.clauses).length !== fit.expect.boxed) bad.push(`${where} boxed: got ${Object.keys(p.clauses).length} want ${fit.expect.boxed}`);
    if (i < gold.fittings.length - 1) {
      // The tailor answers the labelled pins (R21 op chip, R27 extent and scope) before the next fitting.
      // Each labelled answer is tapped through the real answer code (applyAnswer), one chip at a time.
      for (const [lineId, pins] of Object.entries(p.lines)) {
        for (const pin of pins) {
          const said: string | undefined = fit.answers[pin.rule];
          if (!said) continue;
          const l = f.lines.find((x) => x.id === lineId)!;
          const taps = pin.rule === 'R10' ? ['asym_yes'] : pin.rule === 'R21' ? [`op:${l.op}`]
            : pin.rule === 'R27' ? ['extent:knee', /total/i.test(said) ? 'scope:total' : 'scope:each_side']
              : pin.rule === 'R19' ? [pin.answers.find((a) => a.startsWith('target:'))!] : [];
          for (const ans of taps) {
            const r = applyAnswer({ fitting: f, pin: { ...pin, lineId }, answer: ans, clauses: f.review.clauses, newId: () => `01JD${String(++k).padStart(22, '0')}` });
            f = r.fitting as typeof f;
          }
        }
      }
      await work.saveFitting(repo.ticket(tk.id)!, f);
      f = repo.fittings(tk.id).find((x) => x.id === f.id)!;
      if (!work.pins(repo.ticket(tk.id)!, f).canConfirm) { bad.push(`${where}: a red pin blocks the next fitting`); break; }
      await work.confirm(repo.ticket(tk.id)!, f);
    }
  }
  return bad;
}

describe('golden notes (spec 9g)', { timeout: 60_000 }, () => {
  it('there are 47, each with a model answer per fitting', () => {
    expect(ids).toHaveLength(47);
    for (const id of ids) expect(read('model-answers', id).fittings.length).toBe(read('golden', id).fittings.length);
  });
  it('g15 masks the customer name and the phone before anything else', async () => {
    const repo = await createRepo(createMemoryStore());
    const work = createWork(repo, { now: () => new Date(NOW), pickNumber: () => 1 });
    await work.startShop({ unit: 'cm', currency: 'USD' });
    const tk = await work.newTicket({ garment: 'trousers', label: '', dueDate: '2026-11-20', rush: false, customer: { name: 'Avery Stone' } });
    expect(work.newFitting(tk, read('golden', 'g15').fittings[0].note).noteText).toBe('Mrs [customer] [phone] take in waist 2 cm');
  });
  it('every labelled line and pin matches the code', async () => {
    const bad: string[] = [];
    for (const id of ids) bad.push(...(await run(id)));
    expect(bad).toEqual([]);
  });
});
