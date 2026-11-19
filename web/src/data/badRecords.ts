// C9 (spec C 3655, 16.A10): account records that failed their schema. The store refuses them, so they never reach
// approval or the paper; they wait here for the "Cannot open this record" view and its Export.
import { signal } from '@preact/signals';
import { GuardError } from './repo';

export interface BadRecord { path: string; json: string; problems: string[] }

export const badRecords = signal<BadRecord[]>([]);

/** Lists [value] at [path] when [e] is a schema refusal; true when it was one. One entry per path, the newest kept. */
export function noteBad(path: string, value: unknown, e: unknown): boolean {
  if (!(e instanceof GuardError)) return false;
  const problems = e.errors.map((x) => `${x.path} ${x.message}`.trim());
  badRecords.value = [...badRecords.value.filter((b) => b.path !== path), { path, json: JSON.stringify(value), problems }];
  return true;
}
