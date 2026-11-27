// C12 on web: Print fills the one job ticket page (shared/ticket-template/ticket.html) and prints it. The page comes from
// the version's ticketSnapshot, never the live ticket (W2). The customer name is printed only after "Include customer
// name" is switched on in this print step; it is off each time (A3, spec 16.A4), and Settings has no such switch.
import { describe, expect, it, vi } from 'vitest';
import { fireEvent, screen, waitFor } from '@testing-library/preact';
import { boot } from './helpers';
import { seed } from '../../src/dev/seed';
import { t } from '../../src/strings';
import { ticketData, ticketHtml } from '../../src/print/ticketPrint';

async function paper() {
  let s!: Awaited<ReturnType<typeof seed>>;
  const b = await boot('/queue', async (work, repo) => { s = await seed({ work, repo }); });
  const vid = b.repo.ticket(s.approved.id)!.currentVersionId!;
  window.location.hash = `/t/${s.approved.id}/v/${vid}`;
  await waitFor(() => screen.getByRole('button', { name: t('common.print') }));
  return { ...b, s, vid };
}
const printed = () => (document.querySelector('[data-testid="ticket-print"]') as HTMLElement | null)?.shadowRoot?.innerHTML ?? '';

describe('C12 the shared job ticket page on web', { timeout: 20_000 }, () => {
  it('Print prints the filled ticket page with the ticket number, the version and every line', async () => {
    const print = vi.spyOn(window, 'print').mockImplementation(() => {});
    const { repo, s, vid } = await paper();
    const v = repo.versions(s.approved.id).find((x) => x.id === vid)!;
    expect(screen.getByText(t('s10.version', { n: v.n, code: v.code }))).toBeTruthy();
    expect(screen.queryByText(vid)).toBeNull();
    fireEvent.click(screen.getByRole('button', { name: t('common.print') }));
    expect(print).toHaveBeenCalledTimes(1);
    const html = printed();
    expect(html).toContain(`<p class="number mono">${v.ticketSnapshot.number}</p>`);
    expect(html).toContain(t('s10.version', { n: v.n, code: v.code }));
    expect(html).not.toContain(vid);
    expect(html.match(/<div class="row"><span class="c part">/g)?.length).toBe(v.lines.length);
    print.mockRestore();
  });
  it('the customer name is off each time, and on only after the switch in the print step', async () => {
    const print = vi.spyOn(window, 'print').mockImplementation(() => {});
    await paper();
    const sw = screen.getByRole('switch', { name: t('s10.includeName') }) as HTMLInputElement;
    expect(sw.checked).toBe(false);
    fireEvent.click(screen.getByRole('button', { name: t('common.print') }));
    expect(printed()).not.toContain('Ana Ruiz');
    fireEvent.click(sw);
    fireEvent.click(screen.getByRole('button', { name: t('common.print') }));
    expect(printed()).toContain('<p class="customer">Ana Ruiz</p>');
    print.mockRestore();
  });
  it('the page data comes from the version snapshot, not the live ticket', async () => {
    const b = await paper();
    const tk = b.repo.ticket(b.s.approved.id)!;
    const v = b.repo.versions(tk.id).find((x) => x.id === b.vid)!;
    const d = ticketData(b.app, { ...tk, number: 'LIVE-9', label: 'Live label', dueDate: '2030-01-01' }, v, { includeName: false, checked: v.approvedAt });
    expect(d.number).toBe(v.ticketSnapshot.number);
    expect(d.label).toBe(v.ticketSnapshot.label);
    expect(d.due).not.toContain('2030');
    expect(d.customer).toBeUndefined();
  });
  it('R-41 HTML in a label, a remark or a read answer prints as text', async () => {
    const b = await paper();
    const tk = b.repo.ticket(b.s.approved.id)!;
    const v0 = b.repo.versions(tk.id).find((x) => x.id === b.vid)!;
    const odd = { ...v0.lines[0], part: '<i>p</i>' as never, op: '<b onclick=x>op</b>' as never };
    const v = { ...v0, ticketSnapshot: { ...v0.ticketSnapshot, label: 'Navy <suit> & co' }, remarks: ['<img src=x onerror=y>'], lines: [odd] };
    const html = ticketHtml(b.app, tk, v, { includeName: false, checked: v.approvedAt });
    expect(html).toContain('Navy &lt;suit&gt; &amp; co');
    expect(html).toContain('&lt;img src=x onerror=y&gt;');
    expect(html).toContain('&lt;b onclick=x&gt;op&lt;/b&gt;');
    expect(html).toContain('&lt;i&gt;p&lt;/i&gt;');
    for (const raw of ['<suit>', '<img', '<b onclick', '<i>']) expect(html).not.toContain(raw);
  });
  it('Settings has no print name switch any more', async () => {
    await boot('/settings');
    expect(screen.queryByRole('switch', { name: t('s15.printName') })).toBeNull();
  });
});
