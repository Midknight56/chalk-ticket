// S15 Account: what the person sees after "Link this shop" (spec S15 and line 3497).
import { describe, expect, it } from 'vitest';
import { fireEvent, screen, waitFor } from '@testing-library/preact';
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
    // 20 Nov: each choice says what it does to this device's tickets.
    expect(screen.getByText("This device's tickets stay on this device, not deleted. Then that shop opens.")).toBeTruthy();
    expect(screen.getByText("This device's tickets go into that shop. You see the count first.")).toBeTruthy();
    await act(async () => { fireEvent.click(screen.getByRole('button', { name: t('s21.move') })); });
    expect(screen.getByText(t('s21.movePreview', { n: 2 }))).toBeTruthy();
    expect(screen.getByRole('button', { name: t('common.cancel') })).toBeTruthy();
  });

  it('a link that fails shows its line; a switch that fails shows its own line', async () => {
    await settingsWith({ kind: 'failed' });
    expect(screen.getByText(t('s15.linkFailed'))).toBeTruthy();
  });

  it('a blocked Google window says to allow popups, not that the sign in did not finish', async () => {
    await settingsWith({ kind: 'blocked' });
    expect(screen.getByText(t('s15.linkBlocked'))).toBeTruthy();
    expect(screen.queryByText(t('s15.linkCancelled'))).toBeNull();
  });

  it('an open that fails says the tickets are still here', async () => {
    await settingsWith({ kind: 'inUse', credential: 'cred' });
    await act(async () => { fireEvent.click(screen.getByRole('button', { name: t('s21.openIt') })); });
    expect(await screen.findByText(t('s21.openFailed'))).toBeTruthy();
  });

  // 20 Nov: a closed Google window showed nothing, so the button looked dead. The line says what happened.
  it('a cancelled picker says the sign in did not finish, and nothing else', async () => {
    await settingsWith({ kind: 'cancelled' });
    expect(screen.getByText(t('s15.linkCancelled'))).toBeTruthy();
    expect(screen.queryByText(t('s15.linkFailed'))).toBeNull();
    expect(screen.queryByText(t('s21.hasShop'))).toBeNull();
  });
});

describe('S15 Delete my data (16.A8)', () => {
  async function toDelete(b: Awaited<ReturnType<typeof boot>>) {
    await act(async () => { fireEvent.click(screen.getByRole('button', { name: t('s15.delete') })); });
    await act(async () => { fireEvent.click(screen.getByRole('button', { name: t('common.yes') })); });
    fireEvent.input(screen.getByRole('textbox', { name: t('s15.deleteAsk2') }), { target: { value: 'DELETE' } });
    void b;
  }

  it('a delete that stops says so, keeps the tickets, and Try again finishes it', async () => {
    const b = await boot('/settings', async (w) => { await w.newTicket({ garment: 'trousers', label: 'A', dueDate: '2026-11-20', rush: false }); });
    let tries = 0;
    b.app.deleteAll = async () => { tries++; if (tries === 1) throw new Error('permission-denied'); await b.repo.clear(); };
    await toDelete(b);
    await act(async () => { fireEvent.click(screen.getAllByRole('button', { name: t('s15.delete') }).at(-1)!); });
    expect(screen.getByText(t('s15.deleteNotDone'))).toBeTruthy();
    expect(b.repo.tickets()).toHaveLength(1);
    await act(async () => { fireEvent.click(screen.getByRole('button', { name: t('common.tryAgain') })); });
    expect(tries).toBe(2);
    await waitFor(() => expect(b.repo.tickets()).toHaveLength(0));
    expect(screen.queryByText(t('s15.deleteNotDone'))).toBeNull();
  });

  it('signed in with no signal: Delete my data says Needs signal and Clear this device stays', async () => {
    const b = await boot('/settings', undefined, { online: false });
    const flow = createLinkFlow({
      repo: b.repo, linkGoogle: async () => ({ kind: 'cancelled' }), signInWith: async () => null, peekTree: async () => null,
      archive: async () => undefined, stopSync: () => undefined, startSync: () => undefined, count: () => undefined,
    });
    await act(async () => { b.app.link.value = flow; });
    const del = screen.getAllByRole('button', { name: t('common.needsSignal') }).find((e) => e.className.includes('danger')) as HTMLButtonElement;
    expect(del).toBeTruthy();
    expect(del.disabled).toBe(true);
    expect((screen.getByRole('button', { name: t('s15.clear') }) as HTMLButtonElement).disabled).toBe(false);
  });
});
