// T-15 (part): every shared schema loads in the kit guard, and the guard refuses a bad record.
import { describe, expect, it } from 'vitest';
import { SCHEMA_FILES, guard } from '../../src/data/schemas';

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
