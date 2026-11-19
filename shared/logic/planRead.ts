// Spec C 5c, call C1: the plan before a read, plain code (T-22). Android logic/PlanRead.kt is the same rule.
// gate: the model gate state. cloud: remote config cloud_enabled (false until the first good fetch) and not Device model
// only. online: the signal check. preview: the What goes up answer; 'none' when no sheet is shown (the cloud is off, or
// this note already has a consent receipt).

export type GateState = 'ready' | 'can_download' | 'downloading' | 'missing';
export type PreviewAnswer = 'none' | 'send' | 'not_now' | 'device_only';
export type ReadMode = 'PREFER_ON_DEVICE' | 'ONLY_ON_DEVICE' | 'ONLY_IN_CLOUD';
export type ReadPlan =
  | { kind: 'call'; shape: 'small' | 'whole'; mode: ReadMode; setDeviceOnly: boolean; storeConsent: boolean }
  | { kind: 'queue' | 'hand'; setDeviceOnly: boolean; storeConsent: boolean };

export function planRead(i: { gate: GateState; cloud: boolean; online: boolean; preview: PreviewAnswer }): ReadPlan {
  let cloud = i.cloud;
  const setDeviceOnly = cloud && i.preview === 'device_only';
  const storeConsent = cloud && i.preview === 'send';
  // "Not this time": cloud off for this read only. "Device model only": set, and cloud off.
  if (cloud && (i.preview === 'not_now' || i.preview === 'device_only')) cloud = false;
  const flags = { setDeviceOnly, storeConsent };
  if (i.gate === 'ready') return { kind: 'call', shape: 'small', mode: cloud ? 'PREFER_ON_DEVICE' : 'ONLY_ON_DEVICE', ...flags };
  // 16.A12: a shape too big for the device is never sent as PREFER_ON_DEVICE.
  if (cloud && i.online) return { kind: 'call', shape: 'whole', mode: 'ONLY_IN_CLOUD', ...flags };
  if (cloud) return { kind: 'queue', ...flags }; // a read_note job carrying the consent; lines by hand for now
  return { kind: 'hand', ...flags }; // no model call
}
