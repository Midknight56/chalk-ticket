// Every schema file under shared/schemas, keyed by its path there, for the kit's schema guard.
import { createSchemaGuard, type JsonSchema } from '@kit/index';

const files = import.meta.glob('../../../shared/schemas/**/*.json', { eager: true, import: 'default' }) as Record<string, JsonSchema>;
export const SCHEMA_FILES: Record<string, JsonSchema> = Object.fromEntries(
  Object.entries(files).map(([p, v]) => [p.replace(/^.*shared\/schemas\//, ''), v]),
);
export const guard = createSchemaGuard(SCHEMA_FILES);
