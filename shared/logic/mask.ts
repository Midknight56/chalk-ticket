// Masking before any model call and before any save (spec 6h). The masked text replaces the field text.
const EMAIL = /[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}/g;
const PHONE = /[+(]?\d[\d ().-]*\d/g;

export function mask(text: string, customerName?: string): string {
  let out = text.replace(EMAIL, '[email]');
  out = out.replace(PHONE, (m) => {
    const digits = m.replace(/\D/g, '');
    return digits.length >= 7 && /\d{3}/.test(m) ? '[phone]' : m;
  });
  if (customerName) {
    for (const word of customerName.split(/\s+/)) {
      if ([...word].filter((c) => /\p{L}/u.test(c)).length < 2) continue;
      const esc = word.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
      out = out.replace(new RegExp(`(?<![\\p{L}\\d])${esc}(?![\\p{L}\\d])`, 'giu'), '[customer]');
    }
  }
  return out;
}
