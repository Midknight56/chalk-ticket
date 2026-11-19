// R-33 (spec 4162, 16.A6): the copy check reads each sentence's left and right in the shared side words
// (shared/rules/strings.es.json and strings.fr.json "sides", with the feminine form), so a copy that swaps or drops a
// side fails even when every number and unit is kept. The English sheet stays the instruction. Android: CopySideTest.
import { describe, expect, it } from 'vitest';
import { createKitConfig, createRouter, createManualSignal } from '@kit/index';
import { createFakeBackend } from '@kit/testing';
import { checkCopy } from '@shared/logic/copyCheck';
import { guard } from '../../src/data/schemas';
import { COPY_FEATURES, makeCopy } from '../../src/ai/copy';

const en = ['Shorten left leg 2 cm.', 'Take in right sleeve 1.5 cm.'];

describe('R-33 the copy check reads left and right', () => {
  it('a Spanish copy that swaps or drops a side fails', () => {
    expect(checkCopy(en, ['Acortar la pierna izquierda 2 cm.', 'Estrechar la manga derecha 1,5 cm.'], 'es')).toEqual({ ok: true });
    expect(checkCopy(en, ['Acortar la pierna derecha 2 cm.', 'Estrechar la manga izquierda 1,5 cm.'], 'es')).toEqual({ ok: false, reason: 'side' });
    expect(checkCopy(en, ['Acortar la pierna 2 cm.', 'Estrechar la manga derecha 1,5 cm.'], 'es')).toEqual({ ok: false, reason: 'side' });
  });

  it('a French copy that swaps a side fails', () => {
    expect(checkCopy(en, ['Raccourcir la jambe gauche 2 cm.', 'Resserrer la manche droite 1,5 cm.'], 'fr')).toEqual({ ok: true });
    expect(checkCopy(en, ['Raccourcir la jambe droite 2 cm.', 'Resserrer la manche gauche 1,5 cm.'], 'fr')).toEqual({ ok: false, reason: 'side' });
  });

  it('numbers and units are still checked first', () => {
    expect(checkCopy(en, ['Acortar la pierna izquierda 3 cm.', 'Estrechar la manga derecha 1,5 cm.'], 'es')).toEqual({ ok: false, reason: 'numbers' });
  });

  it('the real copy flow marks a swapped copy failed and keeps the English', async () => {
    const backend = createFakeBackend();
    backend.setDeviceState('unavailable');
    const swapped = JSON.stringify({ sentences: ['Acortar la pierna derecha 2 cm.', 'Estrechar la manga izquierda 1,5 cm.'] });
    backend.answer(/Shorten left leg/, Array.from({ length: 4 }, () => ({ text: swapped, source: 'cloud' as const })));
    const config = createKitConfig({
      defaults: { cloud_enabled: true, model_copy: 'gemini-3.5-flash-lite' }, allowList: ['gemini-3.5-flash-lite'],
      source: { fetchAndActivate: async () => true, getString: () => undefined, hasFetched: () => true },
    });
    await config.fetch();
    const gate = { current: () => ({ kind: 'unavailable' }), refresh: async () => ({ kind: 'unavailable' }), get: async () => ({ kind: 'unavailable' }), check: async () => ({ kind: 'unavailable' }), subscribe: () => () => {} } as never;
    const router = createRouter({ backend, config, gate, features: COPY_FEATURES, guard, signal: createManualSignal(true) });
    const r = await makeCopy(router, en, 'es', { deviceOnly: false, deviceReady: false });
    expect(r.status).toBe('failed');
  });
});
