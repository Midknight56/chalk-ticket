// Spec 16.A15, S2 queue: page 50 at a time with a stable due date and id order. A search shows matches among the
// loaded tickets at once. "Search all tickets" searches every ticket, and with signal also asks the account for
// matching tickets this device does not have. With no signal it says "Searching tickets saved on this device."
import { describe, expect, it } from 'vitest';
import { fireEvent, screen } from '@testing-library/preact';
import { act } from 'preact/test-utils';
import { boot } from './helpers';
import { t } from '../../src/strings';
import { addMissing } from '../../src/data/accountShop';
import type { Ticket } from '../../src/data/types';

/** 60 open tickets; ticket i is due on day i, so the 51st to 60th are on the second page. Ticket 55 is "Blue coat". */
async function sixty(online = true) {
  const b = await boot('/', async (work, repo) => {
    const first = await work.newTicket({ garment: 'trousers', label: 'Navy suit', dueDate: '2026-12-01', rush: false });
    await repo.deleteTicket(first.id);
    for (let i = 1; i <= 60; i++) {
      const day = new Date(Date.UTC(2026, 11, 1) + i * 86_400_000).toISOString().slice(0, 10);
      await repo.saveTicket({ ...first, id: first.id.slice(0, 23) + String(i).padStart(3, '0'), number: `N${String(i).padStart(3, '0')}`, dueDate: day, label: i === 55 ? 'Blue coat' : `Suit ${i}` });
    }
  }, { online });
  await act(async () => { b.app.go('/queue'); });
  return b;
}

const cards = () => screen.queryAllByText(/^(Suit \d+|Blue coat)$/);
const type = async (q: string) => act(async () => { fireEvent.input(screen.getByRole('searchbox', { name: t('s2.search') }), { target: { value: q } }); });
const press = async (name: string) => act(async () => { fireEvent.click(screen.getByRole('button', { name })); await new Promise((r) => setTimeout(r, 20)); });

describe('S2 pages and Search all tickets (16.A15)', () => {
  it('shows 50, and Load 50 more shows the rest', async () => {
    await sixty();
    expect(cards()).toHaveLength(50);
    await press(t('s2.loadMore'));
    expect(cards()).toHaveLength(60);
    expect(screen.queryByRole('button', { name: t('s2.loadMore') })).toBeNull();
  });

  it('a search looks in the loaded page first; Search all tickets finds a later one', async () => {
    await sixty();
    await type('blue');
    expect(cards()).toHaveLength(0);
    await press(t('s2.searchAll'));
    expect(screen.getByText('Blue coat')).toBeTruthy();
  });

  it('with signal, Search all tickets asks the account for the words typed', async () => {
    const b = await sixty(true);
    const asked: string[] = [];
    b.app.searchAccount = async (q) => { asked.push(q); };
    await type('blue');
    await press(t('s2.searchAll'));
    expect(asked).toEqual(['blue']);
    expect(screen.queryByText(t('s2.searchOffline'))).toBeNull();
  });

  it('with no signal it says it searches this device only and asks nothing', async () => {
    const b = await sixty(false);
    const asked: string[] = [];
    b.app.searchAccount = async (q) => { asked.push(q); };
    await type('blue');
    await press(t('s2.searchAll'));
    expect(asked).toEqual([]);
    expect(screen.getByText(t('s2.searchOffline'))).toBeTruthy();
    expect(screen.getByText('Blue coat')).toBeTruthy();
  });
});

describe('addMissing', () => {
  it('adds only matching tickets this device does not have, with their fittings and versions', async () => {
    const b = await boot('/');
    const here = await b.work.newTicket({ garment: 'trousers', label: 'Blue suit', dueDate: '2026-12-01', rush: false });
    const there: Ticket = { ...here, id: here.id.slice(0, 24) + 'C1', number: 'C001', label: 'Blue coat' };
    const other: Ticket = { ...here, id: here.id.slice(0, 24) + 'C2', number: 'C002', label: 'Grey coat' };
    const loaded: string[] = [];
    const n = await addMissing(b.repo, 'blue', {
      tickets: async () => [here, there, other],
      fittings: async (id) => { loaded.push(id); return []; },
      versions: async () => [],
    });
    expect(n).toBe(1);
    expect(b.repo.ticket(there.id)?.label).toBe('Blue coat');
    expect(b.repo.ticket(other.id)).toBeUndefined();
    expect(loaded).toEqual([there.id]);
  });
});
