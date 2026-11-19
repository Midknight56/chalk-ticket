// R-32 (spec 4161): a long customer copy that loses signal midway keeps its checked batches, and the next try goes on
// from the first batch not done. Ready or a failure forgets them, and a changed sheet starts again. The Android twin
// is CopyResumeTest (60 fixed lines, the signal goes after batch 3).
import { describe, expect, it } from 'vitest';
import { createKitConfig, createRouter, createManualSignal } from '@kit/index';
import { createFakeBackend } from '@kit/testing';
import { guard } from '../../src/data/schemas';
import { COPY_FEATURES, createCopyMemory, makeCopy } from '../../src/ai/copy';

const EN = Array.from({ length: 60 }, (_, i) => `Shorten the hem by ${i + 1} cm.`);
const es = (s: string) => s.replace('Shorten the hem by', 'Acortar el bajo');

async function rig() {
  const backend = createFakeBackend();
  backend.setDeviceState('unavailable');
  for (let b = 0; b < 10; b++) {
    const batch = EN.slice(b * 6, b * 6 + 6);
    backend.answer(`1. ${batch[0]}\n`, Array.from({ length: 4 }, () => ({ text: JSON.stringify({ sentences: batch.map(es) }), source: 'cloud' as const })));
  }
  const config = createKitConfig({
    defaults: { cloud_enabled: true, model_copy: 'gemini-3.5-flash-lite' }, allowList: ['gemini-3.5-flash-lite'],
    source: { fetchAndActivate: async () => true, getString: () => undefined, hasFetched: () => true },
  });
  await config.fetch();
  let cutAfter = Infinity;
  const base = createManualSignal(true);
  const signal = { ...base, online: () => backend.calls.length < cutAfter };
  backend.useSignal(signal as never);
  const gate = { current: () => ({ kind: 'unavailable' }), refresh: async () => ({ kind: 'unavailable' }), get: async () => ({ kind: 'unavailable' }), check: async () => ({ kind: 'unavailable' }), subscribe: () => () => {} } as never;
  const router = createRouter({ backend, config, gate, features: COPY_FEATURES, guard, signal: signal as never });
  return { backend, router, cut: (n: number) => { cutAfter = n; } };
}
const firsts = (calls: { prompt: string }[]) => calls.map((c) => Number(/1\. Shorten the hem by (\d+) cm/.exec(c.prompt)?.[1]));
const opts = { deviceOnly: false, deviceReady: false };

describe('R-32 a long customer copy that loses signal', () => {
  it('goes on from the first batch not done, and ends with every sentence in order', async () => {
    const { backend, router, cut } = await rig();
    const memory = createCopyMemory();
    cut(4);
    expect((await makeCopy(router, EN, 'es', { ...opts, memory })).status).toBe('needsSignal');
    expect(firsts(backend.calls)).toEqual([1, 7, 13, 19]); // the 4th call finds no signal
    cut(Infinity);
    const r = await makeCopy(router, EN, 'es', { ...opts, memory });
    expect(firsts(backend.calls.slice(4))).toEqual([19, 25, 31, 37, 43, 49, 55]); // batches 1 to 3 are not asked again
    expect(r).toEqual({ status: 'ok', sentences: EN.map(es), device: false });
    // Ready forgets them: the next copy of the same sheet asks every batch again.
    await makeCopy(router, EN, 'es', { ...opts, memory });
    expect(firsts(backend.calls.slice(11))[0]).toBe(1);
  });

  it('a changed sheet, or another language, starts again', async () => {
    const { backend, router, cut } = await rig();
    const memory = createCopyMemory();
    cut(4);
    await makeCopy(router, EN, 'es', { ...opts, memory });
    cut(Infinity);
    const changed = [...EN.slice(0, 59), 'Shorten the hem by 61 cm.'];
    await makeCopy(router, changed, 'es', { ...opts, memory });
    expect(firsts(backend.calls.slice(4))[0]).toBe(1);
  });
});
