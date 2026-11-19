// R-34 (spec C 16.A6): "2 legs 18", "from 18" and "18 to 25" are not preselected: the row gets the Check price pin, so
// its Keep starts off. Fixture: shared/fixtures/price-pick.json (Android PricePickTest.kt).
import { describe, expect, it } from 'vitest';
import fx from '../fixtures/price-pick.json';
import { checkPrices, needsPricePick } from './priceList';

describe('R-34 a price that is not one plain price is not preselected', () => {
  for (const c of fx.cases) it(`${c.quote}: pick ${c.pick}`, () => expect(needsPricePick(c.quote)).toBe(c.pick));
  for (const c of fx.rows) {
    it(`the row from "${c.block}" ${c.check ? 'gets' : 'does not get'} Check price`, () => {
      const r = checkPrices({ rows: [c.row] }, { block: c.block, digits: 2, newId: () => 'x' });
      expect(r.rows).toHaveLength(1);
      expect(r.rows[0]!.pins.includes('check')).toBe(c.check);
    });
  }
});
