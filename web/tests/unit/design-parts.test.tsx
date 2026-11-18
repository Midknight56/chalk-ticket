// Design batch (DESIGN-BRIEF-MOBBIN 18 Nov, spec C 11b): the shared parts (price rows, status pill, bottom button,
// list card) and the three screens built on them. Layout only; the words and the data are the spec's.
import { describe, expect, it, vi } from 'vitest';
import { fireEvent, render, screen, waitFor, within } from '@testing-library/preact';
import { boot } from './helpers';
import { seed } from '../../src/dev/seed';
import { t } from '../../src/strings';
import { money } from '../../src/ui/format';
import { BottomBar, PriceRows, StatusPill } from '../../src/ui/parts';

async function seeded(path: (s: Awaited<ReturnType<typeof seed>>) => string) {
  let s!: Awaited<ReturnType<typeof seed>>;
  const b = await boot('/queue', async (work, repo) => { s = await seed({ work, repo }); });
  window.location.hash = path(s);
  return { ...b, s };
}

describe('shared parts', () => {
  it('price rows: label left, amount right, then a ruled bold total row', () => {
    render(<PriceRows currency="USD" rows={[['Subtotal', 5000], ['Tax', 400]]} total={['Total', 5400]} />);
    const rows = screen.getAllByRole('row');
    expect(rows.map((r) => r.textContent)).toEqual(['Subtotal$50.00', 'Tax$4.00', 'Total$54.00']);
    expect(rows[2]!.className).toContain('total');
  });
  it('the status pill shows the state word with its own colour class', () => {
    render(<StatusPill state="ready" />);
    const pill = screen.getByText(t('state.ready'));
    expect(pill.className).toContain('pill');
    expect(pill.className).toContain('pill-ready');
  });
  it('the bottom button bar holds one main action', () => {
    render(<BottomBar><button type="button" class="btn main">Go</button></BottomBar>);
    expect(screen.getByRole('button', { name: 'Go' }).parentElement!.className).toContain('bottom-bar');
  });
});

describe('screens', { timeout: 20_000 }, () => {
  it('ticket list: the card shows the customer and the approved total at the top right', async () => {
    const { s, repo } = await seeded(() => '/queue');
    const v = repo.versions(s.approved.id).find((x) => x.id === s.approved.currentVersionId)!;
    await waitFor(() => expect(screen.getAllByTestId('ticket-card').length).toBeGreaterThan(0));
    const card = screen.getAllByTestId('ticket-card').find((c) => c.textContent!.includes(s.approved.number))!;
    const name = repo.customer(s.approved.customerRef!)!.name;
    expect(within(card).getByText(name)).toBeTruthy();
    expect(within(card).getByTestId('card-amount').textContent).toBe(money(v.totalMinor, v.currency));
    expect(within(card).getByText(t(`state.${s.approved.state}`)).className).toContain('pill');
  });
  it('ticket detail: status pill first, then Now, then the price rows, then fittings', async () => {
    const { s } = await seeded((x) => `/t/${x.approved.id}`);
    await waitFor(() => expect(screen.getByTestId('garment-map')).toBeTruthy());
    const heads = screen.getAllByRole('heading', { level: 2 }).map((h) => h.textContent);
    expect(heads.indexOf(t('s4.price'))).toBe(heads.indexOf(t('s4.now')) + 1);
    expect(heads.indexOf(t('s4.price'))).toBeLessThan(heads.indexOf(t('s4.fittings')));
    expect(screen.getByText(t(`state.${s.approved.state}`)).className).toContain('pill');
    expect(screen.getAllByRole('row').at(-1)!.className).toContain('total');
  });
  it('customer copy: one main Share button in the bottom bar shares the copy; Print stays', async () => {
    const share = vi.fn(async () => {});
    Object.defineProperty(navigator, 'share', { value: share, configurable: true });
    const { s } = await seeded((x) => `/t/${x.approved.id}/copy`);
    await waitFor(() => expect(screen.getByTestId('copy')).toBeTruthy());
    const btn = screen.getByRole('button', { name: t('common.share') });
    expect(btn.className).toContain('main');
    expect(btn.closest('.bottom-bar')).toBeTruthy();
    expect(screen.getByRole('button', { name: t('common.print') }).className).not.toContain('main');
    fireEvent.click(btn);
    await waitFor(() => expect(share).toHaveBeenCalled());
    const arg = (share.mock.calls[0] as unknown as [{ title: string; text: string }])[0];
    expect(arg.text).toContain(s.approved.number);
    expect(arg.text).toContain(screen.getByTestId('copy').querySelector('tbody td')!.textContent!);
    delete (navigator as { share?: unknown }).share;
  });
});

describe('a button that is off (no grey, with its reason)', { timeout: 20_000 }, () => {
  it('Approve on an approved ticket says why, tied to the button', async () => {
    await seeded((x) => `/t/${x.approved.id}`);
    await waitFor(() => expect(screen.getByTestId('garment-map')).toBeTruthy());
    const btn = screen.getByRole('button', { name: t('s4.approve') }) as HTMLButtonElement;
    expect(btn.disabled).toBe(true);
    const why = document.getElementById(btn.getAttribute('aria-describedby') ?? '-');
    expect(why?.textContent).toBe(t('s4.why.approved'));
  });
  it('the off style keeps full strength ink words on paper, not a faded copy', async () => {
    const css = (await import('node:fs')).readFileSync('src/ui/theme.css', 'utf8');
    const rule = css.match(/\.btn:disabled \{([^}]*)\}/)![1]!;
    expect(rule).not.toMatch(/opacity: 0\./);
    expect(rule).toContain('color: var(--inkSoft)');
    expect(rule).toContain('background: var(--paper)');
  });
});
