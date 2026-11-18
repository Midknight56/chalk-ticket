// Spec 16.A7 (line 3435): the shared device notice, in its exact words, next to "Clear this device" on S15.
import { describe, expect, it } from 'vitest';
import { screen } from '@testing-library/preact';
import { boot } from './helpers';
import { t } from '../../src/strings';

describe('Shared device notice (16.A7)', { timeout: 20_000 }, () => {
  it('S15 says the browser keeps shop data, right by Clear this device', async () => {
    await boot('/settings');
    const words = 'This browser keeps shop data. Use a private device or sign out and clear this device when finished.';
    const note = screen.getByText(words);
    const clear = screen.getByRole('button', { name: t('s15.clear') });
    expect(note.closest('section')).toBe(clear.closest('section'));
  });
});
