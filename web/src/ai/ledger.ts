// The S14 ledger view, from the kit ledger the router writes: per feature, answers from this device and the cloud,
// the work waiting, the last calls and the bytes sent up.
import type { Ledger } from '@kit/index';
import type { LedgerRow, LedgerView } from '../screens/S14Ledger';

const FEATURE: Record<string, LedgerRow['feature']> = { c1_read: 'read', c4_read_whole: 'read', c5_second: 'second', c6_prices: 'prices', c7_copy: 'copy' };
const ORDER: LedgerRow['feature'][] = ['read', 'second', 'prices', 'copy'];

export async function ledgerViewOf(ledger: Ledger, waiting: Record<LedgerRow['feature'], number>): Promise<LedgerView> {
  const rows = ORDER.map((feature) => ({ feature, device: 0, cloud: 0, waiting: waiting[feature] ?? 0 }));
  const entries = await ledger.list(500);
  for (const e of entries) {
    const r = rows.find((x) => x.feature === FEATURE[e.feature]);
    if (r && e.ok && (e.source === 'device' || e.source === 'cloud')) r[e.source]++;
  }
  const last = entries.filter((e) => e.ok && FEATURE[e.feature] && (e.source === 'device' || e.source === 'cloud')).slice(0, 20)
    .map((e) => ({ at: new Date(e.at).toISOString(), feature: FEATURE[e.feature], source: e.source as 'device' | 'cloud', ...(e.modelName ? { model: e.modelName } : {}), ms: e.ms }));
  return { rows, last, bytesUp: await ledger.bytesUp() };
}
