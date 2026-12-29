import Foundation

/// 1.1.5 (121): finds events that overlap a new or changed event (Settings › New Events › Warn About Overlapping Events).
/// All-day events, reminders, declined events and events shown as Free don't count.
extension CalendarStore {
    func conflicts(start: Date, end: Date, excluding item: EventItem? = nil) -> [EventItem] {
        guard end > start else { return [] }
        return events(from: start, to: end).filter { e in
            !e.isAllDay && !e.isReminder && !e.isDeclined && !e.isFree
                && e.start < end && e.end > start
                && e.eventIdentifier != item?.eventIdentifier
        }
        .sorted { $0.start < $1.start }
    }

    /// "Overlaps with Lunch (12:00 – 13:00)" or "… and 2 more".
    static func conflictMessage(_ list: [EventItem]) -> String {
        guard let first = list.first else { return "" }
        let one = first.displayTitle + " (" + Fmt.time(first.start) + " – " + Fmt.time(first.end) + ")"
        if list.count == 1 { return String(localized: "Overlaps with \(one).") }
        return String(localized: "Overlaps with \(one) and \((list.count - 1).formatted()) more.")
    }
}
