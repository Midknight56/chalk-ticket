import Foundation

/// Spec C 5c, call C1: the plan before a read, plain code (T-22). Web shared/logic/planRead.ts and Android
/// logic/PlanRead.kt are the same rule. gate: the model gate state. cloudOn: remote config cloud_enabled and not Device
/// model only. online: the signal check. preview: the What goes up answer; `.none` when no sheet is shown.
public enum PlanRead {
  public enum Gate: String, Sendable { case ready, canDownload = "can_download", downloading, missing }
  public enum Preview: String, Sendable { case none, send, notNow = "not_now", deviceOnly = "device_only" }
  public enum Kind: String, Sendable { case call, queue, hand }
  public enum Shape: String, Sendable { case small, whole }
  public enum Mode: String, Sendable { case preferOnDevice = "PREFER_ON_DEVICE", onlyOnDevice = "ONLY_ON_DEVICE", onlyInCloud = "ONLY_IN_CLOUD" }

  public struct Plan: Equatable, Sendable {
    public var kind: Kind
    public var shape: Shape?
    public var mode: Mode?
    public var setDeviceOnly: Bool
    public var storeConsent: Bool

    public init(kind: Kind, shape: Shape?, mode: Mode?, setDeviceOnly: Bool, storeConsent: Bool) {
      self.kind = kind
      self.shape = shape
      self.mode = mode
      self.setDeviceOnly = setDeviceOnly
      self.storeConsent = storeConsent
    }
  }

  public static func plan(gate: Gate, cloudOn: Bool, online: Bool, preview: Preview) -> Plan {
    var cloud = cloudOn
    let setDeviceOnly = cloud && preview == .deviceOnly
    let storeConsent = cloud && preview == .send
    // "Not this time": cloud off for this read only. "Device model only": set, and cloud off.
    if cloud && (preview == .notNow || preview == .deviceOnly) { cloud = false }
    func p(_ kind: Kind, _ shape: Shape? = nil, _ mode: Mode? = nil) -> Plan {
      Plan(kind: kind, shape: shape, mode: mode, setDeviceOnly: setDeviceOnly, storeConsent: storeConsent)
    }
    if gate == .ready { return p(.call, .small, cloud ? .preferOnDevice : .onlyOnDevice) }
    // 16.A12: a shape too big for the device is never sent as PREFER_ON_DEVICE.
    if cloud && online { return p(.call, .whole, .onlyInCloud) }
    if cloud { return p(.queue) }
    return p(.hand)
  }
}
