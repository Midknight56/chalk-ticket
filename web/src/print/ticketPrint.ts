// C12: the job ticket page for web. The one page (shared/ticket-template/ticket.html) filled from the version's
// ticketSnapshot, never the live ticket, then printed with window.print() (the print dialog also saves the PDF).
// Android (ui/TicketPaper.kt ticketData) and iPhone build the same data object; shared/fixtures/ticket holds the golden.
import tpl from '@shared/ticket-template/ticket.html?raw';
import { fillTemplate } from '@shared/logic/template';
import { amountText } from '@shared/logic/units';
import parts from '@shared/rules/parts.json';
import ops from '@shared/rules/ops.json';
import { printPage, type App } from '../app/app';
import { t } from '../strings';
import { dueText, money, timeText } from '../ui/format';
import type { Ticket, VersionLine, VersionRec } from '../data/types';

const PART = parts.parts as Record<string, { shown: string }>;
const OPS = ops.ops as Record<string, { shown: string }>;

/** The work and amount of one line, as on S10: "Shorten 2.5 cm". */
export function lineCell(l: VersionLine): string {
  const amt = l.nm !== undefined && l.unit ? amountText(l.nm, l.unit) : '';
  return `${OPS[l.op]?.shown ?? l.op}${amt ? ` ${amt}` : ''}`;
}

export interface TicketPageOpts { includeName: boolean; checked: string }

/**
 * The second reader's line on the ticket, on screen and on paper. A version approved while the reading was still on
 * its way records "waiting"; the ticket then says what the reading of that fitting says now, so it never calls a
 * reading that is coming, or came, "not run". "Not run" stays for a reader that is off.
 */
export function secondReaderLine(a: App, ticketId: string, v: VersionRec): string {
  const read = a.repo.fittings(ticketId).find((f) => f.id === v.fittingId)?.secondReader;
  const now = v.secondReader === 'waiting' ? read?.status ?? 'waiting' : v.secondReader;
  if (now === 'failed') return t('s9.sr.failed');
  const state = { agreed: 's10.sr.agrees', differs: 's10.sr.differs', waiting: 's6.waitingCloud', off: 's10.sr.notRun' }[now];
  const line = t('s10.sr', { state: t(state) });
  // The last resort reads with the model of the first reading; the ticket says so.
  return read?.sameModel && (now === 'agreed' || now === 'differs') ? `${line}. ${t('s9.sr.sameModel')}` : line;
}

/** The one data object the page is filled from. Number, garment, label and due date come from the snapshot. */
export function ticketData(a: App, tk: Ticket, v: VersionRec, o: TicketPageOpts): Record<string, unknown> {
  const s = v.ticketSnapshot;
  const byPart = new Map<string, VersionLine[]>();
  for (const l of v.lines) byPart.set(l.part, [...(byPart.get(l.part) ?? []), l]);
  const rows = [...byPart].flatMap(([part, ls]) => ls.map((l, i) => ({
    part: i === 0 ? PART[part]?.shown ?? part : '',
    ...(l.side === 'left' ? { right: '', left: lineCell(l) } : l.side === 'right' ? { right: lineCell(l), left: '' } : { both: lineCell(l) }),
    ...(l.cut === 'cut' ? { cut: t('s10.cutMark') } : l.cut === 'turn_up' ? { turn: t('s10.noCut') } : {}),
  })));
  const customer = o.includeName && tk.customerRef ? a.repo.customer(tk.customerRef)?.name : undefined;
  return {
    lang: 'en',
    title: `${t('app.name')} ${s.number}`,
    number: s.number,
    garment: t(`garment.${s.garment}`),
    ...(s.label ? { label: s.label } : {}),
    ...(s.rush ? { rush: t('s3.rush') } : {}),
    dueLabel: t('s3.due'),
    due: dueText(s.dueDate),
    ...(customer ? { customer } : {}),
    colPart: t('s13.col.part'), colRight: t('s10.right'), colLeft: t('s10.left'),
    rows,
    ...(v.remarks.length ? { notesTitle: t('s10.notes'), notes: v.remarks } : {}),
    total: `${t('s4.total')}: ${money(v.totalMinor, v.currency)}`,
    version: t('s10.version', { n: v.n, code: v.code }),
    versionId: v.id,
    approved: t('s10.approvedAt', { time: timeText(v.approvedAt) }),
    ...(!v.customerAgreedAt ? { agreement: t('s10.noAgreement') } : {}),
    secondReader: secondReaderLine(a, tk.id, v),
    lastChecked: t('s10.lastChecked', { time: timeText(o.checked) }),
    ...(!a.online.value ? { offline: t('s10.offline') } : {}),
    ...(a.offlineApprovals.value.includes(v.id) ? { offlineApproval: t('s10.offlineApproval') } : {}),
  };
}

export const ticketHtml = (a: App, tk: Ticket, v: VersionRec, o: TicketPageOpts) => fillTemplate(tpl, ticketData(a, tk, v, o));

/**
 * Puts the filled page into the print-only box (its own shadow root, so the page's styles and the app's never mix),
 * prints, and takes the print mode off again. True when the print dialog opened.
 */
export function printTicket(a: App, host: HTMLElement, html: string): boolean {
  (host.shadowRoot ?? host.attachShadow({ mode: 'open' })).innerHTML = html;
  document.body.classList.add('printing-ticket');
  try { return printPage(a); } finally { document.body.classList.remove('printing-ticket'); }
}
