// Dates (spec 6n). A date is "YYYY-MM-DD" in the device's calendar; arithmetic is on whole days.
import enums from '../rules/enums.json';

export function addDays(date: string, days: number): string {
  const [y, m, d] = date.split('-').map(Number);
  const t = new Date(Date.UTC(y, m - 1, d + days));
  return t.toISOString().slice(0, 10);
}

export const defaultDue = (today: string) => addDays(today, 7);

export function isOverdue(due: string, today: string, state: string): boolean {
  return due < today && (enums.OPEN_STATES as string[]).includes(state);
}

/** Today in the device's own calendar. */
export function todayLocal(now = new Date()): string {
  const p = (n: number) => String(n).padStart(2, '0');
  return `${now.getFullYear()}-${p(now.getMonth() + 1)}-${p(now.getDate())}`;
}
