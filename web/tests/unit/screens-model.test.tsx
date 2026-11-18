// S0 model gate: the Chrome update hint shows only where an update can help.
import { describe, expect, it } from 'vitest';
import { screen } from '@testing-library/preact';
import { act } from 'preact/test-utils';
import { boot } from './helpers';

const HINT = 'Update Chrome (chrome://settings/help), then come back and press Get the model.';

describe('S0 model gate', () => {
  it('no built in model: the state line and the Chrome update hint', async () => {
    const { app } = await boot('/model');
    act(() => { app.gate.value = { kind: 'missing', reason: 'noApi' }; });
    expect(screen.getByTestId('gate-state').textContent).toBe('This browser has no built in model. Notes are read in the cloud when you have signal.');
    expect(screen.getByText(HINT)).toBeTruthy();
  });
  it('the computer falls short of Chrome\'s needs: no update hint, since an update cannot help', async () => {
    const { app } = await boot('/model');
    act(() => { app.gate.value = { kind: 'missing', reason: 'hardware' }; });
    expect(screen.getByTestId('gate-state').textContent).toMatch(/^This computer does not meet Chrome's needs/);
    expect(screen.queryByText(HINT)).toBeNull();
  });
  it('the model can download: Get the model, and no hint', async () => {
    const { app } = await boot('/model');
    act(() => { app.gate.value = { kind: 'canDownload' }; });
    expect(screen.queryByText(HINT)).toBeNull();
  });
});
