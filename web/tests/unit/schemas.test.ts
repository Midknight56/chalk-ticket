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
