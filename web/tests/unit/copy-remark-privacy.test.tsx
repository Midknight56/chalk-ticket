// R-17 (spec 16.A6, E14; D8): the customer copy (C7) sends only the code built sentences of the version. A remark in
// the note that names a person, the customer's name (even with Include customer name on), the ticket number and the
// prices never enter the model request. The Android twin is CopyRemarkPrivacyTest.
import { describe, expect, it, vi } from 'vitest';
import { fireEvent, render, screen } from '@testing-library/preact';
import { act } from 'preact/test-utils';
import { t } from '../../src/strings';

describe('R-17 the customer copy request', () => {
  it('holds the line sentences and never a remark, the name, the ticket number or a price', async () => {
    const { createFakeBackend } = await import('@kit/testing');
    const { createMemoryStore } = await import('@kit/index');
    const { createRepo } = await import('../../src/data/repo');
    const { createWork } = await import('../../src/data/work');
    const { makeApp } = await import('../../src/app/app');
    const { startAi } = await import('../../src/ai/setup');
    const { Root } = await import('../../src/app/Root');
    localStorage.clear();
    const repo = await createRepo(createMemoryStore());
    const work = createWork(repo, { now: () => new Date('2026-11-17T16:00:00.000Z'), pickNumber: () => 27 });
    await work.startShop({ unit: 'cm', currency: 'USD' });
    await work.savePrice({ label: 'Hem', garment: 'trousers', part: 'leg_hem', op: 'shorten', priceMinor: 1725, chargeScope: 'each_side' });
    await work.savePrice({ label: 'Waist', garment: 'trousers', part: 'waist', op: 'take_in', priceMinor: 2350, chargeScope: 'whole_garment' });
    let tk = await work.newTicket({ garment: 'trousers', label: 'Navy suit', dueDate: '2026-11-24', rush: false, customer: { name: 'Dana Reyes', phone: '555 0142' } });
    const note = 'Shorten left leg 2 cm. Take in waist 3 cm. Marta Quinn will collect it on Friday.';
    let f = work.newFitting(tk, note);
    const cl = f.review.clauses;
    const at = (q: string) => cl.find((c) => note.indexOf(q) >= c.start && note.indexOf(q) < c.end)!;
    f = work.putLine(f, { part: 'leg_hem', op: 'shorten', side: 'left', amount: 2, unit: 'cm', basis: 'unstated', quoteStart: at('Shorten').start, quoteEnd: at('Shorten').end });
    f = work.putLine(f, { part: 'waist', op: 'take_in', side: 'none', amount: 3, unit: 'cm', basis: 'total', quoteStart: at('Take in').start, quoteEnd: at('Take in').end });
    f = work.markRemark(f, at('Marta').id);
    await work.confirm(tk, f);
    tk = repo.ticket(tk.id)!;
    for (const l of work.stateLines(tk.id)) if (l.op === 'shorten') { await work.setCut(tk, l, 'cut'); tk = repo.ticket(tk.id)!; }
    await work.approve(tk, work.approvalDraft(tk), { agreed: true });
    tk = repo.ticket(tk.id)!;

    const app = makeApp(repo, work, { online: true });
    const backend = createFakeBackend();
    backend.setDeviceState('unavailable');
    const setup = startAi(app, { backend, source: { fetchAndActivate: async () => true, getString: (k: string) => (k === 'cloud_enabled' ? 'true' : undefined), hasFetched: () => true } });
    await vi.waitFor(() => expect(app.cloudAllowed.value).toBe(true));
    void setup;
    app.consent.subscribe((c) => { if (c) c.answer('send'); });

    window.location.hash = `/t/${tk.id}/copy`;
    await act(async () => { render(<Root />); });
    const nameSwitch = await screen.findByRole('switch', { name: t('s10.includeName') });
    await act(async () => { fireEvent.click(nameSwitch); });
    await act(async () => { fireEvent.click(screen.getByRole('button', { name: t('lang.es') })); });
    await vi.waitFor(() => expect(backend.calls.length).toBeGreaterThan(0), { timeout: 2000 });

    const sent = JSON.stringify(backend.calls);
    const v = repo.versions(tk.id).find((x) => x.id === tk.currentVersionId)!;
    for (const l of v.lines.filter((x) => !x.remark)) expect(sent).toContain(l.sentence);
    for (const bad of ['Marta', 'Quinn', 'Friday', 'Dana', 'Reyes', '555 0142', tk.number, '17.25', '1725', '23.50', '2350', '$']) {
      expect(sent, `the copy request holds "${bad}"`).not.toContain(bad);
    }
  });
});
