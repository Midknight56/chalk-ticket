// C11 (spec 4232): after "Delete my data" finishes, the first screen says "Your shop data was deleted. A minimal
// deletion marker prevents old devices from restoring it." until a new shop starts. A delete that stops says nothing.
import { beforeEach, describe, expect, it } from 'vitest';
import { fireEvent, screen, waitFor } from '@testing-library/preact';
import { act } from 'preact/test-utils';
import { boot } from './helpers';
import { t } from '../../src/strings';
import { clearDeleted } from '../../src/app/app';

async function deleteFromSettings() {
  await act(async () => { fireEvent.click(screen.getByRole('button', { name: t('s15.delete') })); });
  await act(async () => { fireEvent.click(screen.getByRole('button', { name: t('common.yes') })); });
  fireEvent.input(screen.getByRole('textbox', { name: t('s15.deleteAsk2') }), { target: { value: 'DELETE' } });
  await act(async () => { fireEvent.click(screen.getAllByRole('button', { name: t('s15.delete') }).at(-1)!); });
}

describe('the words after a finished delete (C11)', () => {
  beforeEach(() => clearDeleted());
  it('the first screen says the data was deleted, and the words go once a new shop starts', async () => {
    const b = await boot('/settings', async (w) => { await w.newTicket({ garment: 'trousers', label: 'A', dueDate: '2026-11-20', rush: false }); });
    await deleteFromSettings();
    await waitFor(() => expect(b.repo.shop()).toBeNull());
    await waitFor(() => expect(screen.getByText(t('s15.deleted'))).toBeTruthy());
    await act(async () => { fireEvent.click(screen.getByRole('button', { name: t('common.skip') })); });
    expect(screen.getByText(t('s15.deleted'))).toBeTruthy();
    await act(async () => { fireEvent.click(screen.getByRole('button', { name: 'cm' })); });
    await act(async () => { fireEvent.click(screen.getByRole('button', { name: t('s1.start') })); });
    await waitFor(() => expect(b.repo.shop()).not.toBeNull());
    expect(localStorage.getItem('chalk-ticket.deleted')).toBeNull();
  });

  it('a delete that stops shows no deleted words', async () => {
    const b = await boot('/settings', async (w) => { await w.newTicket({ garment: 'trousers', label: 'A', dueDate: '2026-11-20', rush: false }); });
    b.app.deleteAll = async () => { throw new Error('permission-denied'); };
    await deleteFromSettings();
    expect(screen.getByText(t('s15.deleteNotDone'))).toBeTruthy();
    expect(screen.queryByText(t('s15.deleted'))).toBeNull();
    expect(localStorage.getItem('chalk-ticket.deleted')).toBeNull();
  });
});
