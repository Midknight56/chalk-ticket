import { screen, waitFor } from '@testing-library/preact';
import { expect, it } from 'vitest';
import { ledgerView } from '../../src/screens/S14Ledger';
import { boot } from './helpers';

it('explains a waiting ledger row as sign-in and signal change', async () => {
  const previous = ledgerView.value;
  ledgerView.value = { rows: [{ feature: 'read', device: 0, cloud: 0, waiting: 1 }], last: [], bytesUp: 0 };
  try {
    const { app } = await boot('/ledger');
    const row = () => screen.getByTestId('ledger-row').textContent;
    expect(row()).toContain('Still waiting for sign in.');
    app.account.value = { email: null };
    await waitFor(() => expect(row()).toContain('Waiting for the cloud'));
    expect(row()).not.toContain('Waiting for signal');
    app.online.value = false;
    await waitFor(() => expect(row()).toContain('Waiting for signal'));
  } finally {
    ledgerView.value = previous;
  }
});
