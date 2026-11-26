// C7 customer copy: up to 6 sentences a cloud call, 1 a device call; code checks every answer.
import { describe, expect, it, vi } from 'vitest';
import { createKitConfig, createRouter, createManualSignal } from '@kit/index';
import { createFakeBackend } from '@kit/testing';
import { guard } from '../../src/data/schemas';
import { COPY_FEATURES, makeCopy, copyPrompt } from '../../src/ai/copy';

function gateOf(state: 'available' | 'unavailable') {
  return { current: () => ({ kind: state }), refresh: async () => ({ kind: state }), get: async () => ({ kind: state }), check: async () => ({ kind: state }), subscribe: () => () => {} } as never;
}
async function rig(device: 'available' | 'unavailable' = 'unavailable', online = true) {
  const backend = createFakeBackend();
  backend.setDeviceState(device);
  const config = createKitConfig({
    defaults: { cloud_enabled: true, model_copy: 'gemini-3.5-flash-lite' }, allowList: ['gemini-3.5-flash-lite'],
    source: { fetchAndActivate: async () => true, getString: () => undefined, hasFetched: () => true },
  });
  await config.fetch();
  const router = createRouter({ backend, config, gate: gateOf(device), features: COPY_FEATURES, guard, signal: createManualSignal(online) });
  return { backend, router };
}
const EN = Array.from({ length: 8 }, (_, i) => `Shorten the left leg hem by ${i + 1} cm.`);
const ES = (xs: string[]) => xs.map((s) => s.replace('Shorten the left leg hem by', 'Acortar el bajo izquierdo'));
const say = (xs: string[]) => JSON.stringify({ sentences: xs });

describe('C7 customer copy', () => {
  it('says the answer language in the prompt, since Android and iPhone device models have no language setting', () => {
    for (const [lang, word] of [['es', 'Spanish'], ['fr', 'French']] as const) {
      const p = copyPrompt(['A 2 cm.'], lang);
      expect(p).toContain(`You MUST respond in ${word}.`);
      expect(p).not.toContain('{LANGUAGE}');
    }
  });
  it('asks the Chrome device model for the answer language (expectedOutputs)', async () => {
    const { backend, router } = await rig('available');
    backend.answer('1. Shorten the left leg hem by 1 cm.', [{ text: say(ES(EN.slice(0, 1))), source: 'device' }]);
    await makeCopy(router, EN.slice(0, 1), 'fr', { deviceOnly: true, deviceReady: true });
    expect(backend.calls.length).toBeGreaterThan(0);
    expect(backend.calls.map((c) => c.outputLanguage)).toEqual(backend.calls.map(() => 'fr'));
  });
  it('numbers the sentences and names the language', () => {
    const p = copyPrompt(['A 2 cm.', 'B $5.'], 'es');
    expect(p).toContain('Translate each sentence into Spanish.');
    expect(p).toContain('1. A 2 cm.\n2. B $5.');
  });
  it('sends 6 then 2 sentences to the cloud and joins the answers', async () => {
    const { backend, router } = await rig();
    backend.answer('1. Shorten the left leg hem by 1 cm.', [{ text: say(ES(EN.slice(0, 6))), source: 'cloud' }]);
    backend.answer('1. Shorten the left leg hem by 7 cm.', [{ text: say(ES(EN.slice(6))), source: 'cloud' }]);
    const r = await makeCopy(router, EN, 'es', { deviceOnly: false, deviceReady: false });
    expect(backend.calls).toHaveLength(2);
    expect(backend.calls[0].mode).toBe('PREFER_IN_CLOUD');
    expect(r).toMatchObject({ status: 'ok', device: false });
    expect(r.status === 'ok' && r.sentences[6]).toBe('Acortar el bajo izquierdo 7 cm.');
  });
  it('a changed number is retried once, then the English copy stays', async () => {
    const { backend, router } = await rig();
    const bad = say(ES(EN.slice(0, 6)).map((s) => s.replace(/\d/, '9')));
    backend.answer('1. Shorten the left leg hem by 1 cm.', [{ text: bad, source: 'cloud' }, { text: bad, source: 'cloud' }]);
    const r = await makeCopy(router, EN, 'es', { deviceOnly: false, deviceReady: false });
    expect(r.status).toBe('failed');
    expect(backend.calls.length).toBe(2);
  });
  it('device model only: one sentence a call on the device, and it says so', async () => {
    const { backend, router } = await rig('available');
    for (const [i, s] of EN.slice(0, 2).entries()) backend.answer(`1. ${s}`, [{ text: say(ES([EN[i]])), source: 'device' }]);
    const r = await makeCopy(router, EN.slice(0, 2), 'es', { deviceOnly: true, deviceReady: true });
    expect(backend.calls.map((c) => c.mode)).toEqual(['ONLY_ON_DEVICE', 'ONLY_ON_DEVICE']);
    expect(r).toMatchObject({ status: 'ok', device: true });
  });
  it('quota out with no device model: needs signal, the English copy stays', async () => {
    const { backend, router } = await rig();
    backend.answer('1. Shorten', Array.from({ length: 6 }, () => ({ error: { status: 429, message: 'quota' } })));
    const r = await makeCopy(router, EN.slice(0, 2), 'es', { deviceOnly: false, deviceReady: false });
    expect(r.status).toBe('needsSignal');
  });
  it.each([false, true])('reports a device timeout with a rejected first answer: %s', async (invalidFirst) => {
    vi.useFakeTimers();
    try {
      const { backend, router } = await rig('available', false);
      backend.answer(/Shorten/, [
        ...(invalidFirst ? [{ text: say(['Acortar el bajo izquierdo 99 cm.']), source: 'device' as const }] : []),
        { hang: true },
      ]);
      const result = makeCopy(router, EN.slice(0, 1), 'es', { deviceOnly: true, deviceReady: true });
      await vi.advanceTimersByTimeAsync(100_000);
      expect(await result).toEqual({ status: 'deviceTimeout' });
      expect(backend.calls).toHaveLength(invalidFirst ? 2 : 1);
    } finally {
      vi.useRealTimers();
    }
  });
});
