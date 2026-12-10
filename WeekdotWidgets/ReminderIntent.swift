import AppIntents
import EventKit
import WidgetKit

/// Tick off a reminder right in the widget (1.1.0). Runs in the widget; Weekdot's calendar access covers it.
struct ToggleReminderIntent: AppIntent {
    static var title: LocalizedStringResource { "Mark as Completed" }
    static var isDiscoverable: Bool { false }

    @Parameter(title: "Reminder")
    var identifier: String

    init() {}
    init(identifier: String) { self.identifier = identifier }

    func perform() async throws -> some IntentResult {
        let store = EKEventStore()
        if let r = store.calendarItem(withIdentifier: identifier) as? EKReminder {
            r.isCompleted.toggle()
            try? store.save(r, commit: true)
            WidgetSnapshot.setReminder(identifier, completed: r.isCompleted)
        }
        WidgetCenter.shared.reloadAllTimelines()
        return .result()
    }
}
