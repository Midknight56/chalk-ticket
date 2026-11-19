// Spec 16.A7 (line 3441): the standard backup has no customers. "Include customers from this device" is off by default;
// when it is on, S15 shows "This file contains names and contact details. Anyone with the file can read them." and the
// file is saved only after a confirmation.
import { describe, expect, it, vi } from 'vitest';
import { fireEvent, screen } from '@testing-library/preact';
import { act } from 'preact/test-utils';
import { boot } from './helpers';
import { t } from '../../src/strings';

const WARN = 'This file contains names and contact details. Anyone with the file can read them.';
const click = (name: string) => fireEvent.click(screen.getByRole('button', { name }));

describe('Backup with customers (16.A7)', { timeout: 20_000 }, () => {
  it('off by default: no warning, and Save a backup file saves at once', async () => {
    await boot('/settings');
    const make = vi.spyOn(URL, 'createObjectURL').mockReturnValue('blob:x');
    const revoke = vi.spyOn(URL, 'revokeObjectURL').mockImplementation(() => undefined);
    expect((screen.getByLabelText(t('s15.backupCustomers')) as HTMLInputElement).checked).toBe(false);
    expect(screen.queryByText(WARN)).toBeNull();
    await act(async () => { click(t('s15.backup')); });
    expect(make).toHaveBeenCalledTimes(1);
    make.mockRestore(); revoke.mockRestore();
  });

  it('on: the warning shows, Save asks first, No saves nothing, Yes saves the file', async () => {
    await boot('/settings');
    const make = vi.spyOn(URL, 'createObjectURL').mockReturnValue('blob:x');
    const revoke = vi.spyOn(URL, 'revokeObjectURL').mockImplementation(() => undefined);
    await act(async () => { fireEvent.click(screen.getByLabelText(t('s15.backupCustomers'))); });
    expect(screen.getAllByText(WARN).length).toBe(1);
    await act(async () => { click(t('s15.backup')); });
    expect(make).not.toHaveBeenCalled();
    expect(screen.getByRole('dialog')).toBeTruthy();
    expect(screen.getAllByText(WARN).length).toBe(2);
    await act(async () => { click(t('common.no')); });
    expect(make).not.toHaveBeenCalled();
    await act(async () => { click(t('s15.backup')); });
    await act(async () => { click(t('common.yes')); });
    expect(make).toHaveBeenCalledTimes(1);
    make.mockRestore(); revoke.mockRestore();
  });
});
