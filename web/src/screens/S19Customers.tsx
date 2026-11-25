// S19. Customers on this device: see and remove the names and numbers kept here.
import { useState } from 'preact/hooks';
import { useApp } from '../app/app';
import { t } from '../strings';
import { Ask, Empty, Sheet, TopBar } from '../ui/parts';
import type { Customer } from '../data/types';

export function S19Customers() {
  const a = useApp();
  const list = a.repo.customers().slice().sort((x, y) => x.name.localeCompare(y.name));
  const count = (id: string) => a.repo.tickets().filter((tk) => tk.customerRef === id).length;
  const [edit, setEdit] = useState<Customer | null>(null);
  const [remove, setRemove] = useState<Customer | 'all' | null>(null);

  async function drop(c: Customer) {
    for (const tk of a.repo.tickets().filter((x) => x.customerRef === c.id)) await a.work.setCustomer(tk, { name: '' });
    await a.repo.deleteCustomer(c.id);
  }

  return (
    <>
      <TopBar title={t('s19.title')} back="/settings" />
      <div class="page">
        <p class="notice">{t('s19.intro')}</p>
        {list.length === 0 ? <Empty><p>{t('s19.empty')}</p></Empty> : (
          <>
            {list.map((c) => (
              <div key={c.id} class="card" data-testid="customer-row">
                <div class="row"><strong class="grow">{c.name}</strong><span class="soft">{t('s19.tickets', { n: count(c.id) })}</span></div>
                {c.phone && <p class="soft">{c.phone}</p>}
                <div class="row end">
                  <button type="button" class="btn" onClick={() => setEdit(c)}>{t('common.edit')}</button>
                  <button type="button" class="btn" onClick={() => setRemove(c)}>{t('common.remove')}</button>
                </div>
              </div>
            ))}
            <button type="button" class="btn danger" onClick={() => setRemove('all')}>{t('s19.removeAll')}</button>
          </>
        )}
      </div>
      {edit && <EditSheet c={edit} onClose={() => setEdit(null)} />}
      {remove && (
        <Ask text={remove === 'all' ? `${t('s19.removeAll')}?` : `${t('common.remove')} ${remove.name}?`} onNo={() => setRemove(null)}
          onYes={async () => { const r = remove; setRemove(null); for (const c of r === 'all' ? list : [r]) await drop(c); }} />
      )}
    </>
  );
}

/** The longest each field may be (customer.schema.json). */
const LIMITS = { name: 80, phone: 40, email: 120 } as const;

function EditSheet({ c, onClose }: { c: Customer; onClose: () => void }) {
  const a = useApp();
  const [v, setV] = useState({ name: c.name, phone: c.phone ?? '', email: c.email ?? '' });
  return (
    <Sheet title={c.name} onClose={onClose}>
      {(['name', 'phone', 'email'] as const).map((k) => (
        <label key={k} class="field">{t(`s3.customer.${k}`)}<input value={v[k]} maxLength={LIMITS[k]} onInput={(e) => setV({ ...v, [k]: (e.target as HTMLInputElement).value })} /></label>
      ))}
      <div class="row end">
        <button type="button" class="btn" onClick={onClose}>{t('common.cancel')}</button>
        <button type="button" class="btn main" disabled={!v.name.trim()} onClick={async () => {
          // An empty field is left out: the record takes no empty phone or email, and a key set to nothing fails its check.
          const next: Customer = { ...c, name: v.name.trim(), updatedAt: a.work.stamp() };
          for (const k of ['phone', 'email'] as const) { if (v[k]) next[k] = v[k]; else delete next[k]; }
          await a.repo.saveCustomer(next);
          onClose();
        }}>{t('common.save')}</button>
      </div>
    </Sheet>
  );
}
