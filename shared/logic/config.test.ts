// The Remote Config template agrees with the rule files (spec 8e, lead ruling 17 Nov: cloud only in free tier countries).
import { describe, expect, it } from 'vitest';
import template from '../../firebase/remoteconfig.template.json';
import regions from '../rules/cloud-regions.json';
import models from '../rules/models.allow.json';
import { cloudAllowed, regionCodesOf } from './config';

describe('Remote Config template', () => {
  it('the allow condition holds exactly the codes of cloud-regions.json', () => {
    const cond = template.conditions.find((c) => c.name === 'cloud_allow_region');
    expect(cond).toBeTruthy();
    expect(regionCodesOf(cond!.expression).sort()).toEqual([...regions.codes].sort());
  });
  it('cloud is off by default and on only under the allow condition', () => {
    const p = template.parameters.cloud_enabled;
    expect(p.defaultValue.value).toBe('false');
    expect(p.conditionalValues).toEqual({ cloud_allow_region: { value: 'true' } });
  });
  it('no EEA, Swiss or UK code is on the list', () => {
    const banned = ['at', 'be', 'bg', 'hr', 'cy', 'cz', 'dk', 'ee', 'fi', 'fr', 'de', 'gr', 'hu', 'ie', 'it', 'lv', 'lt', 'lu', 'mt', 'nl', 'pl', 'pt', 'ro', 'sk', 'si', 'es', 'se', 'is', 'li', 'no', 'ch', 'gb', 'uk'];
    expect(regions.codes.filter((c) => banned.includes(c))).toEqual([]);
  });
  it('every model name in the template is on the allow list', () => {
    const names = JSON.stringify(template).match(/gemini-[a-z0-9.-]+/g) ?? [];
    expect(names.length).toBeGreaterThan(0);
    for (const n of names) expect(models.models).toContain(n);
  });
  it('the template model defaults match models.allow.json defaults', () => {
    for (const [k, v] of Object.entries(models.defaults)) {
      expect((template.parameters as Record<string, { defaultValue: { value: string } }>)[k].defaultValue.value).toBe(v);
    }
  });
});

describe('cloudAllowed', () => {
  it('is off with no fresh fetch, whatever the values say', () => {
    expect(cloudAllowed({ fetchedThisSession: false, cloudEnabled: true, deviceOnly: false })).toBe(false);
  });
  it('is off when the fetched value is false (not an allow list country)', () => {
    expect(cloudAllowed({ fetchedThisSession: true, cloudEnabled: false, deviceOnly: false })).toBe(false);
  });
  it('is off when the shop chose Device model only', () => {
    expect(cloudAllowed({ fetchedThisSession: true, cloudEnabled: true, deviceOnly: true })).toBe(false);
  });
  it('is on only with a fresh true fetch and the switch off', () => {
    expect(cloudAllowed({ fetchedThisSession: true, cloudEnabled: true, deviceOnly: false })).toBe(true);
  });
});
