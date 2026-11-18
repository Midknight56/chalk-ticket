// Spec 5c "App Check refused": the read says the copy could not be checked (err.appCheck, as Android failureText),
// and a second reader refused by App Check stays saved (waiting) with no retry until the next app start.
import { describe, expect, it, vi } from 'vitest';
import { createKitConfig, createRouter, createManualSignal, createMemoryStore, HybridError } from '@kit/index';
import { createFakeBackend } from '@kit/testing';
import { guard } from '../../src/data/schemas';
import { FEATURES } from '../../src/ai/read';
import { createAiHooks, errorKey } from '../../src/ai/hooks';
import { createRepo } from '../../src/data/repo';
import { createWork } from '../../src/data/work';
import { makeApp } from '../../src/app/app';
import strings from '@shared/rules/strings.en.json';

let n = 0;
const newId = () => `01JE${String(++n).padStart(22, '0')}`;
const gate = { current: () => ({ kind: 'no_api' }), refresh: async () => ({ kind: 'no_api' }), get: async () => ({ kind: 'no_api' }), check: async () => ({ kind: 'no_api' }), subscribe: () => () => {} } as never;
const refused = { error: { status: 403, message: 'Firebase App Check token is invalid.' } };

async function confirmedWithRefusal() {
  const backend = createFakeBackend();
  backend.setDeviceState('unavailable');
  const config = createKitConfig({
    defaults: { cloud_enabled: true, model_read_cloud: 'gemini-3.5-flash-lite', model_second_reader: 'gemini-4-hydrogen' },
    allowList: ['gemini-3.5-flash-lite', 'gemini-4-hydrogen', 'gemini-3.8-flash'],
    source: { fetchAndActivate: async () => true, getString: () => undefined, hasFetched: () => true },
  });
  await config.fetch();
  const router = createRouter({ backend, config, gate, features: FEATURES, guard, signal: createManualSignal(true) });
  backend.answer('Take in waist', Array.from({ length: 8 }, () => refused));
  const repo = await createRepo(createMemoryStore());
  const work = createWork(repo, { now: () => new Date('2026-11-18T16:00:00.000Z'), pickNumber: () => 5 });
  await work.startShop({ unit: 'cm', currency: 'USD' });
  const tk = await work.newTicket({ garment: 'trousers', label: '', dueDate: '2026-11-24', rush: false });
  let f = work.newFitting(tk, 'Take in waist 2 cm.');
  const c0 = f.review.clauses[0]!;
  f = work.putLine(f, { part: 'waist', op: 'take_in', side: 'none', amount: 2, unit: 'cm', basis: 'unstated', quoteStart: c0.start, quoteEnd: c0.end - 1 });
  await work.saveFitting(tk, f);
  await work.confirm(repo.ticket(tk.id)!, repo.fittings(tk.id)[0]!);
  const app = makeApp(repo, work, { online: true });
  app.cloudAllowed.value = true;
  return { backend, router, repo, app, tid: tk.id, fid: repo.fittings(tk.id)[0]!.id };
}

describe('App Check refused (spec 5c)', () => {
  it('the read says this copy could not be checked', () => {
    expect(errorKey(new HybridError('app_check', 'x'))).toBe('err.appCheck');
    expect((strings as Record<string, string>)['err.appCheck']).toBe('This copy of the app could not be checked. Update the app.');
  });

  it('a second reader refused by App Check stays saved and is not tried again until the next start', async () => {
    const { backend, router, repo, app, tid, fid } = await confirmedWithRefusal();
    expect(backend.calls.length).toBe(0);
    // The app start pass runs the waiting second reader once.
    const hooks = createAiHooks(app, router, gate, { newId });
    await vi.waitFor(() => expect(backend.calls.length).toBeGreaterThan(0));
    await new Promise((r) => setTimeout(r, 50));
    const tried = backend.calls.length;
    expect(repo.fittings(tid).find((x) => x.id === fid)!.secondReader.status).toBe('waiting');
    // Signal drops and returns in the same run: no new call.
    app.online.value = false;
    app.online.value = true;
    hooks.afterConfirm!(tid, fid);
    await new Promise((r) => setTimeout(r, 50));
    expect(backend.calls.length).toBe(tried);
    // The next app start (new hooks) tries again.
    const next = createAiHooks(app, router, gate, { newId });
    await vi.waitFor(() => expect(backend.calls.length).toBeGreaterThan(tried));
    expect(next).toBeTruthy();
  });
});
