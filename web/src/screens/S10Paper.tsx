// S10. Job ticket: the paper that goes on the garment. Everything comes from the version, never the live ticket.
import { useRef, useState } from 'preact/hooks';
import { useApp } from '../app/app';
import { printTicket, ticketHtml } from '../print/ticketPrint';
import { t } from '../strings';
import { Empty, Switch, TopBar } from '../ui/parts';
import { dueText, money, timeText } from '../ui/format';
import { amountText } from '@shared/logic/units';
import parts from '@shared/rules/parts.json';
import ops from '@shared/rules/ops.json';
import type { VersionLine } from '../data/types';

const PART = parts.parts as Record<string, { shown: string }>;
const OPS = ops.ops as Record<string, { shown: string }>;

function cell(l: VersionLine) {
  const amt = l.nm !== undefined && l.unit ? amountText(l.nm, l.unit) : '';
  return `${OPS[l.op]?.shown ?? l.op}${amt ? ` ${amt}` : ''}`;
}

export function S10Paper({ id, vid }: { id: string; vid: string }) {
  // Spec 16.A15: only "Print dialog opened", never "printed".
  const [opened, setOpened] = useState(false);
  const a = useApp();
  const tk = a.repo.ticket(id);
  const v = tk ? a.repo.versions(id).find((x) => x.id === vid) : undefined;
  const [checked] = useState(() => a.work.stamp());
  // 16.A4: the customer name prints only after this switch, in this print step; off each time the paper opens.
  const [includeName, setIncludeName] = useState(false);
  const box = useRef<HTMLDivElement>(null);
  if (!tk || !v) return <><TopBar title={t('s10.title')} /><div class="page"><Empty><p>{t('s4.error')}</p></Empty></div></>;
  const s = v.ticketSnapshot;
  const out = v.id !== tk.currentVersionId || tk.stale;
  const forked = a.work.forkOf(tk).forked;
  const held = out || forked; // 16.A9: a fork blocks Start work, Mark ready and printing the current ticket
  const customer = includeName && tk.customerRef ? a.repo.customer(tk.customerRef) : undefined;
  // C12: Print and Save as PDF print the one shared ticket page, filled from the snapshot.
  // T-46: an out of date or forked ticket never prints, even from a click event that reaches the off button.
  const print = () => { if (!held && box.current) setOpened(printTicket(a, box.current, ticketHtml(a, tk, v, { includeName, checked }))); };
  const byPart = new Map<string, VersionLine[]>();
  for (const l of v.lines) byPart.set(l.part, [...(byPart.get(l.part) ?? []), l]);
  const sr = v.secondReader === 'agreed' ? t('s10.sr.agrees') : v.secondReader === 'differs' ? t('s10.sr.differs') : t('s10.sr.notRun');
  const canShare = typeof navigator !== 'undefined' && 'share' in navigator;
  const next = tk.state === 'approved' ? ['in_work', 's10.startWork'] : tk.state === 'in_work' ? ['ready', 's10.markReady'] : tk.state === 'ready' ? ['pickup', 's10.pickedUp'] : null;

  return (
    <>
      <TopBar title={t('s10.title')} back={`/t/${id}`} />
      <div class="page">
        {out && (
          <div class="band" role="alert"><span>{t('s10.outOfDate')}</span>
            <button type="button" class="btn" onClick={() => a.go(`/t/${id}/approve`)}>{t('s10.approveAgain')}</button></div>
        )}
        {forked && (
          <div class="band" role="alert"><span>{t('s4.fork')}</span>
            <button type="button" class="btn" onClick={() => a.go(`/t/${id}/choose`)}>{t('s20.title')}</button></div>
        )}
        <div class="ticket-print" data-testid="ticket-print" ref={box} />
        <article class="card paper" data-testid="paper">
          <div class="big-num mono num-paper">{s.number}</div>
          <p><strong>{t(`garment.${s.garment}`)}</strong>{s.label ? ` · ${s.label}` : ''}{s.rush ? ` · ${t('s3.rush')}` : ''}</p>
          <p>{t('s3.due')}: <strong>{dueText(s.dueDate)}</strong></p>
          {customer && <p>{customer.name}</p>}
          <div class="table-wrap">
            <table class="paper-table">
              <thead><tr><th>{t('s13.col.part')}</th><th>{t('s10.right')}</th><th>{t('s10.left')}</th><th /></tr></thead>
              <tbody>
                {[...byPart].flatMap(([part, ls]) => ls.map((l, i) => (
                  <tr key={`${part}${i}`}>
                    <td>{i === 0 ? PART[part]?.shown : ''}</td>
                    {l.side === 'left' ? <><td /><td class="mono">{cell(l)}</td></>
                      : l.side === 'right' ? <><td class="mono">{cell(l)}</td><td /></>
                        : <td class="mono" colSpan={2}>{cell(l)}</td>}
                    <td>{l.cut === 'cut' ? <strong class="cutmark">{t('s10.cutMark')}</strong> : l.cut === 'turn_up' ? <strong>{t('s10.noCut')}</strong> : ''}</td>
                  </tr>
                )))}
              </tbody>
            </table>
          </div>
          {v.remarks.length > 0 && <div class="stack tight"><h3>{t('s10.notes')}</h3>{v.remarks.map((r, i) => <p key={i}>{r}</p>)}</div>}
          <p class="mono">{t('s10.version', { n: v.n, code: v.code })}</p>
          <p class="mono soft tiny whole-value">{v.id}</p>
          <p class="soft">{t('s10.approvedAt', { time: timeText(v.approvedAt) })}</p>
          {!v.customerAgreedAt && <p>{t('s10.noAgreement')}</p>}
          <p>{t('s10.sr', { state: sr })}</p>
          <p class="amount">{t('s4.total')}: {money(v.totalMinor, v.currency)}</p>
          <p class="soft">{t('s10.lastChecked', { time: timeText(checked) })}</p>
          {!a.online.value && <p class="err">{t('s10.offline')}</p>}
          {a.offlineApprovals.value.includes(v.id) && <p class="err">{t('s10.offlineApproval')}</p>}
        </article>
        {tk.customerRef && <div class="no-print"><Switch label={t('s10.includeName')} checked={includeName} onChange={setIncludeName} /></div>}
        <div class="row no-print">
          <button type="button" class="btn main" disabled={held} onClick={print}>{t('common.print')}</button>
          <button type="button" class="btn" disabled={held} onClick={print}>{t('s10.pdf')}</button>
          {canShare && <button type="button" class="btn" onClick={() => navigator.share({ title: `${t('app.name')} ${s.number}`, text: v.lines.map((l) => l.sentence).join('\n') }).catch(() => {})}>{t('common.share')}</button>}
          {next && !held && (
            <button type="button" class="btn" onClick={() => (next[0] === 'pickup' ? a.go(`/t/${id}/pickup`) : a.work.setState(tk, next[0] as 'in_work' | 'ready'))}>{t(next[1])}</button>
          )}
          <button type="button" class="btn" onClick={() => a.go(`/t/${id}/copy`)}>{t('s9.copy')}</button>
        </div>
        {opened && <p class="help no-print" role="status">{t('s10.printOpened')}</p>}
      </div>
    </>
  );
}
