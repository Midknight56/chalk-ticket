// A4 (spec S2, lines 136, 137): Refresh on S2 reads the tickets saved on this device again (another tab or a restore
// may have saved one), and never blocks. Saved work that cannot be read at start shows S2's error with Try again;
// nothing is written, and the app opens once the store reads.
import { describe, expect, it, vi } from 'vitest';
import { fireEvent, screen, waitFor } from '@testing-library/preact';
import { act } from 'preact/test-utils';
import { render } from 'preact';
import { createMemoryStore } from '@kit/index';
import { boot } from './helpers';
import { createRepo } from '../../src/data/repo';
import { createWork } from '../../src/data/work';
import { openOrShowError } from '../../src/app/openStore';
import { t } from '../../src/strings';

describe('S2 Refresh (A4)', () => {
  it('reads the tickets saved on this device again', async () => {
    const kv = createMemoryStore();
    const b = await boot('/queue', undefined, { kv });
    // Another tab saves a ticket into the same store.
    const other = await createRepo(kv);
    const tk = await createWork(other).newTicket({ garment: 'coat', label: 'Grey coat', dueDate: '2026-11-25', rush: false });
    expect(screen.queryByText('Grey coat')).toBeNull();
    await act(async () => { fireEvent.click(screen.getByRole('button', { name: t('s2.refresh') })); });
    await waitFor(() => expect(screen.getByText('Grey coat')).toBeTruthy());
    expect(b.repo.ticket(tk.id)?.label).toBe('Grey coat');
  });
});

describe('saved work that cannot be read (A4, S2 Error)', () => {
  it('shows S2\'s error with Try again, writes nothing, and opens once the store reads', async () => {
    const mem = createMemoryStore();
    const set = vi.fn(mem.set.bind(mem));
    let broken = true;
    const flaky = { ...mem, set, keys: async () => { if (broken) throw new Error('IndexedDB read failed'); return mem.keys(); } };
    const el = document.createElement('div');
    document.body.appendChild(el);
    const opened = openOrShowError(() => createRepo(flaky as never), el);
    await waitFor(() => expect(el.textContent).toContain(t('s2.error')));
    const again = () => [...el.querySelectorAll('button')].find((x) => x.textContent === t('common.tryAgain'))!;
    await act(async () => { again().click(); });
    await new Promise((r) => setTimeout(r, 0));
    expect(el.textContent).toContain(t('s2.error')); // still unreadable: the message stays
    broken = false;
    await act(async () => { again().click(); });
    const repo = await opened;
    expect(repo).not.toBeNull();
    expect(set).not.toHaveBeenCalled();
    render(null, el);
    el.remove();
  });
});
