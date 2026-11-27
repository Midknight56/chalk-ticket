// The privacy policy names every stored record and every field, and says where the cloud parts run (lead's order,
// 18 Nov 2026; the bar Highwater set in highwater-list 77428bb). A new schema, field, country or model fails here
// until PRIVACY.md names it.
import { describe, expect, it } from 'vitest';
import { readFileSync, readdirSync, statSync } from 'node:fs';
import { join, relative } from 'node:path';

const ROOT = join(__dirname, '..', '..', '..');
const SCHEMAS = join(ROOT, 'shared', 'schemas');
const privacy = readFileSync(join(ROOT, 'PRIVACY.md'), 'utf8');
const strings = JSON.parse(readFileSync(join(ROOT, 'shared', 'rules', 'strings.en.json'), 'utf8')) as Record<string, string>;
const regions = JSON.parse(readFileSync(join(ROOT, 'shared', 'rules', 'cloud-regions.json'), 'utf8')) as { codes: string[] };
const models = JSON.parse(readFileSync(join(ROOT, 'shared', 'rules', 'models.allow.json'), 'utf8')) as { models: string[] };

/** Schemas that are never stored as a record of their own, and why. */
const NOT_STORED: Record<string, string> = {
  'ai/read': 'the model answer to a note read; the app keeps only the line records it becomes',
  'ai/prices': 'the model answer to a price list import; the app keeps only the price rows it becomes',
  'ai/copy': 'the model answer for a customer copy; it is printed, never saved',
  'usage-counts': 'the counts map inside the usage record; the "Every name" table lists each of its 48 names',
};

function schemaNames(dir: string): string[] {
  return readdirSync(dir).flatMap((n) => {
    const p = join(dir, n);
    if (statSync(p).isDirectory()) return schemaNames(p);
    return n.endsWith('.schema.json') ? [relative(SCHEMAS, p).replace(/\\/g, '/').replace('.schema.json', '')] : [];
  });
}
const STORED = schemaNames(SCHEMAS).filter((s) => !(s in NOT_STORED));

// Read 18 Nov 2026: `firebase firestore:databases:get "(default)" --project chalk-ticket-mk` gave "locationId": "nam5".
const FIRESTORE_LOCATION = 'nam5';

describe('the privacy policy names every stored record and field, and where the cloud runs', () => {
  it('every schema is either a stored record or listed here as never stored', () => {
    expect(STORED.length).toBeGreaterThanOrEqual(15);
    for (const s of Object.keys(NOT_STORED)) expect(schemaNames(SCHEMAS), s).toContain(s);
  });

  it('each stored record has a row, and the row names every field of its schema', () => {
    const rows = privacy.split('\n').filter((l) => l.startsWith('|'));
    const gaps: string[] = [];
    for (const rec of STORED) {
      const schema = JSON.parse(readFileSync(join(SCHEMAS, rec + '.schema.json'), 'utf8')) as { properties?: Record<string, unknown> };
      const row = rows.find((l) => l.includes(`(\`${rec}\`)`));
      if (!row) { gaps.push(`${rec}: no row`); continue; }
      for (const f of Object.keys(schema.properties ?? {})) if (!row.includes(`\`${f}\``)) gaps.push(`${rec}.${f}`);
    }
    expect(gaps).toEqual([]);
  });

  it('names every country where the cloud is on, the Firestore location, the cloud model and its terms, and App Check', () => {
    const listedRegions = privacy.split('- The cloud steps are available to shop owners aged 18 or over in these countries and territories:')[1]
      ?.split('Elsewhere the app reads on the device or by hand.')[0].replace(/\s+/g, ' ');
    for (const code of regions.codes) {
      const name = strings[`country.${code}`];
      expect(name, code).toMatch(/.{3,}/);
      expect(listedRegions, code).toContain(name);
    }
    expect(privacy).toContain(FIRESTORE_LOCATION);
    expect(privacy).toContain('Gemini Developer API');
    for (const m of models.models) expect(privacy, m).toContain(`\`${m}\``);
    // The same warning the app shows before cloud use (s16.terms), word for word. The policy wraps lines.
    expect(privacy.replace(/\s+/g, ' ')).toContain(strings['s16.terms']!);
    expect(privacy).toContain('App Check');
  });

  it('the usage count promises are scoped to the counts, so they do not deny records the policy lists', () => {
    expect(privacy).not.toMatch(/^## What is never kept$/m);
    expect(privacy).toMatch(/^## What the usage counts never hold$/m);
  });
});
