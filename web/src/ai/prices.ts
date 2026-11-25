// C6 price list import (spec 5f): the masked list goes to the cloud in blocks of at most 4000 characters, one call
// per block, in order. Shared code keeps only rows grounded in the block (checkPrices).
import { HybridError, plainAnswer, type FeatureSpec, type Router } from '@kit/index';
import { mask } from '@shared/logic/mask';
import { checkPrices, importLines, priceBlocks, type ImportLine, type PriceCandidate, type WirePrice } from '@shared/logic/priceList';
import pricesTxt from '@shared/prompts/prices.txt?raw';

export const PRICE_FEATURES: FeatureSpec[] = [
  { id: 'c6_prices', mode: 'ONLY_IN_CLOUD', modelListKey: 'model_long', output: 'json', schemaId: 'ai/prices.wire.json', cloudTimeoutMs: 90_000 },
];

export const pricePrompt = (block: string) => pricesTxt.replace('{TEXT}', () => block);

export interface PriceImport { rows: PriceCandidate[]; dropped: number; failedBlocks: number; waiting: boolean; lines?: ImportLine[] }

const WAIT = new Set(['rate_limited', 'server_busy', 'offline', 'timeout', 'declined', 'cloud_off']);

export async function importPriceList(router: Router, text: string, o: { digits: number; newId: () => string; consentGiven?: boolean }): Promise<PriceImport> {
  const out: PriceImport = { rows: [], dropped: 0, failedBlocks: 0, waiting: false };
  const sent = mask(text.slice(0, 20000));
  for (const block of priceBlocks(sent)) {
    if (!block.trim()) continue;
    try {
      const r = await router.run<{ rows: WirePrice[] }>('c6_prices', { prompt: pricePrompt(block) }, o.consentGiven ? { consentGiven: true } : {});
      // The model's job names as plain text. Quotes stay as the shop's list has them: they are checked word for word.
      const found = (r.value?.rows ?? []).map((row) => ({ ...row, label: plainAnswer(row.label) }));
      const c = checkPrices({ rows: found }, { block, digits: o.digits, newId: o.newId });
      out.rows.push(...c.rows);
      out.dropped += c.dropped;
    } catch (e) {
      const kind = e instanceof HybridError ? e.kind : 'other';
      if (WAIT.has(kind)) { out.waiting = true; break; }
      out.failedBlocks++;
    }
  }
  // Two prices for the same job across blocks.
  const job = (r: PriceCandidate) => `${r.garment}|${r.part}|${r.op}`;
  for (const r of out.rows) {
    if (!r.pins.includes('twoPrices') && out.rows.some((x) => x !== r && job(x) === job(r) && x.priceMinor !== r.priceMinor)) r.pins.push('twoPrices');
  }
  // 16.A6: the review shows every nonempty line of what went up.
  out.lines = importLines(sent, out.rows);
  return out;
}
