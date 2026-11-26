import { act } from 'preact/test-utils';
import { fireEvent, screen } from '@testing-library/preact';
import { expect, it, vi } from 'vitest';
import { gateView } from '../../src/ai/setup';
import { boot } from './helpers';

it('offers a new check and manual entry when readiness fails', async () => {
  const { app } = await boot('/model');
  const refresh = vi.fn();
  await act(() => {
    app.gate.value = gateView({ kind: 'error', reason: 'check_failed', message: 'check failed' });
    app.ai.value = { refresh } as unknown as NonNullable<typeof app.ai.value>;
  });
  expect(screen.getByTestId('gate-state').textContent).toBe('Could not check the model. Try again.');
  fireEvent.click(screen.getByRole('button', { name: 'Try again' }));
  expect(refresh).toHaveBeenCalledOnce();
  fireEvent.click(screen.getByRole('button', { name: 'Type it in' }));
  expect(app.route.value).toBe('/queue');
});
