import Foundation
import SwiftUI
#if os(iOS) && canImport(AlarmKit)
import AlarmKit
#endif

/// 1.1.5 (121): important events ring as a real alarm (AlarmKit, iPhone and iPad with iOS 26 and later): full screen,
/// with sound, also in Silent mode and Focus, until you stop it. For the calendars and single events the user
/// chose (Settings › Notifications › Alarms, or "Ring as Alarm" in an event). On other systems these events keep
/// their normal notification.
@MainActor
enum EventAlarms {
    /// AlarmKit allows a limited number of alarms per app; Weekdot keeps the next ones.
    static let maxAlarms = 20

    static var isSupported: Bool {
        #if os(iOS) && canImport(AlarmKit)
        if #available(iOS 26.0, *) { return true }
        #endif
        return false
    }

    /// Asks for permission when it was never asked. Returns whether alarms are allowed.
    @discardableResult
    static func requestAuthorization() async -> Bool {
        #if os(iOS) && canImport(AlarmKit)
        if #available(iOS 26.0, *) {
            let m = AlarmManager.shared
            switch m.authorizationState {
            case .authorized: return true
            case .denied: return false
            case .notDetermined:
                return (try? await m.requestAuthorization()) == .authorized
            @unknown default: return false
            }
        }
        #endif
        return false
    }

    static var isDenied: Bool {
        #if os(iOS) && canImport(AlarmKit)
        if #available(iOS 26.0, *) { return AlarmManager.shared.authorizationState == .denied }
        #endif
        return false
    }

    /// Schedules the alarms for these alerts and cancels the ones that are no longer wanted.
    /// Returns the alert IDs that ring as an alarm, so they don't also arrive as a notification.
    static func sync(_ alarms: [NotificationScheduler.Alarm], settings: AppSettings, now: Date) async -> Set<String> {
        #if os(iOS) && canImport(AlarmKit)
        if #available(iOS 26.0, *) {
            let wanted = alarms
                .filter { !$0.isBirthday && $0.fire > now && $0.fire.timeIntervalSince(now) < 8 * 86_400 }
                .filter { settings.ringsAsAlarm($0.item) }
                .sorted { $0.fire < $1.fire }
                .prefix(maxAlarms)
            let m = AlarmManager.shared
            guard !wanted.isEmpty || !((try? m.alarms) ?? []).isEmpty else { return [] }
            guard await requestAuthorization() else { return [] }
            let wantedIDs = Dictionary(wanted.map { (uuid(for: $0.id), $0) }, uniquingKeysWith: { a, _ in a })
            let existing = Set(((try? m.alarms) ?? []).map(\.id))
            for id in existing where wantedIDs[id] == nil { try? m.cancel(id: id) }
            var ringing = Set<String>()
            for (id, a) in wantedIDs {
                if existing.contains(id) { ringing.insert(a.id); continue }
                do {
                    _ = try await m.schedule(id: id, configuration: configuration(for: a))
                    ringing.insert(a.id)
                } catch {
                    NSLog("[Weekdot Alarms] Unable to schedule alarm: %@", error.localizedDescription)
                }
            }
            return ringing
        }
        #endif
        return []
    }

    /// The same alert always gets the same alarm ID, so rescheduling doesn't add a second alarm.
    static func uuid(for key: String) -> UUID {
        var bytes = [UInt8](repeating: 0, count: 16)
        var h1: UInt64 = 0xcbf29ce484222325, h2: UInt64 = 0x84222325cbf29ce4
        for b in key.utf8 {
            h1 = (h1 ^ UInt64(b)) &* 0x100000001b3
            h2 = (h2 ^ UInt64(b)) &* 0x100000001b3 &+ 7
        }
        for i in 0..<8 { bytes[i] = UInt8((h1 >> (UInt64(i) * 8)) & 0xff); bytes[i + 8] = UInt8((h2 >> (UInt64(i) * 8)) & 0xff) }
        bytes[6] = (bytes[6] & 0x0f) | 0x40
        bytes[8] = (bytes[8] & 0x3f) | 0x80
        return UUID(uuid: (bytes[0], bytes[1], bytes[2], bytes[3], bytes[4], bytes[5], bytes[6], bytes[7],
                           bytes[8], bytes[9], bytes[10], bytes[11], bytes[12], bytes[13], bytes[14], bytes[15]))
    }

    #if os(iOS) && canImport(AlarmKit)
    @available(iOS 26.0, *)
    private static func configuration(for a: NotificationScheduler.Alarm) -> AlarmManager.AlarmConfiguration<WeekdotAlarmData> {
        let title = a.item.displayTitle
        let alert = AlarmPresentation.Alert(
            title: "\(title)",
            stopButton: AlarmButton(text: "Stop", textColor: .white, systemImageName: "stop.circle")
        )
        let attributes = AlarmAttributes<WeekdotAlarmData>(
            presentation: AlarmPresentation(alert: alert),
            metadata: WeekdotAlarmData(eventID: a.item.eventIdentifier),
            tintColor: Color.weekdotRed
        )
        return AlarmManager.AlarmConfiguration<WeekdotAlarmData>.alarm(schedule: .fixed(a.fire), attributes: attributes)
    }
    #endif
}

#if os(iOS) && canImport(AlarmKit)
@available(iOS 26.0, *)
struct WeekdotAlarmData: AlarmMetadata {
    var eventID: String
}
#endif
