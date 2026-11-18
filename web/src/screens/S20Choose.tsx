// S20. Choose the current work (16.A9 step 4): a ticket changed on two devices shows each branch side by side.
// Nothing is chosen for the tailor and nothing is deleted. Back changes nothing.
import { useState } from 'preact/hooks';
import { useApp } from '../app/app';
import { t } from '../strings';
import { Empty, TopBar } from '../ui/parts';
import { sentenceFor } from '@shared/logic/sentences';

export function S20Choose({ id }: { id: string }) {
  const a = useApp();
  const [busy, setBusy] = useState(false);
  const tk = a.repo.ticket(id);
  const fork = tk ? a.work.forkOf(tk) : undefined;
  if (!tk || !fork?.forked) return <><TopBar title={t('s20.title')} back={`/t/${id}`} /><div class="page"><Empty><p>{t('s4.error')}</p></Empty></div></>;
  const fittings = a.repo.fittings(id);
  const branches = fork.heads.map((h) => ({ head: h, fitting: fittings.find((f) => f.id === h), lines: a.work.branchLines(tk, h).map((l) => sentenceFor(l)) }));
  const differs = (i: number) => branches[i]!.lines.filter((s) => branches.some((b, j) => j !== i && !b.lines.includes(s)));
  const pick = async (heads: string[]) => {
    if (busy) return;
    setBusy(true);
    try {
      const f = await a.work.mergeFitting(tk, heads);
      a.go(`/t/${id}/review/${f.id}`);
    } finally { setBusy(false); }
  };
  return (
    <>
      <TopBar title={t('s20.title')} back={`/t/${id}`} />
      <div class="page" data-testid="screen:S20">
        <div class="band" role="alert"><span>{t('s4.fork')}</span></div>
        {branches.map((b, i) => (
          <section class="card" key={b.head}>
            <h2>{t('s20.branch', { n: i + 1 })}</h2>
            {b.fitting && <p class="soft"><span>{t(`platform.${b.fitting.createdOn}`)}</span></p>}
            {b.fitting && <p>{b.fitting.noteText}</p>}
            <ul>{differs(i).map((s) => <li key={s}><strong>{s}</strong></li>)}</ul>
            <button type="button" class="btn main" disabled={busy} onClick={() => pick([b.head])}>{t('s20.useThis')}</button>
          </section>
        ))}
        <button type="button" class="btn" disabled={busy} onClick={() => pick(fork.heads)}>{t('s20.reviewBoth')}</button>
      </div>
    </>
  );
}
