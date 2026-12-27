import SwiftUI
import UserNotifications
#if os(iOS)
import UIKit
#elseif os(macOS)
import AppKit
#endif

// MARK: - 1.1.4: app icon choice and the week / day number on the app icon

/// The app icons. iPhone and iPad use alternate app icons (asset catalog "AppIcon-…"); the Mac shows the
/// chosen icon in the Dock while Weekdot runs (image set "MacIcon-…").
struct AppIconChoice: Identifiable, Hashable {
    let id: String
    let iconName: String?
    let title: LocalizedStringKey

    static func == (a: AppIconChoice, b: AppIconChoice) -> Bool { a.id == b.id }
    func hash(into h: inout Hasher) { h.combine(id) }

    static let all: [AppIconChoice] = [
        .init(id: "standard", iconName: nil, title: "Standard"),
        .init(id: "black", iconName: "AppIcon-Black", title: "Black"),
        .init(id: "night", iconName: "AppIcon-Night", title: "Night"),
        .init(id: "red", iconName: "AppIcon-Red", title: "Red"),
        .init(id: "blue", iconName: "AppIcon-Blue", title: "Blue"),
        .init(id: "green", iconName: "AppIcon-Green", title: "Green"),
        .init(id: "purple", iconName: "AppIcon-Purple", title: "Purple"),
        .init(id: "pink", iconName: "AppIcon-Pink", title: "Pink"),
    ]

    static let macKey = "macAppIcon"

    @MainActor static var current: AppIconChoice {
        #if os(iOS)
        let name = UIApplication.shared.alternateIconName
        return all.first { $0.iconName == name } ?? all[0]
        #else
        let id = UserDefaults.standard.string(forKey: macKey) ?? "standard"
        return all.first { $0.id == id } ?? all[0]
        #endif
    }

    @MainActor static var isSupported: Bool {
        #if os(iOS)
        return UIApplication.shared.supportsAlternateIcons
        #else
        return true
        #endif
    }

    /// Sets the icon. Returns false when the system refused.
    @MainActor static func choose(_ c: AppIconChoice) async -> Bool {
        #if os(iOS)
        guard UIApplication.shared.alternateIconName != c.iconName else { return true }
        do {
            try await UIApplication.shared.setAlternateIconName(c.iconName)
            return true
        } catch {
            return false
        }
        #else
        UserDefaults.standard.set(c.id, forKey: macKey)
        applyMac()
        return true
        #endif
    }

    #if os(macOS)
    /// The chosen icon in the Dock (only while Weekdot runs; a closed app shows its standard icon).
    @MainActor static func applyMac() {
        let c = current
        NSApp.applicationIconImage = c.iconName == nil ? nil : NSImage(named: "MacIcon-" + c.id)
    }
    #endif
}

/// What the app icon badge shows.
enum IconBadgeMode: String, CaseIterable, Identifiable {
    case off, week, day
    var id: String { rawValue }

    var title: LocalizedStringKey {
        switch self {
        case .off: return "Off"
        case .week: return "Week Number"
        case .day: return "Day of the Month"
        }
    }
}

/// The week or day number as the badge on the app icon. The current number is set right away; the next changes
/// (midnight or the start of the next week) are badge-only notifications that iOS / macOS deliver silently, so
/// the number also changes while Weekdot is closed. They are planned again whenever Weekdot plans its alerts
/// (opening the app, background refresh, changes).
enum IconBadge {
    static let key = "iconBadge"
    /// Pending notifications kept for badge changes (iOS allows 64 per app; alerts use the rest).
    static let slots = 4
    private static let prefix = "wdbadge."

    static var mode: IconBadgeMode {
        IconBadgeMode(rawValue: UserDefaults.standard.string(forKey: key) ?? "") ?? .off
    }

    static func value(for mode: IconBadgeMode, at date: Date, calendar cal: Calendar) -> Int {
        switch mode {
        case .off: return 0
        case .week: return cal.component(.weekOfYear, from: date)
        case .day: return cal.component(.day, from: date)
        }
    }

    /// The next moment the number changes: midnight, or the start of the next week.
    static func nextChange(after date: Date, mode: IconBadgeMode, calendar cal: Calendar) -> Date? {
        switch mode {
        case .off:
            return nil
        case .day:
            return cal.date(byAdding: .day, value: 1, to: cal.startOfDay(for: date))
        case .week:
            return cal.dateInterval(of: .weekOfYear, for: date)?.end
        }
    }

    /// Asks for badge permission when it was never asked. Returns whether badges are allowed.
    static func requestPermission() async -> Bool {
        let center = UNUserNotificationCenter.current()
        let s = await center.notificationSettings()
        if s.authorizationStatus == .notDetermined {
            _ = try? await center.requestAuthorization(options: [.alert, .sound, .badge])
        }
        return await center.notificationSettings().badgeSetting == .enabled
    }

    static func update(calendar cal: Calendar) async {
        let center = UNUserNotificationCenter.current()
        let old = await center.pendingNotificationRequests().map(\.identifier).filter { $0.hasPrefix(prefix) }
        center.removePendingNotificationRequests(withIdentifiers: old)
        let m = mode
        guard m != .off else {
            if UserDefaults.standard.bool(forKey: key + ".set") {
                try? await center.setBadgeCount(0)
                UserDefaults.standard.set(false, forKey: key + ".set")
            }
            return
        }
        guard await center.notificationSettings().badgeSetting == .enabled else { return }
        let now = Date()
        try? await center.setBadgeCount(value(for: m, at: now, calendar: cal))
        UserDefaults.standard.set(true, forKey: key + ".set")
        var t = now
        for i in 0..<slots {
            guard let next = nextChange(after: t, mode: m, calendar: cal) else { break }
            let content = UNMutableNotificationContent()
            content.badge = NSNumber(value: value(for: m, at: next, calendar: cal))
            var comps = cal.dateComponents([.year, .month, .day, .hour, .minute, .second], from: next)
            comps.second = (comps.second ?? 0) + 1
            let trigger = UNCalendarNotificationTrigger(dateMatching: comps, repeats: false)
            try? await center.add(UNNotificationRequest(identifier: prefix + String(i), content: content, trigger: trigger))
            t = next
        }
    }
}
