// Test builds only (VITE_TEST_MODEL=1): fixed sample records, written through the real actions, so the layout
// gate, the e2e runs and the captures can open every screen in every state. Never in a release build.
import type { App } from '../app/app';
import type { FittingRec, Ticket } from '../data/types';
import type { LineInput } from '../data/work';

type Spec = Omit<LineInput, 'quoteStart' | 'quoteEnd'> & { quote: string };

export interface Seeded { approved: Ticket; outOfDate: Ticket; draft: Ticket; ready: Ticket; draftFitting: FittingRec; versionId: string }

/**
 * The shop's three price rows, each added once: the layout gate seeds every route into the same browser storage, and a
 * second copy of a row is a price tie (16.A5) that blocks approval.
 */
export async function seedPrices(app: Pick<App, 'work' | 'repo'>): Promise<void> {
  const { work, repo } = app;
  const have = new Set(repo.priceRows().map((r) => r.label));
  const rows: Parameters<typeof work.savePrice>[0][] = [
    { label: 'Hem, each leg', garment: 'trousers', part: 'leg_hem', op: 'shorten', priceMinor: 1500, chargeScope: 'each_side' },
    { label: 'Take in waist', garment: 'any', part: 'waist', op: 'take_in', priceMinor: 2000, chargeScope: 'whole_garment' },
    { label: 'Dress hem', garment: 'dress', part: 'hem', op: 'shorten', priceMinor: 3000, chargeScope: 'whole_garment' },
  ];
  for (const r of rows) if (!have.has(r.label)) await work.savePrice(r);
}

export async function seed(app: Pick<App, 'work' | 'repo'>): Promise<Seeded> {
  const { work, repo } = app;
  await work.updateShop({ shopName: 'Ruiz Alterations', taxPct: 8, rushPct: 25 });
  await seedPrices(app);

  async function fitting(tk: Ticket, note: string, specs: Spec[], confirm = true): Promise<FittingRec> {
    let f = work.newFitting(repo.ticket(tk.id)!, note);
    for (const s of specs) {
      const at = f.noteText.indexOf(s.quote);
      f = work.putLine(f, { ...s, quoteStart: at, quoteEnd: at + s.quote.length });
    }
    if (confirm) await work.confirm(repo.ticket(tk.id)!, f);
    else await work.saveFitting(repo.ticket(tk.id)!, f);
    return repo.fittings(tk.id).find((x) => x.id === f.id)!;
  }

  // 1. Approved trousers with a customer: two fittings, a cut choice, an approved version.
  let a = await work.newTicket({ garment: 'trousers', label: 'Navy suit trousers', dueDate: '2026-11-20', rush: false, customer: { name: 'Ana Ruiz', phone: '555 0100' } });
  await fitting(a, 'Shorten left leg 2 cm. Take in waist 1.5 cm.', [
    { part: 'leg_hem', op: 'shorten', side: 'left', amount: 2, unit: 'cm', basis: 'unstated', quote: 'Shorten left leg 2 cm' },
    { part: 'waist', op: 'take_in', side: 'none', amount: 1.5, unit: 'cm', basis: 'unstated', quote: 'Take in waist 1.5 cm' },
  ]);
  await fitting(a, 'Shorten right leg 1 cm.', [
    { part: 'leg_hem', op: 'shorten', side: 'right', amount: 1, unit: 'cm', basis: 'unstated', quote: 'Shorten right leg 1 cm' },
  ]);
  a = repo.ticket(a.id)!;
  for (const l of work.stateLines(a.id)) if (l.op === 'shorten') { await work.setCut(repo.ticket(a.id)!, l, 'cut'); }
  a = repo.ticket(a.id)!;
  const v = await work.approve(a, work.approvalDraft(a), { agreed: true });

  // 2. Out of date: approved, then a later fitting.
  let b = await work.newTicket({ garment: 'skirt', label: 'Grey pencil skirt', dueDate: '2026-11-19', rush: true });
  await fitting(b, 'Take in waist 1 cm.', [{ part: 'waist', op: 'take_in', side: 'none', amount: 1, unit: 'cm', basis: 'unstated', quote: 'Take in waist 1 cm' }]);
  b = repo.ticket(b.id)!;
  await work.approve(b, work.approvalDraft(b), { agreed: false });
  await fitting(b, 'Take in waist 0.5 cm more.', [{ part: 'waist', op: 'take_in', side: 'none', amount: 0.5, unit: 'cm', basis: 'additional', quote: 'Take in waist 0.5 cm more' }]);

  // 3. A draft dress fitting with a line missing its side (a red pin) and a sentence with no line (a boxed clause).
  const c = await work.newTicket({ garment: 'dress', label: 'Green wedding guest dress', dueDate: '2026-11-24', rush: false });
  const draftFitting = await fitting(c, 'Shorten hem 4 cm. Take in the straps 1 cm. Customer wants it for Saturday.', [
    { part: 'hem', op: 'shorten', side: 'none', amount: 4, unit: 'cm', basis: 'unstated', quote: 'Shorten hem 4 cm' },
    { part: 'strap', op: 'take_in', side: 'none', amount: 1, unit: 'cm', basis: 'unstated', quote: 'Take in the straps 1 cm' },
  ], false);

  // 4. Ready for pickup, and 5. one picked up for History.
  let d = await work.newTicket({ garment: 'jacket', label: 'Black blazer', dueDate: '2026-11-16', rush: false });
  await fitting(d, 'Shorten sleeves 2 cm.', [{ part: 'sleeve_hem', op: 'shorten', side: 'both', amount: 2, unit: 'cm', basis: 'unstated', quote: 'Shorten sleeves 2 cm' }]);
  d = repo.ticket(d.id)!;
  for (const l of work.stateLines(d.id)) if (l.op === 'shorten') await work.setCut(repo.ticket(d.id)!, l, 'turn_up');
  await work.approve(repo.ticket(d.id)!, work.approvalDraft(repo.ticket(d.id)!), { agreed: true });
  await work.setState(repo.ticket(d.id)!, 'in_work');
  await work.setState(repo.ticket(d.id)!, 'ready');

  let e = await work.newTicket({ garment: 'jeans', label: 'Blue jeans', dueDate: '2026-11-10', rush: false });
  await fitting(e, 'Shorten both legs 3 cm.', [{ part: 'leg_hem', op: 'shorten', side: 'both', amount: 3, unit: 'cm', basis: 'unstated', quote: 'Shorten both legs 3 cm' }]);
  e = repo.ticket(e.id)!;
  for (const l of work.stateLines(e.id)) if (l.op === 'shorten') await work.setCut(repo.ticket(e.id)!, l, 'cut');
  await work.approve(repo.ticket(e.id)!, work.approvalDraft(repo.ticket(e.id)!), { agreed: true });
  await work.setState(repo.ticket(e.id)!, 'in_work');
  await work.setState(repo.ticket(e.id)!, 'ready');
  await work.pickUp(repo.ticket(e.id)!, 4000, 'Paid by card');

  return { approved: repo.ticket(a.id)!, outOfDate: repo.ticket(b.id)!, draft: repo.ticket(c.id)!, ready: repo.ticket(d.id)!, draftFitting, versionId: v.id };
}

/** Where each named screen lives in the seeded data. */
export function pathFor(s: Seeded, screen: string): string {
  const a = s.approved.id, b = s.outOfDate.id, c = s.draft.id, f = s.draftFitting.id;
  const map: Record<string, string> = {
    queue: '/queue', ticket: `/t/${a}`, ticketStale: `/t/${b}`, ticketDraft: `/t/${c}`, edit: `/t/${a}/edit`,
    note: `/t/${c}/note/${f}`, review: `/t/${c}/review/${f}`,
    compare: `/t/${a}/compare`, approve: `/t/${b}/approve`, paper: `/t/${a}/v/${s.versionId}`,
    paperOld: `/t/${b}/v/${s.outOfDate.currentVersionId}`, copy: `/t/${a}/copy`, pickup: `/t/${s.ready.id}/pickup`,
    history: '/history', prices: '/prices', ledger: '/ledger', settings: '/settings', about: '/about', sent: '/sent',
    customers: '/customers', more: '/more', model: '/model', new: '/new',
  };
  return map[screen] ?? '/queue';
}

/** The extra waist row of the "approve, price tie" route (16.A5). */
const TIE_ROW = 'Waist, quick';

export function installSeed(app: App) {
  // __chalkSeed('review') seeds and opens that screen; __chalkSeed('', { empty: true, path: '/prices' }) opens an empty shop.
  (globalThis as { __chalkSeed?: unknown }).__chalkSeed = async (screen = 'queue', o: { empty?: boolean; path?: string } = {}) => {
    if (!app.repo.shop()) await app.work.startShop({ unit: 'cm', currency: 'USD' });
    if (o.empty) { app.go(o.path ?? '/queue', true); return null; }
    const s = await seed(app);
    // The gate keeps storage between routes: the tie row belongs to "approve, price tie" only, or it blocks every
    // later approval with a price pick.
    if (screen !== 'approveTie') {
      for (const r of app.repo.priceRows()) if (r.label === TIE_ROW) await app.repo.deletePriceRow(r.id);
    }
    if (screen === 'approveTie') {
      // 16.A5: a second waist row as specific as "Take in waist", so S9 shows the price pick chips (the layout gate measures them).
      if (!app.repo.priceRows().some((r) => r.label === TIE_ROW)) {
        await app.work.savePrice({ label: TIE_ROW, garment: 'any', part: 'waist', op: 'take_in', priceMinor: 1800, chargeScope: 'whole_garment' });
      }
      app.go(pathFor(s, 'approve'), true);
      return s;
    }
    if (screen === 'approveDiffers') {
      // The skirt's last fitting as the second reader would leave it: a different meaning and a missing line.
      const tk = app.repo.ticket(s.outOfDate.id)!;
      const last = app.repo.fittings(tk.id).filter((f) => f.status === 'confirmed').pop()!;
      const at = new Date().toISOString();
      await app.work.saveFitting(tk, { ...last, secondReader: { status: 'differs', model: 'gemini-4-hydrogen', at, diffs: [
        { id: '01JDZZZZZZZZZZZZZZZZZZZZZ1', kind: 'meaning', key: 'waist', text: 'Reads a different meaning', quote: 'Take in waist 0.5 cm more', kept: false },
        { id: '01JDZZZZZZZZZZZZZZZZZZZZZ2', kind: 'missing', key: 'waist', text: 'Second reader did not find this line.', quote: 'Take in waist 0.5 cm more', kept: false },
      ] } });
      app.go(pathFor(s, 'approve'), true);
      return s;
    }
    app.go(o.path ?? pathFor(s, screen), true);
    return s;
  };
}
