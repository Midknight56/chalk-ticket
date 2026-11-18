// Spec 4h usage counts on the Settings paths: save and open a backup, Device model only off, Delete my data, and
// Link Google (the link flow with the app's own counter, as firebase.ts wires it).
import { describe, expect, it, vi } from 'vitest';
import { fireEvent, screen, waitFor } from '@testing-library/preact';
import { act } from 'preact/test-utils';
import { boot, expectCounted } from './helpers';
import { t } from '../../src/strings';
import { makeBackup } from '../../src/data/backup';
import { createLinkFlow, type LinkAnswer } from '../../src/data/accountShop';

const click = (name: string) => fireEvent.click(screen.getByRole('button', { name }));

describe('Backup counts', () => {
  it('Save a backup file counts start and end; a save that throws counts fail', async () => {
    const b = await boot('/settings');
    const make = vi.spyOn(URL, 'createObjectURL').mockReturnValue('blob:x');
    const revoke = vi.spyOn(URL, 'revokeObjectURL').mockImplementation(() => undefined);
    await act(async () => { click(t('s15.backup')); });
    expectCounted(b.app, 'backup_save_start');
    expectCounted(b.app, 'backup_save_end');
    make.mockImplementation(() => { throw new Error('no blobs'); });
    await act(async () => { click(t('s15.backup')); });
    expectCounted(b.app, 'backup_save_start', 2);
    expectCounted(b.app, 'backup_save_fail');
    make.mockRestore(); revoke.mockRestore();
  });

  it('Open a backup file counts start and end on Merge; a file that is not a backup counts fail', async () => {
    let json = '';
    const b = await boot('/settings', async (w, repo) => {
      await w.newTicket({ garment: 'trousers', label: 'From the file', dueDate: '2026-11-20', rush: false });
      json = JSON.stringify(makeBackup(repo, false, w.stamp()));
      await repo.clear();
      await w.startShop({ unit: 'cm', currency: 'USD' });
    });
    const input = screen.getByLabelText(t('s15.openBackup'));
    await act(async () => { fireEvent.change(input, { target: { files: [new File(['not a backup'], 'x.json', { type: 'application/json' })] } }); });
    await waitFor(() => expectCounted(b.app, 'backup_open_fail'));
    await act(async () => { fireEvent.change(input, { target: { files: [new File([json], 'b.json', { type: 'application/json' })] } }); });
    const merge = await screen.findByRole('button', { name: t('s15.merge') });
    await act(async () => { fireEvent.click(merge); });
    await waitFor(() => expectCounted(b.app, 'backup_open_end'));
    expectCounted(b.app, 'backup_open_start', 2);
  });
});

describe('Device model only counts', () => {
  it('turning Device model only off counts private_off', async () => {
    const b = await boot('/settings', async (w) => { await w.updateShop({ deviceOnly: true }); });
    await act(async () => { b.app.cloudAllowed.value = true; });
    await act(async () => { fireEvent.click(screen.getByRole('switch', { name: new RegExp(t('s15.deviceOnly')) })); });
    expectCounted(b.app, 'private_off');
  });
});

describe('Delete my data counts', () => {
  it('a delete that finishes counts start and end; one that stops counts fail', async () => {
    const b = await boot('/settings');
    await b.app.deleteAll();
    expectCounted(b.app, 'delete_start');
    expectCounted(b.app, 'delete_end');
    vi.spyOn(b.repo, 'clear').mockRejectedValueOnce(new Error('disk'));
    await expect(b.app.deleteAll()).rejects.toThrow('disk');
    expectCounted(b.app, 'delete_start', 2);
    expectCounted(b.app, 'delete_fail');
  });
});

describe('Link Google counts', () => {
  it('a link that works counts start and end; one that fails counts fail', async () => {
    const b = await boot('/settings');
    const flow = (answer: LinkAnswer) => createLinkFlow({
      repo: b.repo, linkGoogle: async () => answer, signInWith: async () => null, peekTree: async () => null,
      archive: async () => undefined, stopSync: () => undefined, startSync: () => undefined, count: (n) => b.app.usage.count(n),
    });
    await flow({ kind: 'linked' }).link();
    expectCounted(b.app, 'link_start');
    expectCounted(b.app, 'link_end');
    await flow({ kind: 'failed' }).link();
    expectCounted(b.app, 'link_start', 2);
    expectCounted(b.app, 'link_fail');
  });
});
