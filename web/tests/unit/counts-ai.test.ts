// Spec 4h usage counts on the model paths: read note, second reader, price list import, customer copy, get the model,
// a 429 from the cloud, and the What goes up preview (shown, Not this time, Device model only).
import { describe, expect, it, vi } from 'vitest';
import { expectCounted } from './helpers';
import type { FakeDeviceState, FakeStep } from '@kit/testing';

type Answer = 'send' | 'not_now' | 'private';


async function rig(o: { device?: FakeDeviceState; answer?: Answer } = {}) {
  const { createFakeBackend } = await import('@kit/testing');
  const { createMemoryStore } = await import('@kit/index');
  const { createRepo } = await import('../../src/data/repo');
  const { createWork } = await import('../../src/data/work');
  const { makeApp } = await import('../../src/app/app');
  const { startAi } = await import('../../src/ai/setup');
  localStorage.clear();
  const repo = await createRepo(createMemoryStore());
  const work = createWork(repo, { now: () => new Date('2026-11-17T16:00:00.000Z'), pickNumber: () => 3 });
  await work.startShop({ unit: 'cm', currency: 'USD' });
  const app = makeApp(repo, work, { online: true });
  const backend = createFakeBackend();
  backend.setDeviceState(o.device ?? 'unavailable');
  // A device that can get the model has Chrome's built in model API; the default has none.
  const languageModel = o.device === 'downloadable' ? backend.languageModel : undefined;
  const setup = startAi(app, { backend, source: { fetchAndActivate: async () => true, getString: (k: string) => (k === 'cloud_enabled' ? 'true' : undefined), hasFetched: () => true }, languageModel: languageModel as never });
  await vi.waitFor(() => expect(app.cloudAllowed.value).toBe(true));
  app.consent.subscribe((c) => c?.answer(o.answer ?? 'send'));
  return { app, work, repo, backend, hooks: setup.hooks };
}

const LINES = JSON.stringify({ lines: [{ part: 'waist', op: 'take_in', side: 'both', amount: 2, unit: 'cm', basis: 'unstated', quote: 'Take in waist 2 cm' }] });
const quota = (n: number): FakeStep[] => Array.from({ length: n }, () => ({ error: { status: 429, message: 'quota' } }));
const broken = (n: number): FakeStep[] => Array.from({ length: n }, () => ({ error: { status: 400, message: 'bad request' } }));
const busy = (n: number): FakeStep[] => Array.from({ length: n }, () => ({ error: { status: 503, message: 'busy' } }));

async function draft(r: Awaited<ReturnType<typeof rig>>, note = 'Take in waist 2 cm.') {
  const tk = await r.work.newTicket({ garment: 'trousers', label: '', dueDate: '2026-11-20', rush: false });
  const f = r.work.newFitting(tk, note);
  await r.work.saveFitting(tk, f);
  return { tk, f };
}

describe('Read note counts', () => {
  it('a good read counts start and end; the preview was shown', async () => {
    const r = await rig();
    r.backend.answer(/./, [{ text: LINES, source: 'cloud' }]);
    const { tk, f } = await draft(r);
    r.hooks.startRead(tk.id, f.id);
    await vi.waitFor(() => expectCounted(r.app, 'note_read_end'), { timeout: 3000 });
    expectCounted(r.app, 'note_read_start');
    expectCounted(r.app, 'preview_shown');
  });

  it('a failed read counts fail; a 429 that stays counts cloud_429', async () => {
    const r = await rig();
    r.backend.answer(/./, quota(8));
    const { tk, f } = await draft(r);
    r.hooks.startRead(tk.id, f.id);
    await vi.waitFor(() => expectCounted(r.app, 'note_read_fail'), { timeout: 3000 });
    expectCounted(r.app, 'note_read_start');
    expectCounted(r.app, 'cloud_429');
  });

  it('Not this time counts preview_refused; Device model only counts private_on', async () => {
    const no = await rig({ answer: 'not_now' });
    const a = await draft(no);
    no.hooks.startRead(a.tk.id, a.f.id);
    await vi.waitFor(() => expectCounted(no.app, 'preview_refused'), { timeout: 3000 });
    const pv = await rig({ answer: 'private' });
    const b = await draft(pv);
    pv.hooks.startRead(b.tk.id, b.f.id);
    await vi.waitFor(() => expectCounted(pv.app, 'private_on'), { timeout: 3000 });
    await vi.waitFor(() => expect(pv.repo.shop()!.deviceOnly).toBe(true));
  });
});

describe('Second reader counts', () => {
  async function confirmed(r: Awaited<ReturnType<typeof rig>>) {
    const { tk, f } = await draft(r);
    const c = f.review.clauses[0];
    const withLine = r.work.putLine(f, { part: 'waist', op: 'take_in', side: 'both', amount: 2, unit: 'cm', basis: 'unstated', quoteStart: c.start, quoteEnd: c.end });
    await r.work.saveFitting(tk, withLine);
    await r.work.confirm(tk, r.repo.fittings(tk.id)[0]);
    return { tk, fid: f.id };
  }

  it('a finished second reading counts start and end', async () => {
    const r = await rig();
    r.backend.answer(/./, [{ text: LINES, source: 'cloud' }]);
    const { tk, fid } = await confirmed(r);
    r.hooks.afterConfirm!(tk.id, fid);
    await vi.waitFor(() => expectCounted(r.app, 'second_read_end'), { timeout: 3000 });
    expectCounted(r.app, 'second_read_start');
  });

  it('a second reading that fails counts fail', async () => {
    const r = await rig();
    r.backend.answer(/./, broken(8));
    const { tk, fid } = await confirmed(r);
    r.hooks.afterConfirm!(tk.id, fid);
    await vi.waitFor(() => expectCounted(r.app, 'second_read_fail'), { timeout: 3000 });
    expectCounted(r.app, 'second_read_start');
    expectCounted(r.app, 'second_read_end', 0);
  });

  it('a second reading left waiting (server busy) counts neither end nor fail', async () => {
    const r = await rig();
    r.backend.answer(/./, busy(8));
    const { tk, fid } = await confirmed(r);
    r.hooks.afterConfirm!(tk.id, fid);
    await vi.waitFor(() => expectCounted(r.app, 'second_read_start'), { timeout: 3000 });
    await vi.waitFor(() => expect(r.backend.calls.length).toBeGreaterThan(0), { timeout: 3000 });
    await new Promise((ok) => setTimeout(ok, 300));
    expect(r.repo.fittings(tk.id)[0].secondReader.status).toBe('waiting');
    expectCounted(r.app, 'second_read_end', 0);
    expectCounted(r.app, 'second_read_fail', 0);
  });
});

describe('Price list import counts', () => {
  it('a read list counts start and end; a list that fails counts fail', async () => {
    const r = await rig();
    r.backend.answer('Hem trousers', [{ text: JSON.stringify({ rows: [{ label: 'Hem trousers', garment: 'trousers', part: 'leg_hem', op: 'shorten', price: 15, quote: 'Hem trousers $15' }] }), source: 'cloud' }]);
    await r.hooks.readPrices!('Hem trousers $15');
    expectCounted(r.app, 'prices_import_start');
    expectCounted(r.app, 'prices_import_end');
    r.backend.answer('Take in jacket', broken(8));
    await r.hooks.readPrices!('Take in jacket $20').catch(() => undefined);
    expectCounted(r.app, 'prices_import_start', 2);
    expectCounted(r.app, 'prices_import_fail');
  });
});

describe('Customer copy counts', () => {
  it('a checked copy counts start and end; a copy that fails counts fail', async () => {
    const r = await rig();
    r.backend.answer('1. Shorten the left leg hem by 1 cm.', [{ text: JSON.stringify({ sentences: ['Acortar el bajo izquierdo 1 cm.'] }), source: 'cloud' }]);
    const ok = await r.hooks.makeCopy!(['Shorten the left leg hem by 1 cm.'], 'es');
    expect(ok.status).toBe('ok');
    expectCounted(r.app, 'copy_start');
    expectCounted(r.app, 'copy_end');
    r.backend.answer('1. Shorten the left leg hem by 2 cm.', broken(8));
    await r.hooks.makeCopy!(['Shorten the left leg hem by 2 cm.'], 'es');
    expectCounted(r.app, 'copy_start', 2);
    expectCounted(r.app, 'copy_fail');
  });
});

describe('Get the model counts', () => {
  it('a download that finishes counts start and end', async () => {
    const r = await rig({ device: 'downloadable' });
    r.hooks.download!();
    await vi.waitFor(() => expectCounted(r.app, 'model_get_end'), { timeout: 3000 });
    expectCounted(r.app, 'model_get_start');
  });

  it('no model to get counts fail', async () => {
    const r = await rig({ device: 'unavailable' });
    r.hooks.download!();
    await vi.waitFor(() => expectCounted(r.app, 'model_get_fail'), { timeout: 3000 });
    expectCounted(r.app, 'model_get_start');
  });
});
