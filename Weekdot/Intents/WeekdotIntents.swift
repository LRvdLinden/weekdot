import AppIntents
import Foundation
#if canImport(WidgetKit)
import WidgetKit
#endif

// MARK: - Siri & Shortcuts (1.1.0)
//
// "Hey Siri, add to Weekdot", "What's my next event in Weekdot?", "What's on today in Weekdot?", "Open the week in
// Weekdot", plus a Focus filter that shows one calendar set while a Focus is on. All of it runs on the device.

/// The calendar store an intent works with: the app's own when Weekdot is running, otherwise a new one.
@MainActor
enum IntentStore {
    private static var own: CalendarStore?

    static var store: CalendarStore {
        if let s = HomeyService.shared.calendarStore ?? NotificationScheduler.store { return s }
        if let own { return own }
        let s = CalendarStore()
        s.reload()
        own = s
        return s
    }
}

/// "Lunch with Sam tomorrow at 1 pm": the same recognition as Quick Add.
struct AddEventIntent: AppIntent {
    static var title: LocalizedStringResource { "Add Event" }
    static var description: IntentDescription? {
        IntentDescription("Adds an event to Weekdot. Say what and when, for example “Lunch with Sam tomorrow at 1 pm”.")
    }

    @Parameter(title: "Event", requestValueDialog: IntentDialog("What would you like to add?"))
    var text: String

    static var parameterSummary: some ParameterSummary { Summary("Add \(\.$text) to Weekdot") }

    init() {}

    @MainActor
    func perform() async throws -> some IntentResult & ProvidesDialog & ReturnsValue<String> {
        let store = IntentStore.store
        let s = store.synced.settings
        let cal = s.calendar
        let now = Date()
        let hour = cal.date(from: cal.dateComponents([.year, .month, .day, .hour], from: now)) ?? now
        let p = QuickAddParser.parse(text, fallback: hour.addingTimeInterval(3600), duration: s.defaultDurationMinutes, calendar: cal)
        var d = LocalEventData()
        d.title = p.title.isEmpty ? String(localized: "New Event") : p.title
        d.isAllDay = p.allDay
        d.start = p.start
        d.end = p.allDay ? p.start : p.end
        if p.allDay { d.alarms = s.defaultAllDayAlarmMinutes.map { [$0] } ?? [] }
        else if s.defaultAlarmMinutes >= 0 { d.alarms = [s.defaultAlarmMinutes] }
        guard store.saveEvent(d, calendarID: store.defaultCalendarID, existing: nil, span: .thisEvent) else {
            let msg = String(localized: "Weekdot could not add the event.")
            return .result(value: msg, dialog: IntentDialog(stringLiteral: msg))
        }
        let when = p.allDay ? p.start.formatted(.dateTime.weekday(.wide).day().month(.wide))
                            : Fmt.dateTime(p.start, date: .complete)
        let msg = String(localized: "Added “\(d.title)” on \(when).")
        return .result(value: msg, dialog: IntentDialog(stringLiteral: msg))
    }
}

/// The event that is on now or comes next.
struct NextEventIntent: AppIntent {
    static var title: LocalizedStringResource { "Next Event" }
    static var description: IntentDescription? { IntentDescription("Tells your current or next event in Weekdot.") }

    init() {}

    @MainActor
    func perform() async throws -> some IntentResult & ProvidesDialog & ReturnsValue<String> {
        let store = IntentStore.store
        let cal = store.synced.settings.calendar
        let now = Date()
        let items = store.events(from: cal.startOfDay(for: now), to: cal.addingDays(60, to: now))
            .filter { !$0.isAllDay && !$0.isDeclined && !$0.isReminder && $0.end > now }
            .sorted { $0.start < $1.start }
        guard let e = items.first else {
            let msg = String(localized: "Nothing planned in the next 60 days.")
            return .result(value: msg, dialog: IntentDialog(stringLiteral: msg))
        }
        let msg: String
        if e.start <= now {
            msg = String(localized: "Now: “\(e.displayTitle)”, until \(Fmt.time(e.end)).")
        } else if cal.isDateInToday(e.start) {
            msg = String(localized: "Next: “\(e.displayTitle)” today at \(Fmt.time(e.start)).")
        } else {
            msg = String(localized: "Next: “\(e.displayTitle)” on \(Fmt.dateTime(e.start, date: .complete)).")
        }
        return .result(value: msg, dialog: IntentDialog(stringLiteral: msg))
    }
}

/// Today's events, read out or shown.
struct TodayEventsIntent: AppIntent {
    static var title: LocalizedStringResource { "Today's Events" }
    static var description: IntentDescription? { IntentDescription("Tells today's events in Weekdot.") }

    init() {}

    @MainActor
    func perform() async throws -> some IntentResult & ProvidesDialog & ReturnsValue<String> {
        let store = IntentStore.store
        let cal = store.synced.settings.calendar
        let day = cal.startOfDay(for: Date())
        let items = store.events(from: day, to: cal.addingDays(1, to: day))
            .filter { !$0.isDeclined && !($0.isReminder && $0.isCompleted) }
            .sorted { ($0.isAllDay ? 0 : 1, $0.start) < ($1.isAllDay ? 0 : 1, $1.start) }
        guard !items.isEmpty else {
            let msg = String(localized: "Nothing planned for this day.")
            return .result(value: msg, dialog: IntentDialog(stringLiteral: msg))
        }
        let parts = items.prefix(8).map { e in
            (e.isAllDay ? String(localized: "all-day") : Fmt.time(e.start)) + " " + e.displayTitle
        }
        var list = parts.joined(separator: ", ")
        if items.count > 8 { list += ", " + String(localized: "+\(items.count - 8) more") }
        let msg = String(localized: "Today: \(list).")
        return .result(value: msg, dialog: IntentDialog(stringLiteral: msg))
    }
}

/// 1.1.1 (111): sends the schedule to Homey and adds the events made in Homey Flows, in the background (Weekdot does
/// not open). Meant for personal automations at set times (Shortcuts › Automation › Time of Day), because iOS decides
/// itself when Weekdot may run in the background. The ready-made shortcut is at weekdot.com/shortcut/homey.
struct UpdateHomeyIntent: AppIntent {
    static var title: LocalizedStringResource { "Update Homey" }
    static var description: IntentDescription? {
        IntentDescription("Sends your events to Homey and adds the events made in Homey Flows.")
    }
    static var openAppWhenRun: Bool { false }

    init() {}

    @MainActor
    func perform() async throws -> some IntentResult & ProvidesDialog & ReturnsValue<String> {
        let homey = HomeyService.shared
        guard homey.isLinked else {
            let msg = String(localized: "Weekdot is not linked to Homey.")
            return .result(value: msg, dialog: IntentDialog(stringLiteral: msg))
        }
        let store = IntentStore.store
        store.reload()
        await homey.sync(store: store, force: true)
        let msg = homey.lastError ?? String(localized: "Homey is up to date.")
        return .result(value: msg, dialog: IntentDialog(stringLiteral: msg))
    }
}

struct WeekdotShortcuts: AppShortcutsProvider {
    static var appShortcuts: [AppShortcut] {
        AppShortcut(intent: AddEventIntent(),
                    phrases: ["Add to \(.applicationName)",
                              "Add an event in \(.applicationName)",
                              "New event in \(.applicationName)"],
                    shortTitle: "Add Event", systemImageName: "plus")
        AppShortcut(intent: NextEventIntent(),
                    phrases: ["What's my next event in \(.applicationName)",
                              "Next event in \(.applicationName)"],
                    shortTitle: "Next Event", systemImageName: "clock")
        AppShortcut(intent: TodayEventsIntent(),
                    phrases: ["What's on today in \(.applicationName)",
                              "Today in \(.applicationName)"],
                    shortTitle: "Today's Events", systemImageName: "calendar")
        AppShortcut(intent: OpenWeekdotIntent(),
                    phrases: ["Open \(\.$destination) in \(.applicationName)"],
                    shortTitle: "Open in Weekdot", systemImageName: "arrow.up.forward.app")
        AppShortcut(intent: UpdateHomeyIntent(),
                    phrases: ["Update Homey in \(.applicationName)",
                              "Sync \(.applicationName) with Homey"],
                    shortTitle: "Update Homey", systemImageName: "arrow.triangle.2.circlepath")
    }
}

// MARK: - Focus filter

/// A calendar set ("Work", "Family") for the Focus filter.
struct CalendarSetEntity: AppEntity {
    let id: UUID
    let name: String

    static var typeDisplayRepresentation: TypeDisplayRepresentation { TypeDisplayRepresentation(name: "Calendar Set") }
    var displayRepresentation: DisplayRepresentation { DisplayRepresentation(title: "\(name)") }
    static var defaultQuery = CalendarSetQuery()
}

struct CalendarSetQuery: EntityQuery {
    init() {}

    @MainActor
    func entities(for identifiers: [UUID]) async throws -> [CalendarSetEntity] {
        all().filter { identifiers.contains($0.id) }
    }

    @MainActor
    func suggestedEntities() async throws -> [CalendarSetEntity] { all() }

    @MainActor
    private func all() -> [CalendarSetEntity] {
        SyncedStore.shared.sets.map { CalendarSetEntity(id: $0.id, name: $0.name) }
    }
}

/// Settings › Focus › (a Focus) › Add Filter › Weekdot: show only this calendar set while the Focus is on.
struct WeekdotFocusFilter: SetFocusFilterIntent {
    static var title: LocalizedStringResource { "Show Calendar Set" }
    static var description: IntentDescription? {
        IntentDescription("Shows only the calendars of a calendar set while this Focus is on, in Weekdot and its widgets.")
    }

    @Parameter(title: "Calendar Set")
    var calendarSet: CalendarSetEntity?

    var displayRepresentation: DisplayRepresentation {
        if let calendarSet { return DisplayRepresentation(title: "\(calendarSet.name)") }
        return DisplayRepresentation(title: "All Calendars")
    }

    init() {}

    func perform() async throws -> some IntentResult {
        await MainActor.run {
            let set = calendarSet.flatMap { e in SyncedStore.shared.sets.first { $0.id == e.id } }
            FocusOverride.apply(setID: set?.id, name: set?.name, calendarIDs: set?.calendarIDs ?? [])
        }
        #if canImport(WidgetKit)
        WidgetCenter.shared.reloadAllTimelines()
        #endif
        return .result()
    }
}
