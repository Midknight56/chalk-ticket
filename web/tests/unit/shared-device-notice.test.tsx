// Spec 3435 (16.A7, Shared device notice): S15 says "This browser keeps shop data. Use a private device or sign out and
// clear this device when finished." beside the button it points to (Clear this device).
import { describe, expect, it } from 'vitest';
import { screen } from '@testing-library/preact';
import { boot } from './helpers';
import { t } from '../../src/strings';

describe('the shared device notice', () => {
  it('shows on S15 in the spec words, right before Clear this device', async () => {
    await boot('/settings');
    expect(t('s15.sharedDevice')).toBe('This browser keeps shop data. Use a private device or sign out and clear this device when finished.');
    const notice = await screen.findByText(t('s15.sharedDevice'));
    const clear = screen.getByRole('button', { name: t('s15.clear') });
    expect(notice.nextElementSibling).toBe(clear);
  });
});
