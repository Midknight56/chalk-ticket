// The money picker list and the device's default (S1, S15).
const REGION: Record<string, string> = {
  US: 'USD', CA: 'CAD', GB: 'GBP', AU: 'AUD', NZ: 'NZD', JM: 'JMD', MX: 'MXN', IE: 'EUR', FR: 'EUR', DE: 'EUR', ES: 'EUR',
  IT: 'EUR', NL: 'EUR', PT: 'EUR', BE: 'EUR', AT: 'EUR', FI: 'EUR', IN: 'INR', ZA: 'ZAR', NG: 'NGN', TT: 'TTD', BB: 'BBD',
};

export const CURRENCIES: string[] = (() => {
  const intl = Intl as unknown as { supportedValuesOf?: (k: string) => string[] };
  try { const all = intl.supportedValuesOf?.('currency'); if (all?.length) return all; } catch { /* old browser */ }
  return [...new Set(Object.values(REGION))].sort();
})();

export function deviceCurrency(lang = typeof navigator === 'undefined' ? 'en-US' : navigator.language): string {
  const region = lang.split('-')[1]?.toUpperCase();
  const c = (region && REGION[region]) || 'USD';
  return CURRENCIES.includes(c) ? c : CURRENCIES[0];
}
