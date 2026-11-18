// Dates, times and money in the words the screens show.
import { formatMoney } from '@shared/logic/price';

/** "Fri 20 Nov" for a YYYY-MM-DD date. */
export function dueText(date: string, locale = 'en-GB'): string {
  const [y, m, d] = date.split('-').map(Number);
  return new Intl.DateTimeFormat(locale, { weekday: 'short', day: 'numeric', month: 'short', timeZone: 'UTC' }).format(new Date(Date.UTC(y, m - 1, d))).replace(',', '');
}

/** "17 Nov, 4:05 PM" for an ISO time, in the device's own clock. */
export function timeText(iso: string): string {
  return new Intl.DateTimeFormat('en-GB', { day: 'numeric', month: 'short', hour: 'numeric', minute: '2-digit', hour12: true }).format(new Date(iso)).replace(/\b(am|pm)\b/, (x) => x.toUpperCase());
}

export const money = (minor: number, currency: string) => formatMoney(minor, currency, 'en-US');
