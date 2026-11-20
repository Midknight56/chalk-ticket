// Older shops (spec line 3497: "Open it" keeps the guest workspace on the device, unselected). 20 Nov: on his Pixel the
// tickets were kept as a file that no screen could open. Now Settings lists each kept shop with its date and ticket
// count, shows its tickets, and can put it back in use, keeping the shop in use first so nothing is lost either way.
import { beforeEach, describe, expect, it } from 'vitest';
import { fireEvent, screen, waitFor } from '@testing-library/preact';
import { act } from 'preact/test-utils';
import { boot } from './helpers';
import { t } from '../../src/strings';
import { createLinkFlow, type ShopTree } from '../../src/data/accountShop';

const PREFIX = 'chalk-ticket.archive.';
let n = 0;
const keys = () => Object.keys(localStorage).filter((k) => k.startsWith(PREFIX));

beforeEach(() => { for (const k of keys()) localStorage.removeItem(k); });

async function afterOpenIt() {
  const b = await boot('/settings', async (w) => {
    await w.newTicket({ garment: 'trousers', label: 'Navy trousers', dueDate: '2026-11-20', rush: false });
    await w.newTicket({ garment: 'jacket', label: 'Grey jacket', dueDate: '2026-11-21', rush: false });
  });
  const mine = b.repo.tickets()[0]!;
  const guestName = b.repo.shop()!.shopName;
  const theirs: ShopTree = { shop: { ...b.repo.shop()!, shopId: '01JZZZZZZZZZZZZZZZZZZZZZZZ', shopName: 'Account shop' }, tickets: [{ ...mine, id: mine.id.slice(0, -1) + (mine.id.endsWith('Z') ? 'Y' : 'Z'), number: 'B001', label: 'Blue coat' }], fittings: {}, versions: {}, priceRows: [] };
  const synced: string[] = [];
  const flow = createLinkFlow({
    repo: b.repo, linkGoogle: async () => ({ kind: 'inUse', credential: 'cred' }), signInWith: async () => 'uid-account', peekTree: async () => theirs,
    // As firebase.ts keeps it: one localStorage key per kept shop.
    archive: async (json) => { localStorage.setItem(`${PREFIX}${1_763_600_000_000 + n++}`, json); },
    archives: () => keys().map((key) => ({ key, json: localStorage.getItem(key)! })),
    removeArchive: (key: string) => localStorage.removeItem(key),
    stopSync: () => undefined, startSync: (uid: string) => { synced.push(uid); }, count: () => undefined,
  } as Parameters<typeof createLinkFlow>[0]);
  await act(async () => { b.app.link.value = flow; });
  await act(async () => { fireEvent.click(screen.getByRole('button', { name: t('s15.link') })); });
  const open = await screen.findByRole('button', { name: t('s21.openIt') });
  await act(async () => { fireEvent.click(open); });
  await waitFor(() => expect(b.repo.tickets().map((x) => x.label)).toEqual(['Blue coat']));
  return { b, synced, guestName };
}

describe('Older shops', () => {
  it('Open it keeps this device\'s tickets where Settings shows them, and they can be put back in use', async () => {
    const { b, synced, guestName } = await afterOpenIt();
    await act(async () => { fireEvent.click(screen.getByRole('button', { name: 'Older shops' })); });
    const row = screen.getByRole('button', { name: /2 tickets$/ });
    await act(async () => { fireEvent.click(row); });
    // Read only first: its tickets show, nothing has changed yet.
    expect(screen.getByText(/Navy trousers/)).toBeTruthy();
    expect(screen.getByText(/Grey jacket/)).toBeTruthy();
    expect(b.repo.tickets().map((x) => x.label)).toEqual(['Blue coat']);
    expect(screen.getByText('The shop in use now is saved in Older shops first. Then this one opens, and its tickets go to the account you use now.')).toBeTruthy();
    await act(async () => { fireEvent.click(screen.getByRole('button', { name: 'Use this shop here' })); });
    await waitFor(() => expect(b.repo.tickets().map((x) => x.label).sort()).toEqual(['Grey jacket', 'Navy trousers']));
    // The shop that was in use is kept first; the one put back is no longer listed.
    expect(keys()).toHaveLength(1);
    expect(JSON.parse(localStorage.getItem(keys()[0]!)!).tickets.map((x: { label: string }) => x.label)).toEqual(['Blue coat']);
    expect(synced.at(-1), 'sync starts again for the account in use').toBe('uid-account');
    // The account's shop keeps its id (the rules refuse a change); the kept shop's name comes back.
    expect(b.repo.shop()!.shopId).toBe('01JZZZZZZZZZZZZZZZZZZZZZZZ');
    expect(b.repo.shop()!.shopName).toBe(guestName);
  });

  it("Use an existing shop says where this device's tickets go", async () => {
    await boot('/settings');
    expect(screen.getByText("This device's tickets are saved in Older shops. Then that shop opens.")).toBeTruthy();
  });
});
