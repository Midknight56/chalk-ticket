// T-15 (part): every shared schema loads in the kit guard, and the guard refuses a bad record.
import { describe, expect, it } from 'vitest';
import { SCHEMA_FILES, guard } from '../../src/data/schemas';
import g01 from '../../../shared/fixtures/model-answers/g01.json';

describe('schema guard', () => {
  it('loads every schema file', () => {
    expect(Object.keys(SCHEMA_FILES).length).toBeGreaterThanOrEqual(24);
    for (const id of Object.keys(SCHEMA_FILES)) expect(() => guard.check(id, {}), id).not.toThrow();
  });
  it('refuses a shop with a name field', () => {
    const r = guard.check('shop.schema.json', { schemaVersion: 1, ownerName: 'Ana' });
    expect(r.ok).toBe(false);
  });
});

describe('model schema', () => {
  it('the model gets the read shape with no array limits, but the guard still refuses 25 lines', async () => {
    const { guard, modelGuard } = await import('../../src/data/schemas');
    const sent = JSON.stringify(modelGuard.modelSchema('ai/read-whole.wire.json'));
    expect(sent).not.toContain('maxItems');
    expect(JSON.stringify(guard.modelSchema('ai/read-whole.wire.json'))).not.toContain('maxItems');
    const line = { part: 'hem', op: 'shorten', side: 'none', unit: 'none', basis: 'unstated', quote: 'x' };
    expect(guard.check('ai/read-whole.wire.json', { lines: Array.from({ length: 25 }, () => line) }).ok).toBe(false);
    expect(guard.check('ai/read-whole.wire.json', { lines: Array.from({ length: 24 }, () => line) }).ok).toBe(true);
  });
});

describe('small part read shape (spec 6c: at most 2 sentences and 280 characters, 4 lines each)', () => {
  it('a 2 sentence part with 3 alterations passes the guard; a fifth line is refused', () => {
    // Chrome 157's device model read "Take in waist 2 cm. Shorten left leg 1.5 cm, right leg 2 cm." as these 3 lines
    // (17 Nov, 9:23 PM); the guard refused them for a 2 line limit, and the app said the cloud had failed.
    const three = { lines: g01.fittings[0].lines };
    expect(three.lines).toHaveLength(3);
    expect(guard.check('ai/read.wire.json', three)).toMatchObject({ ok: true });
    const line = three.lines[0];
    expect(guard.check('ai/read.wire.json', { lines: [line, line, line, line] }).ok).toBe(true);
    expect(guard.check('ai/read.wire.json', { lines: [line, line, line, line, line] }).ok).toBe(false);
  });
});
