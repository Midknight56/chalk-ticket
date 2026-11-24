// C9 (spec C 3655): account records that failed their schema. They never reach approval or the paper; each one can be
// exported as its JSON.
import { useApp } from '../app/app';
import { badRecords } from '../data/badRecords';
import { t } from '../strings';
import { TopBar } from '../ui/parts';

function exportRecord(path: string, json: string) {
  const url = URL.createObjectURL(new Blob([json], { type: 'application/json' }));
  const link = document.createElement('a');
  link.href = url;
  link.download = `chalk-ticket-record-${path.replace(/[^a-zA-Z0-9]+/g, '-')}.json`;
  link.click();
  URL.revokeObjectURL(url);
}

export function BadRecords() {
  useApp();
  return (
    <>
      <TopBar title={t('err.cannotOpen')} back />
      <div class="page stack">
        {badRecords.value.map((r) => (
          <div key={r.path} class="card stack">
            <h2>{t('err.cannotOpen')}</h2>
            <p class="mono whole-value">{r.path}</p>
            <p class="help">{r.problems[0]}</p>
            <button type="button" class="btn" onClick={() => exportRecord(r.path, r.json)}>{t('common.export')}</button>
          </div>
        ))}
      </div>
    </>
  );
}
