// C9 (spec C 3655, 16.A10): records read from the account are checked against their schema, as writes are. One that
// fails never joins this device's data (so never reaches approval or the paper); S2 says "Cannot open this record",
// and its view lists each one with Export (its JSON).
import { afterEach, describe, expect, it, vi } from 'vitest';
import { fireEvent, screen, waitFor } from '@testing-library/preact';
import { act } from 'preact/test-utils';
import { createMemoryStore } from '@kit/index';
import { boot } from './helpers';
import { createRepo } from '../../src/data/repo';
import { createWork } from '../../src/data/work';
import { addMissing } from '../../src/data/accountShop';
import { badRecords } from '../../src/data/badRecords';
import { t } from '../../src/strings';

afterEach(() => { badRecords.value = []; });

describe('an account record that fails its schema (C9)', () => {
  it('stays out of this device and is listed', async () => {
    const repo = await createRepo(createMemoryStore());
    const work = createWork(repo);
    await work.startShop({ unit: 'cm', currency: 'USD' });
    const src = await createRepo(createMemoryStore());
    const w2 = createWork(src);
    await w2.startShop({ unit: 'cm', currency: 'USD' });
    const good = await w2.newTicket({ garment: 'coat', label: 'Grey coat', dueDate: '2026-11-25', rush: false });
    const bad = { ...(await w2.newTicket({ garment: 'coat', label: 'Grey cape', dueDate: '2026-11-26', rush: false })), state: 'burned' };
    await addMissing(repo, 'grey', { tickets: async () => [good, bad as never], fittings: async () => [], versions: async () => [] });
    expect(repo.ticket(good.id)?.label).toBe('Grey coat');
    expect(repo.ticket(bad.id)).toBeUndefined();
    expect(badRecords.value.map((b) => b.path)).toEqual([`ticket/${bad.id}`]);
    expect(JSON.parse(badRecords.value[0]!.json).state).toBe('burned');
  });

  it('S2 opens the Cannot open this record view, and Export hands over the JSON', async () => {
    await boot('/queue');
    const made: Blob[] = [];
    const url = vi.spyOn(URL, 'createObjectURL').mockImplementation((b) => { made.push(b as Blob); return 'blob:x'; });
    vi.spyOn(URL, 'revokeObjectURL').mockImplementation(() => undefined);
    expect(screen.queryByText(t('err.cannotOpen'))).toBeNull();
    await act(async () => { badRecords.value = [{ path: 'ticket/remote-bad', json: '{"id":"remote-bad"}', problems: ['/state must be one of the allowed values'] }]; });
    expect(screen.getByText(t('err.cannotOpen'))).toBeTruthy();
    await act(async () => { fireEvent.click(screen.getByRole('button', { name: t('s15.open') })); });
    await waitFor(() => expect(screen.getByText('ticket/remote-bad')).toBeTruthy());
    await act(async () => { fireEvent.click(screen.getByRole('button', { name: t('common.export') })); });
    expect(url).toHaveBeenCalled();
    expect(await made[0]!.text()).toBe('{"id":"remote-bad"}');
    vi.restoreAllMocks();
  });
});
