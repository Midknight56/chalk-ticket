// Spec C parity with Android (CH-PARITY-2026-11-18.md, W1 to W4): each control the spec names, on web too.
import { describe, expect, it, vi } from 'vitest';
import { fireEvent, screen } from '@testing-library/preact';
import { act } from 'preact/test-utils';
import { boot } from './helpers';
import { t } from '../../src/strings';

describe('S15 Account (spec S15: the linked address and Sign out)', () => {
  it('a linked account shows only the first letter and the domain, and Sign out instead of the link buttons', async () => {
    const b = await boot('/settings');
    let out = 0;
    await act(async () => { b.app.account.value = { email: 'avery@example.com' }; b.app.signOut = async () => { out++; }; });
    expect(screen.getByText('a…@example.com')).toBeTruthy();
    expect(screen.queryByText('avery@example.com')).toBeNull();
    expect(screen.queryByRole('button', { name: t('s15.useExisting') })).toBeNull();
    await act(async () => { fireEvent.click(screen.getByRole('button', { name: t('s15.signOut') })); });
    expect(out).toBe(1);
  });

  it('with work not saved yet, Sign out asks first: Stay keeps the sign in', async () => {
    const b = await boot('/settings');
    let out = 0;
    await act(async () => {
      b.app.account.value = { email: 'avery@example.com' };
      b.app.signOut = async () => { out++; };
      b.app.sync.value = { kind: 'waiting', n: 2 };
    });
    await act(async () => { fireEvent.click(screen.getByRole('button', { name: t('s15.signOut') })); });
    expect(screen.getByText(t('s15.signOutAsk'))).toBeTruthy();
    await act(async () => { fireEvent.click(screen.getByRole('button', { name: t('s15.stay') })); });
    expect(out).toBe(0);
    await act(async () => { fireEvent.click(screen.getByRole('button', { name: t('s15.signOut') })); });
    await act(async () => { fireEvent.click(screen.getByRole('button', { name: t('s15.keepAndSignOut') })); });
    expect(out).toBe(1);
  });

  it('an account with no Google link keeps the two link buttons and no Sign out', async () => {
    const b = await boot('/settings');
    await act(async () => { b.app.account.value = { email: null }; });
    expect(screen.getByRole('button', { name: t('s15.useExisting') })).toBeTruthy();
    expect(screen.queryByRole('button', { name: t('s15.signOut') })).toBeNull();
  });
});

describe('S15 Models (spec S15: the live cloud model names, read only)', () => {
  it('shows the cloud model names from Remote Config', async () => {
    const b = await boot('/settings');
    await act(async () => { b.app.cloudModels.value = ['gemini-4-hydrogen', 'gemini-3.8-flash']; });
    expect(screen.getByText(t('s15.cloudModels'), { exact: false })).toBeTruthy();
    expect(screen.getByText('gemini-4-hydrogen')).toBeTruthy();
    expect(screen.getByText('gemini-3.8-flash')).toBeTruthy();
  });
});

describe('S16 About (spec S16: "The code")', () => {
  it('links to the public code', async () => {
    await boot('/about');
    const a = screen.getByRole('link', { name: t('s16.codeLink') }) as HTMLAnchorElement;
    expect(a.href).toBe('https://github.com/Midknight56/chalk-ticket');
  });
});

describe('S6 No signal (spec S6: "Signal lost. N sentences not read.")', () => {
  it('a cloud read that loses signal part way says how many sentences were not read', async () => {
    const { createFakeBackend } = await import('@kit/testing');
    const { startAi } = await import('../../src/ai/setup');
    localStorage.clear();
    let tid = '', fid = '';
    const b = await boot('/', async (w) => {
      const tk = await w.newTicket({ garment: 'trousers', label: '', dueDate: '2026-11-20', rush: false });
      const f = w.newFitting(tk, 'Take in waist 2 cm. Hem 3 cm.');
      await w.saveFitting(tk, f);
      tid = tk.id; fid = f.id;
    });
    const backend = createFakeBackend();
    backend.setDeviceState('unavailable');
    backend.answer(/./, [{ error: { message: 'TypeError: Failed to fetch' } }, { error: { message: 'TypeError: Failed to fetch' } }]);
    const setup = startAi(b.app, { backend, source: { fetchAndActivate: async () => true, getString: (k: string) => (k === 'cloud_enabled' ? 'true' : undefined), hasFetched: () => true }, languageModel: undefined });
    await vi.waitFor(() => expect(b.app.cloudAllowed.value).toBe(true));
    b.app.consent.subscribe((c) => c?.answer('send'));
    await act(async () => { b.app.go(`/t/${tid}/review/${fid}`); });
    setup.hooks.startRead(tid, fid);
    await vi.waitFor(() => expect(setup.hooks.error(fid)).toBe('s6.signalLost'), { timeout: 3000 });
    expect(await screen.findByText(t('s6.signalLost', { n: 2 }))).toBeTruthy();
    expect(screen.getByRole('button', { name: t('common.tryAgain') })).toBeTruthy();
  });
});
