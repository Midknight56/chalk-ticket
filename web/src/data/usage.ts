// Usage counts (spec 4h): the app counts its own acts. No analytics library. Only the names in
// shared/rules/events.json get through (the kit's telemetry wrapper refuses any other name and every parameter).
// Counts wait in memory, at most 999 per name, and go to shops/{uid}/usage/{YYYY-MM} with increment at most once a
// minute and when the page is hidden. Nothing is counted or written while "Share usage counts" is off.
import { capCount, createTelemetry, type EventsTable } from '@kit/index';
import table from '@shared/rules/events.json';

export const USAGE_NAMES: readonly string[] = Object.keys(table).filter((k) => !k.startsWith('$'));
const EVENTS: EventsTable = Object.fromEntries(USAGE_NAMES.map((n) => [n, {}]));

export type UsageWriter = (month: string, incs: Record<string, number>) => Promise<void>;
export interface Usage {
  count(name: string): void;
  flush(): Promise<void>;
  setWriter(w: UsageWriter | null): void;
  pending(): Record<string, number>;
  stop(): void;
}

/** The month id, the only date the counts carry. */
export const monthOf = (d: Date) => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}`;

export function createUsage(o: { enabled: () => boolean; strict?: boolean; month?: () => string; doc?: Document; everyMs?: number }): Usage {
  let buf: Record<string, number> = {};
  let writer: UsageWriter | null = null;
  const add = (into: Record<string, number>, name: string, n: number) => { into[name] = capCount((into[name] ?? 0) + n); };
  const tel = createTelemetry({ events: EVENTS, strict: o.strict ?? false, sink: (name) => { if (o.enabled()) add(buf, name, 1); } });
  const month = o.month ?? (() => monthOf(new Date()));

  async function flush() {
    if (!o.enabled()) { buf = {}; return; }
    if (!writer || !Object.keys(buf).length) return;
    const take = buf;
    buf = {};
    try { await writer(month(), take); } catch { for (const [k, n] of Object.entries(take)) add(buf, k, n); }
  }
  const timer = setInterval(() => { void flush(); }, o.everyMs ?? 60_000);
  const doc = o.doc ?? (typeof document !== 'undefined' ? document : undefined);
  const onHide = () => { if (doc?.visibilityState === 'hidden') void flush(); };
  doc?.addEventListener('visibilitychange', onHide);

  return {
    count: (name: string, ...params: unknown[]) => { tel.log(name, params[0] as Record<string, string | number> | undefined); },
    flush,
    setWriter: (w) => { writer = w; },
    pending: () => ({ ...buf }),
    stop() { clearInterval(timer); doc?.removeEventListener('visibilitychange', onHide); },
  } as Usage;
}
