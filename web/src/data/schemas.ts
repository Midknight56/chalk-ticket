// Every schema file under shared/schemas, keyed by its path there, for the kit's schema guard.
import { createSchemaGuard, type JsonSchema } from '@kit/index';

const files = import.meta.glob('../../../shared/schemas/**/*.json', { eager: true, import: 'default' }) as Record<string, JsonSchema>;
export const SCHEMA_FILES: Record<string, JsonSchema> = Object.fromEntries(
  Object.entries(files).map(([p, v]) => [p.replace(/^.*shared\/schemas\//, ''), v]),
);
export const guard = createSchemaGuard(SCHEMA_FILES);

/** Array length limits make Gemini's constrained decoding refuse the read shape (HTTP 400 "too many states",
 *  17 Nov, gemini-3.5-flash-lite). The model gets the schema without them; the full guard still checks every answer. */
export function loosen(s: unknown): unknown {
  if (Array.isArray(s)) return s.map(loosen);
  if (!s || typeof s !== 'object') return s;
  const out: Record<string, unknown> = {};
  for (const [k, v] of Object.entries(s)) if (k !== 'maxItems' && k !== 'minItems') out[k] = loosen(v);
  return out;
}
export const modelGuard: typeof guard = { ...guard, modelSchema: (id) => loosen(guard.modelSchema(id)) as JsonSchema };
