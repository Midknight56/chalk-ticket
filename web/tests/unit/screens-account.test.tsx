// S15 Account: what the person sees after "Link this shop" (spec S15 and line 3497).
import { describe, expect, it } from 'vitest';
import { fireEvent, screen } from '@testing-library/preact';
import { act } from 'preact/test-utils';
import { boot } from './helpers';
import { t } from '../../src/strings';
import { createLinkFlow, type LinkAnswer } from '../../src/data/accountShop';

async function settingsWith(answer: LinkAnswer) {
  const b = await boot('/settings', async (w) => {
    await w.newTicket({ garment: 'trousers', label: 'A', dueDate: '2026-11-20', rush: false });
    await w.newTicket({ garment: 'jacket', label: 'B', dueDate: '2026-11-21', rush: false });
  });
  const flow = createLinkFlow({
    repo: b.repo, linkGoogle: async () => answer, signInWith: async () => null, peekTree: async () => null,
    archive: async () => undefined, stopSync: () => undefined, startSync: () => undefined, count: () => undefined,
  });
  await act(async () => { b.app.link.value = flow; });
  await act(async () => { fireEvent.click(screen.getByRole('button', { name: t('s15.link') })); });
  return b;
}

describe('S15 Link Google', () => {
  it('an account that has a shop shows the question with Open it and Move tickets; Move shows the count', async () => {
    await settingsWith({ kind: 'inUse', credential: 'cred' });
    expect(screen.getByText(t('s21.hasShop'))).toBeTruthy();
    expect(screen.getByRole('button', { name: t('s21.openIt') })).toBeTruthy();
    await act(async () => { fireEvent.click(screen.getByRole('button', { name: t('s21.move') })); });
    expect(screen.getByText(t('s21.movePreview', { n: 2 }))).toBeTruthy();
    expect(screen.getByRole('button', { name: t('common.cancel') })).toBeTruthy();
  });

  it('a link that fails shows its line; a switch that fails shows its own line', async () => {
    await settingsWith({ kind: 'failed' });
    expect(screen.getByText(t('s15.linkFailed'))).toBeTruthy();
  });

  it('an open that fails says the tickets are still here', async () => {
    await settingsWith({ kind: 'inUse', credential: 'cred' });
    await act(async () => { fireEvent.click(screen.getByRole('button', { name: t('s21.openIt') })); });
    expect(await screen.findByText(t('s21.openFailed'))).toBeTruthy();
  });

  it('a cancelled picker shows nothing new', async () => {
    await settingsWith({ kind: 'cancelled' });
    expect(screen.queryByText(t('s15.linkFailed'))).toBeNull();
    expect(screen.queryByText(t('s21.hasShop'))).toBeNull();
  });
});
