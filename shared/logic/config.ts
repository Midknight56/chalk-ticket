// Cloud gate (spec 8e, 16.A11, lead ruling 17 Nov 2026): the cloud is on only after a fresh Remote Config fetch
// this session says cloud_enabled is true (true only in the allow list countries), and the shop has not chosen
// "Device model only". The device's locale never turns it on.

export interface CloudInputs { fetchedThisSession: boolean; cloudEnabled: boolean; deviceOnly: boolean }

export function cloudAllowed(i: CloudInputs): boolean {
  return i.fetchedThisSession && i.cloudEnabled && !i.deviceOnly;
}

/** The country codes of a Remote Config `device.country in [...]` expression, lower case. */
export function regionCodesOf(expression: string): string[] {
  const m = expression.match(/device\.country\s+in\s+\[([^\]]*)\]/);
  if (!m) return [];
  return [...m[1].matchAll(/'([A-Za-z]{2})'/g)].map((x) => x[1].toLowerCase());
}
