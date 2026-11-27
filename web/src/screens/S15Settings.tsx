// S15. Settings: shop choices, models, what goes up, the account and the data.
import { useRef, useState } from 'preact/hooks';
import { useApp, noteDeleted } from '../app/app';
import { t } from '../strings';
import { Ask, Select, Sheet, Switch, TopBar } from '../ui/parts';
import { CURRENCIES } from '../ui/currency';
import { makeBackup, mergeBackup, readBackup, summary, type Backup } from '../data/backup';
import type { Shop } from '../data/types';
import type { OlderShop } from '../data/accountShop';
import { timeText } from '../ui/format';

export function S15Settings() {
  const a = useApp();
  const shop = a.repo.shop()!;
  const flow = a.link.value;
  const lv = flow?.view.value;
  const busy = lv?.kind === 'busy';
  const [withCustomers, setWithCustomers] = useState(false);
  const [note, setNote] = useState('');
  // 16.A5: a currency change starts a new price list; old rows and versions keep their own currency.
  const [newCurrency, setNewCurrency] = useState<string | null>(null);
  const [incoming, setIncoming] = useState<{ b: Backup; n: number; newer: number } | null>(null);
  // Older shops: the sheet is open (picked null: the list; picked: that shop, read only).
  const [older, setOlder] = useState<{ picked: OlderShop | null } | null>(null);
  const olderRow = (o: OlderShop) => t('s15.olderRow', { date: o.savedAt ? timeText(o.savedAt) : '', n: o.tree.tickets.length });
  const [ask, setAsk] = useState<'clear' | 'delete1' | 'delete2' | 'signOut' | 'backupCustomers' | null>(null);
  const email = a.account.value?.email ?? null;
  // Work written here and not yet acknowledged by the account (the sync chip's waiting count).
  const unsaved = a.sync.value.kind === 'waiting';
  const signOutNow = async () => { setAsk(null); await a.signOut(); };
  const [typed, setTyped] = useState('');
  // Delete my data that stopped (16.A8): nothing is called deleted, this device keeps its copy, Try again goes on.
  const [deleteState, setDeleteState] = useState<'idle' | 'working' | 'failed'>('idle');
  const runDelete = async () => {
    setAsk(null);
    setDeleteState('working');
    // C11: after the wipe (which removes every app key), the first screen says the data was deleted.
    try { await a.deleteAll(); noteDeleted(); setDeleteState('idle'); a.go('/', true); } catch { setDeleteState('failed'); }
  };
  const needsSignal = !a.online.value && !!flow;
  const file = useRef<HTMLInputElement>(null);
  // Before the settings are fetched the region is not known: the shop's own switch stays, and the words say why.
  const unknown = !a.cloudKnown.value && !a.cloudAllowed.value;
  const cloudOff = !unknown && !a.cloudAllowed.value;
  const set = (patch: Partial<Shop>) => a.work.updateShop(patch);

  function num(v: string, max: number): number | null {
    if (!/^\d{1,3}(\.\d{1,3})?$/.test(v.trim())) return null;
    const n = Number(v);
    return n >= 0 && n <= max ? n : null;
  }

  function saveBackup() {
    a.usage.count('backup_save_start');
    try { saveFile(); a.usage.count('backup_save_end'); } catch { a.usage.count('backup_save_fail'); setNote(t('s15.backupFailed')); }
  }
  function saveFile() {
    const b = makeBackup(a.repo, withCustomers, a.work.stamp());
    const url = URL.createObjectURL(new Blob([JSON.stringify(b)], { type: 'application/json' }));
    const link = document.createElement('a');
    link.href = url;
    link.download = `chalk-ticket-backup-${b.exportedAt.slice(0, 10)}.json`;
    link.click();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
    setNote(t('s15.backupSaved'));
  }

  async function openBackup(f: File) {
    a.usage.count('backup_open_start');
    if (f.size > 50 * 1024 * 1024) { a.usage.count('backup_open_fail'); setNote(t('s15.backupTooBig')); return; }
    const r = readBackup(await f.text());
    if (!r.ok) { a.usage.count('backup_open_fail'); setNote(r.reason === 'too_big' ? t('s15.backupTooBig') : t('s15.backupNotOurs')); return; }
    setIncoming({ b: r.backup, ...summary(a.repo, r.backup) });
  }

  return (
    <>
      <TopBar title={t('s15.title')} back="/more" />
      <div class="page">
        <section class="card">
          <h2>{t('s15.shop')}</h2>
          <label class="field">{t('s15.shopName')}<input value={shop.shopName} maxLength={60} onChange={(e) => set({ shopName: (e.target as HTMLInputElement).value })} /></label>
          <div class="chips" role="group" aria-label={t('s15.unit')}>
            {(['cm', 'in'] as const).map((u) => <button key={u} type="button" class="chip" aria-pressed={shop.unit === u} onClick={() => set({ unit: u })}>{u}</button>)}
          </div>
          <label class="field">{t('s15.currency')}
            <Select value={shop.currency} onChange={(e) => { const c = (e.target as HTMLSelectElement).value; if (c !== shop.currency) setNewCurrency(c); }}>{CURRENCIES.map((c) => <option key={c}>{c}</option>)}</Select>
          </label>
          <label class="field">{t('s15.tax')}<input inputMode="decimal" defaultValue={String(shop.taxPct)} onChange={(e) => { const n = num((e.target as HTMLInputElement).value, 30); if (n !== null) void set({ taxPct: n }); }} /></label>
          <label class="field">{t('s15.rushPct')}<input inputMode="decimal" defaultValue={String(shop.rushPct)} onChange={(e) => { const n = num((e.target as HTMLInputElement).value, 100); if (n !== null) void set({ rushPct: n }); }} /></label>
        </section>
        <section class="card">
          <h2>{t('s15.models')}</h2>
          <div class="row"><span class="grow">{t('s0.title')}</span><button type="button" class="btn" onClick={() => a.go('/model')}>{t('s15.open')}</button></div>
          <Switch label={t('s15.deviceOnly')} checked={shop.deviceOnly || cloudOff} disabled={cloudOff} help={cloudOff ? t('s15.cloudOffRegion') : unknown ? t('common.needsSignal') : undefined} onChange={(v) => { if (v) a.usage.count('private_on'); else a.usage.count('private_off'); set({ deviceOnly: v }); }} />
          <Switch label={t('s15.secondReader')} checked={shop.secondReader} onChange={(v) => set({ secondReader: v })} />
          {a.cloudModels.value.length > 0 && (
            <div class="stack tight">
              <p>{t('s15.cloudModels')}:</p>
              {a.cloudModels.value.map((model) => <p key={model} class="mono name-wrap">{model}</p>)}
            </div>
          )}
          <p>{t('s15.cloudSteps')}: {unknown ? t('common.needsSignal') : cloudOff ? t('s15.cloudNotOffered') : t('s15.cloudOn')}</p>
        </section>
        <section class="card">
          <h2>{t('s15.whatGoesUp')}</h2>
          <p>{t('s15.whatGoesUp.text')}</p>
          <button type="button" class="btn" onClick={() => a.go('/sent')}>{t('s15.showLast')}</button>
        </section>
        <section class="card">
          <h2>{t('s15.account')}</h2>
          <p class="soft">{a.sync.value.kind === 'notYet' ? t('chip.sync.notYet') : t('chip.sync.allSaved')}</p>
          {email ? (
            <div class="row">
              {/* Spec S15: the linked address's first letter and domain only. */}
              <span class="grow">{`${email[0]}…@${email.split('@')[1] ?? ''}`}</span>
              <button type="button" class="btn" onClick={() => { if (unsaved) setAsk('signOut'); else void signOutNow(); }}>{t('s15.signOut')}</button>
            </div>
          ) : (
            <div class="row">
              <button type="button" class="btn" id="link-shop" disabled={!a.online.value || !flow || busy} aria-busy={a.online.value && (!flow || busy)} aria-describedby={!a.online.value ? 'link-shop' : undefined} onClick={() => void flow?.link()}>{a.online.value ? t('s15.link') : t('common.needsSignal')}</button>
              <button type="button" class="btn" disabled={!a.online.value || !flow || busy} aria-busy={a.online.value && (!flow || busy)} aria-describedby={!a.online.value ? 'link-shop' : undefined} onClick={() => void flow?.useExisting()}>{t('s15.useExisting')}</button>
            </div>
          )}
          {/* Said once: the open question says the same under Open it. */}
          {!email && lv?.kind !== 'inUse' && lv?.kind !== 'movePreview' && <p class="help">{t('s15.useExistingNote')}</p>}
          {lv?.kind === 'failed' && <p class="err" role="alert">{t('s15.linkFailed')}</p>}
          {lv?.kind === 'blocked' && <p class="err" role="alert" data-link="blocked">{t('s15.linkBlocked')}</p>}
          {lv?.kind === 'cancelled' && <p class="help" role="status" data-link="cancelled">{t('s15.linkCancelled')}</p>}
          {lv?.kind === 'openFailed' && <p class="err" role="alert">{t('s21.openFailed')}</p>}
          {lv?.kind === 'done' && <p class="soft">{t('common.done')}</p>}
          {lv?.kind === 'inUse' && (
            <div class="card" role="group" aria-label={t('s21.title')}>
              <p>{t('s21.hasShop')}</p>
              {/* Each choice says what it does to this device's tickets (20 Nov). */}
              <button type="button" class="btn main" onClick={() => void flow?.openIt()}>{t('s21.openIt')}</button>
              <p class="help">{t('s21.openItNote')}</p>
              <button type="button" class="btn" onClick={() => flow?.move()}>{t('s21.move')}</button>
              <p class="help">{t('s21.moveNote')}</p>
            </div>
          )}
          {lv?.kind === 'movePreview' && (
            <div class="card" role="group" aria-label={t('s21.title')}>
              <p>{t('s21.movePreview', { n: lv.n })}</p>
              <div class="row">
                <button type="button" class="btn main" onClick={() => void flow?.confirmMove()}>{t('s21.move')}</button>
                <button type="button" class="btn" onClick={() => flow?.keep()}>{t('common.cancel')}</button>
              </div>
            </div>
          )}
        </section>
        <section class="card">
          <h2>{t('s15.data')}</h2>
          <button type="button" class="btn" onClick={() => a.go('/customers')}>{t('s15.customers')}</button>
          <button type="button" class="btn" onClick={() => setOlder({ picked: null })}>{t('s15.olderShops')}</button>
          <Switch label={t('s15.backupCustomers')} checked={withCustomers} onChange={setWithCustomers} />
          {/* 16.A7: a file with customers says so, and is saved only after a yes. */}
          {withCustomers && <p class="err" data-testid="backup-customers-warn">{t('s15.backupCustomersWarn')}</p>}
          <button type="button" class="btn" onClick={() => (withCustomers ? setAsk('backupCustomers') : saveBackup())}>{t('s15.backup')}</button>
          <button type="button" class="btn" onClick={() => file.current?.click()}>{t('s15.openBackup')}</button>
          <input ref={file} type="file" accept="application/json,.json" hidden aria-label={t('s15.openBackup')}
            onChange={(e) => { const f = (e.target as HTMLInputElement).files?.[0]; if (f) void openBackup(f); }} />
          <Switch label={t('s15.shareUsage')} checked={shop.shareUsage} onChange={(v) => set({ shareUsage: v })} />
          {/* 16.A7: the shared device notice, by the button it points to. */}
          <p class="help" data-testid="shared-device">{t('s15.sharedDevice')}</p>
          <button type="button" class="btn" onClick={() => setAsk('clear')}>{t('s15.clear')}</button>
          <button type="button" class="btn danger" disabled={needsSignal || deleteState === 'working'} onClick={() => setAsk('delete1')}>{needsSignal ? t('common.needsSignal') : t('s15.delete')}</button>
          {deleteState === 'failed' && (
            <div class="notice row" role="alert" data-testid="delete-not-done">
              <span class="grow">{t('s15.deleteNotDone')}</span>
              <button type="button" class="btn danger" disabled={needsSignal} onClick={() => void runDelete()}>{t('common.tryAgain')}</button>
            </div>
          )}
          {note && <p role="status" class="notice">{note}</p>}
        </section>
        <button type="button" class="btn" onClick={() => a.go('/about')}>{t('s15.about')}</button>
      </div>
      {older && (
        <Sheet title={t('s15.olderShops')} onClose={() => setOlder(null)}>
          {older.picked ? (
            <div data-older-shop>
              <p>{olderRow(older.picked)}</p>
              {older.picked.tree.shop?.shopName && <p class="soft">{older.picked.tree.shop.shopName}</p>}
              <ul class="plain">
                {older.picked.tree.tickets.map((tk) => <li key={tk.id}>{`${tk.number} ${tk.label || t(`garment.${tk.garment}`)}`}</li>)}
              </ul>
              <p class="help">{t('s15.olderUseNote')}</p>
              <button type="button" class="btn main" onClick={async () => {
                const ok = (await flow?.useOlder(older.picked!.key)) ?? false;
                setOlder(null);
                setNote(ok ? t('common.done') : t('s15.olderUseFailed'));
              }}>{t('s15.olderUse')}</button>
              <button type="button" class="btn" onClick={() => setOlder({ picked: null })}>{t('common.cancel')}</button>
            </div>
          ) : (
            (flow?.olderShops() ?? []).length === 0 ? <p class="help">{t('s15.olderNone')}</p> :
              (flow?.olderShops() ?? []).map((o) => <button type="button" class="btn" key={o.key} onClick={() => setOlder({ picked: o })}>{olderRow(o)}</button>)
          )}
        </Sheet>
      )}
      {incoming && (
        <Sheet title={t('s15.openBackup')} onClose={() => setIncoming(null)}>
          <p>{t('s15.backupSummary', { n: incoming.n, newer: incoming.newer })}</p>
          <div class="row end">
            <button type="button" class="btn" onClick={() => setIncoming(null)}>{t('common.cancel')}</button>
            <button type="button" class="btn main" onClick={async () => { try { const c = await mergeBackup(a.repo, incoming.b); a.usage.count('backup_open_end'); setIncoming(null); setNote(t('s15.backupCounts', { ...c })); } catch { a.usage.count('backup_open_fail'); setIncoming(null); setNote(t('s15.backupMismatch')); } }}>{t('s15.merge')}</button>
          </div>
        </Sheet>
      )}
      {ask === 'signOut' && <Ask text={t('s15.signOutAsk')} yes={t('s15.keepAndSignOut')} no={t('s15.stay')} onNo={() => setAsk(null)} onYes={() => void signOutNow()} />}
      {ask === 'backupCustomers' && <Ask text={t('s15.backupCustomersWarn')} onNo={() => setAsk(null)} onYes={() => { setAsk(null); saveBackup(); }} />}
      {ask === 'clear' && <Ask text={t('s15.clearAsk')} onNo={() => setAsk(null)} onYes={async () => { setAsk(null); await a.repo.clear(); a.go('/', true); }} />}
      {ask === 'delete1' && <Ask text={t('s15.deleteAsk1')} onNo={() => setAsk(null)} onYes={() => setAsk('delete2')} />}
      {ask === 'delete2' && (
        <Sheet title={t('s15.deleteAsk2')} onClose={() => setAsk(null)}>
          <input class="input" aria-label={t('s15.deleteAsk2')} value={typed} onInput={(e) => setTyped((e.target as HTMLInputElement).value)} />
          <div class="row end">
            <button type="button" class="btn" onClick={() => setAsk(null)}>{t('common.cancel')}</button>
            <button type="button" class="btn danger" disabled={typed !== 'DELETE'} onClick={() => void runDelete()}>{t('s15.delete')}</button>
          </div>
        </Sheet>
      )}
      {newCurrency && <Ask text={t('s13.newCurrency', { currency: newCurrency })} onNo={() => setNewCurrency(null)} onYes={() => { const c = newCurrency; setNewCurrency(null); void set({ currency: c }); }} />}
    </>
  );
}
