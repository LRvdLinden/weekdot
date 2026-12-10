import Foundation

/// Focus filter (1.1.0): when a Focus with a Weekdot filter is on (for example Work), only the calendars of the chosen
/// calendar set are shown, in the app and in the widgets. This is kept on this device only (in the app group), not in
/// iCloud: a Focus on the iPhone must not change the calendars on the Mac.
enum FocusOverride {
    private static let setKey = "focus.setID"
    private static let calendarsKey = "focus.calendarIDs"
    private static let nameKey = "focus.setName"

    /// Calendar IDs to show while the Focus is on; nil = no Focus filter.
    static var calendarIDs: Set<String>? {
        guard Weekdot.groupDefaults.string(forKey: setKey) != nil,
              let ids = Weekdot.groupDefaults.stringArray(forKey: calendarsKey) else { return nil }
        return Set(ids)
    }

    static var setName: String? { Weekdot.groupDefaults.string(forKey: nameKey) }

    static func apply(setID: UUID?, name: String?, calendarIDs: [String]) {
        let d = Weekdot.groupDefaults
        if let setID {
            d.set(setID.uuidString, forKey: setKey)
            d.set(calendarIDs, forKey: calendarsKey)
            d.set(name, forKey: nameKey)
        } else {
            d.removeObject(forKey: setKey)
            d.removeObject(forKey: calendarsKey)
            d.removeObject(forKey: nameKey)
        }
        NotificationCenter.default.post(name: changed, object: nil)
    }

    static let changed = Notification.Name("WeekdotFocusOverrideChanged")

    /// Adds every calendar that is not in the Focus set to `hidden`.
    static func hidden(_ hidden: Set<String>, allCalendarIDs: [String]) -> Set<String> {
        guard let keep = calendarIDs else { return hidden }
        return hidden.union(allCalendarIDs.filter { !keep.contains($0) })
    }
}
