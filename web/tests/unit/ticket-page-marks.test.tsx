// T-46 on web (spec C): the printed job ticket page says "CUT" and "DO NOT CUT. TURN UP." on the right lines, with the
// ticket number and "v2 · code"; an out of date ticket shows its band and Print and Save as PDF are off.
import { describe, expect, it, vi } from 'vitest';
import { fireEvent, screen, waitFor } from '@testing-library/preact';
import { boot } from './helpers';
import { seed } from '../../src/dev/seed';
import { t } from '../../src/strings';

type Seeded = Awaited<ReturnType<typeof seed>>;
async function open(pick: (s: Seeded) => string) {
  let s!: Seeded;
  const b = await boot('/queue', async (work, repo) => { s = await seed({ work, repo }); });
  const id = pick(s);
  const vid = b.repo.ticket(id)!.currentVersionId!;
  window.location.hash = `/t/${id}/v/${vid}`;
  await waitFor(() => screen.getByRole('button', { name: t('common.print') }));
  return { ...b, id, v: b.repo.versions(id).find((x) => x.id === vid)! };
}
const printed = () => (document.querySelector('[data-testid="ticket-print"]') as HTMLElement | null)?.shadowRoot?.innerHTML ?? '';

describe('T-46 the job ticket page', { timeout: 20_000 }, () => {
  it('a cut line prints CUT, with the ticket number and the version and code', async () => {
    const print = vi.spyOn(window, 'print').mockImplementation(() => {});
    const { v } = await open((s) => s.approved.id);
    fireEvent.click(screen.getByRole('button', { name: t('common.print') }));
    const html = printed();
    const cuts = v.lines.filter((l) => l.cut === 'cut').length;
    expect(cuts).toBeGreaterThan(0);
    expect(html.match(new RegExp(`<span class="cut">${t('s10.cutMark')}</span>`, 'g'))?.length).toBe(cuts);
    expect(html).not.toContain('<span class="turn">');
    expect(html).toContain(`<p class="number mono">${v.ticketSnapshot.number}</p>`);
    expect(html).toContain(`<p class="mono">v${v.n} · ${v.code}</p>`);
    print.mockRestore();
  });
  it('a turn up line prints DO NOT CUT. TURN UP.', async () => {
    const print = vi.spyOn(window, 'print').mockImplementation(() => {});
    const { v } = await open((s) => s.ready.id);
    fireEvent.click(screen.getByRole('button', { name: t('common.print') }));
    const html = printed();
    const turns = v.lines.filter((l) => l.cut === 'turn_up').length;
    expect(turns).toBeGreaterThan(0);
    expect(html.match(/<span class="turn">DO NOT CUT\. TURN UP\.<\/span>/g)?.length).toBe(turns);
    print.mockRestore();
  });
  it('an out of date ticket shows its band, and Print and Save as PDF are off', async () => {
    const print = vi.spyOn(window, 'print').mockImplementation(() => {});
    await open((s) => s.outOfDate.id);
    expect(screen.getByRole('alert').textContent).toContain(t('s10.outOfDate'));
    const p = screen.getByRole('button', { name: t('common.print') }) as HTMLButtonElement;
    const pdf = screen.getByRole('button', { name: t('s10.pdf') }) as HTMLButtonElement;
    expect(p.disabled).toBe(true);
    expect(pdf.disabled).toBe(true);
    fireEvent.click(p);
    expect(print).not.toHaveBeenCalled();
    expect(printed()).toBe('');
    print.mockRestore();
  });
});
