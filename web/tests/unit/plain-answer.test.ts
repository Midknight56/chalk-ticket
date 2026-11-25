// A phone model answered "1. **Circle**" and a screen drew the asterisks (25 Nov 2026). The words a model writes (the
// customer copy and the price names) are shown as plain text; quotes from the shop's own list stay as written.
import { expect, it } from 'vitest';
import { createKitConfig, createRouter, createManualSignal } from '@kit/index';
import { createFakeBackend } from '@kit/testing';
import { guard } from '../../src/data/schemas';
import { COPY_FEATURES, makeCopy } from '../../src/ai/copy';
import { PRICE_FEATURES, importPriceList } from '../../src/ai/prices';

const gate = { current: () => ({ kind: 'unavailable' }), refresh: async () => ({ kind: 'unavailable' }), get: async () => ({ kind: 'unavailable' }), check: async () => ({ kind: 'unavailable' }), subscribe: () => () => {} } as never;
async function rig() {
  const backend = createFakeBackend();
  backend.setDeviceState('unavailable');
  const config = createKitConfig({
    defaults: { cloud_enabled: true, model_copy: 'gemini-3.5-flash-lite', model_long: 'gemini-3.8-flash' }, allowList: ['gemini-3.5-flash-lite', 'gemini-3.8-flash'],
    source: { fetchAndActivate: async () => true, getString: () => undefined, hasFetched: () => true },
  });
  await config.fetch();
  const router = createRouter({ backend, config, gate, features: [...COPY_FEATURES, ...PRICE_FEATURES], guard, signal: createManualSignal(true) });
  return { backend, router };
}

it('a customer copy sentence has no markdown marks', async () => {
  const { backend, router } = await rig();
  backend.answer('1. Take in the waist by 2 cm.', [{ text: JSON.stringify({ sentences: ['**Ajustar** la cintura *2 cm*.'] }), source: 'cloud' }]);
  const r = await makeCopy(router, ['Take in the waist by 2 cm.'], 'es', { deviceOnly: false, deviceReady: false });
  expect(r).toMatchObject({ status: 'ok', sentences: ['Ajustar la cintura 2 cm.'] });
});

it('a price name has no markdown marks, and its quote stays as the list has it', async () => {
  let n = 0;
  const { backend, router } = await rig();
  backend.answer('Hem *trousers*', [{ text: JSON.stringify({ rows: [
    { label: '**Hem** `trousers`', garment: 'trousers', part: 'leg_hem', op: 'shorten', price: 15, quote: 'Hem *trousers* $15' },
  ] }), source: 'cloud' }]);
  const r = await importPriceList(router, 'Hem *trousers* $15', { digits: 2, newId: () => `01JD${String(++n).padStart(22, '0')}` });
  expect(r.rows).toMatchObject([{ label: 'Hem trousers', quote: 'Hem *trousers* $15' }]);
});
