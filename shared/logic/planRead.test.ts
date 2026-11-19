// T-22 (spec C 5c): planRead gives the shape and mode written for every row of the plan. "Not this time" with a ready
// model gives ONLY_ON_DEVICE for that read only. Fixture: shared/fixtures/plan-read.json (Android PlanReadTest.kt).
import { describe, expect, it } from 'vitest';
import fx from '../fixtures/plan-read.json';
import { planRead, type GateState, type PreviewAnswer } from './planRead';

describe('T-22 planRead, every row of spec 5c', () => {
  it('the table has every gate, cloud, signal and preview answer', () => {
    expect(fx.cases).toHaveLength(40);
  });
  for (const c of fx.cases) {
    it(`gate ${c.gate}, cloud ${c.cloud}, online ${c.online}, preview ${c.preview}`, () => {
      expect(planRead({ gate: c.gate as GateState, cloud: c.cloud, online: c.online, preview: c.preview as PreviewAnswer })).toEqual(c.expect);
    });
  }
  it('"Not this time" with a ready model: ONLY_ON_DEVICE for that read, PREFER_ON_DEVICE on the next', () => {
    expect(planRead({ gate: 'ready', cloud: true, online: true, preview: 'not_now' })).toMatchObject({ kind: 'call', mode: 'ONLY_ON_DEVICE', setDeviceOnly: false });
    expect(planRead({ gate: 'ready', cloud: true, online: true, preview: 'send' })).toMatchObject({ kind: 'call', mode: 'PREFER_ON_DEVICE' });
  });
});
