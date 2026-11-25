// Before the settings are fetched the app does not know the region: Settings and the Model screen say "Needs signal"
// and leave the shop's own Device model only switch alone. Before, they showed the switch on and locked with "Cloud
// steps are off in your region." on a phone whose region was not known yet.
import { beforeEach, describe, expect, it } from 'vitest';
import { screen, waitFor } from '@testing-library/preact';
import { createFakeBackend } from '@kit/testing';
import { boot } from './helpers';
import { startAi } from '../../src/ai/setup';
import { t } from '../../src/strings';

type Fetch = 'pending' | 'failed' | 'off' | 'on';

async function open(path: string, fetch: Fetch, o: { online?: boolean } = {}) {
  const b = await boot(path, undefined, { online: o.online ?? true });
  const backend = createFakeBackend();
  backend.setDeviceState('unavailable');
  let answered = false;
  startAi(b.app, {
    backend,
    source: {
      fetchAndActivate: async () => {
        if (fetch === 'pending') await new Promise(() => {});
        if (fetch === 'failed') throw new Error('no answer');
        answered = true;
        return true;
      },
      getString: (k: string) => (answered && k === 'cloud_enabled' ? String(fetch === 'on') : undefined),
      hasFetched: () => answered,
    },
  });
  await new Promise((ok) => setTimeout(ok, 50));
  return b;
}

const deviceOnly = (key: string) => screen.getByRole('switch', { name: new RegExp(`^${t(key)}`) }) as HTMLInputElement;
const stepsLine = () => screen.getByText(new RegExp(`^${t('s15.cloudSteps')}:`)).textContent;

describe('the cloud before the settings are fetched', () => {
  beforeEach(() => localStorage.clear());

  for (const [name, fetch, online] of [['with no signal', 'pending', false], ['while the fetch runs', 'pending', true], ['after a failed fetch', 'failed', true]] as const) {
    it(`Settings ${name} says Needs signal and keeps the shop's own switch`, async () => {
      await open('/settings', fetch, { online });
      await waitFor(() => expect(stepsLine()).toBe(`${t('s15.cloudSteps')}: ${t('common.needsSignal')}`));
      const sw = deviceOnly('s15.deviceOnly');
      expect(sw.checked).toBe(false);
      expect(sw.disabled).toBe(false);
      expect(screen.queryByText(t('s15.cloudOffRegion'))).toBeNull();
      expect(sw.closest('label')!.textContent).toContain(t('common.needsSignal'));
    });
  }

  it('the Model screen says Needs signal and keeps the switch', async () => {
    await open('/model', 'pending');
    const sw = deviceOnly('s0.deviceOnly');
    expect(sw.checked).toBe(false);
    expect(sw.disabled).toBe(false);
    expect(screen.queryByText(t('s15.cloudOffRegion'))).toBeNull();
    expect(sw.closest('label')!.textContent).toContain(t('common.needsSignal'));
  });

  it('once the fetch says off for this region, Settings says so and locks the switch', async () => {
    await open('/settings', 'off');
    await waitFor(() => expect(stepsLine()).toBe(`${t('s15.cloudSteps')}: ${t('s15.cloudNotOffered')}`));
    const sw = deviceOnly('s15.deviceOnly');
    expect(sw.checked).toBe(true);
    expect(sw.disabled).toBe(true);
    expect(screen.getByText(t('s15.cloudOffRegion'))).toBeTruthy();
  });

  it('once the fetch says on, Settings says so', async () => {
    await open('/settings', 'on');
    await waitFor(() => expect(stepsLine()).toBe(`${t('s15.cloudSteps')}: ${t('s15.cloudOn')}`));
    expect(deviceOnly('s15.deviceOnly').disabled).toBe(false);
  });
});
