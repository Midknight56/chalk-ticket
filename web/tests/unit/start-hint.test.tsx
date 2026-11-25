import { describe, expect, it } from 'vitest';
import { fireEvent, screen } from '@testing-library/preact';
import { boot } from './helpers';

describe('S1 unit choice hint', () => {
  it('explains why Start is disabled and links the hint to the button', async () => {
    await boot('/', undefined, { shop: false });
    fireEvent.click(screen.getByRole('button', { name: 'Skip' }));

    const start = screen.getByRole('button', { name: 'Start' });
    const hint = screen.getByText('Pick cm or in to start.');
    expect((start as HTMLButtonElement).disabled).toBe(true);
    expect(start.getAttribute('aria-describedby')).toBe(hint.id);

    fireEvent.click(screen.getByRole('button', { name: 'cm' }));
    expect(screen.queryByText('Pick cm or in to start.')).toBeNull();
    expect(start.getAttribute('aria-describedby')).toBeNull();
  });
});
