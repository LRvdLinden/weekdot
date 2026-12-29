import SwiftUI
import EventKit

/// What the event editor should open with.
struct EditorRequest: Identifiable {
    let id = UUID()
    /// Existing event to edit.
    var item: EventItem? = nil
    /// Start for a new event (nil = next round hour).
    var start: Date? = nil
    var allDay: Bool = false
    var template: EventTemplate? = nil
    /// Prefill a new event as a copy of this one.
    var duplicateOf: EventItem? = nil
    /// 1.1.2: what Quick Add found (title, place, notes, emoji, time), for "More Options…".
    var prefill: LocalEventData? = nil
}

/// A drag/drop change waiting for "this event / future events" on a repeating event.
struct PendingChange: Identifiable {
    enum Kind { case move(Date, Bool?), resize(Date), delete }
    let id = UUID()
    var item: EventItem
    var kind: Kind
}

struct UndoAction: Identifiable {
    let id = UUID()
    let text: String
    let perform: () -> Void
}

enum AppSheet: String, Identifiable {
    case calendars, search, settings, templates, rules, quickAdd, goToDate, print, insights
    var id: String { rawValue }
}

@MainActor
final class AppState: ObservableObject {
    /// The chosen view; remembered on this device so Weekdot reopens with it.
    @Published var mode: CalendarViewMode {
        didSet {
            guard mode != oldValue, !ScreenshotMode.isActive else { return }
            UserDefaults.standard.set(mode.rawValue, forKey: Self.lastModeKey)
        }
    }
    private static let lastModeKey = "lastViewMode"
    @Published var date: Date = Date()
    @Published var editor: EditorRequest?
    @Published var detail: EventItem?
    @Published var sheet: AppSheet?
    @Published var pendingChange: PendingChange?
    /// Copied event, waiting to be pasted in a time slot.
    @Published var clipboard: EventItem?
    /// +1 / -1 from keyboard commands.
    @Published var pendingStep: Int = 0
    @Published var isDraggingEvent = false
    @Published var toast: String?
    @Published var undo: UndoAction?

    init() {
        // Reopen with the last chosen view; the Start View setting is used until a view was chosen.
        if !ScreenshotMode.isActive,
           let raw = UserDefaults.standard.string(forKey: Self.lastModeKey),
           let last = CalendarViewMode(rawValue: raw) {
            mode = last
        } else {
            mode = SyncedStore.shared.settings.defaultView
        }
    }

    func suggestedStart(settings: AppSettings) -> Date {
        let cal = settings.calendar
        let now = Date()
        let base = cal.isDate(date, inSameDayAs: now) ? now : cal.date(on: date, minutes: 9 * 60)
        let comps = cal.dateComponents([.year, .month, .day, .hour], from: base)
        let hour = cal.date(from: comps) ?? base
        return cal.isDate(date, inSameDayAs: now) ? hour.addingTimeInterval(3600) : hour
    }

    /// The current week always starts on the configured first weekday.
    func weekStart(settings: AppSettings) -> Date {
        let cal = settings.calendar
        return cal.startOfWeek(for: date)
    }

    func step(_ direction: Int, settings: AppSettings) {
        let cal = settings.calendar
        withAnimation(.snappy(duration: 0.25)) {
            switch mode {
            case .day: date = cal.addingDays(direction, to: date)
            case .days: date = cal.addingDays(direction * settings.clampedMultiDayCount, to: date)
            case .week: date = cal.addingDays(direction * 7, to: date)
            case .weeks: date = cal.addingDays(direction * 7 * settings.clampedMultiWeekCount, to: date)
            case .month, .monthList: date = cal.date(byAdding: .month, value: direction, to: date) ?? date
            case .quarter:
                if settings.quarterFromThisWeek { date = cal.addingDays(direction * 7 * 13, to: date) }
                else { date = cal.date(byAdding: .month, value: 3 * direction, to: date) ?? date }
            case .year: date = cal.date(byAdding: .year, value: direction, to: date) ?? date
            case .list: date = cal.addingDays(direction * 30, to: date)
            }
        }
    }

    /// 1.1.5: whether the period on screen contains today (the Today button only shows when it doesn't).
    func showsToday(settings: AppSettings) -> Bool {
        let cal = settings.calendar
        let now = Date()
        func within(_ start: Date, days: Int) -> Bool { now >= start && now < cal.addingDays(days, to: start) }
        switch mode {
        case .day, .list: return cal.isDate(date, inSameDayAs: now)
        case .days: return within(cal.startOfDay(for: date), days: settings.clampedMultiDayCount)
        case .week: return within(weekStart(settings: settings), days: 7)
        case .weeks: return within(weekStart(settings: settings), days: 7 * settings.clampedMultiWeekCount)
        case .month, .monthList: return cal.isDate(date, equalTo: now, toGranularity: .month)
        case .quarter:
            let r = quarterRange(settings: settings)
            return now >= r.start && now < r.end
        case .year: return cal.isDate(date, equalTo: now, toGranularity: .year)
        }
    }

    /// 1.1.5 (121): the period of the quarter view: the calendar quarter of `date`, or 13 weeks from the week of `date`.
    func quarterRange(settings: AppSettings) -> (start: Date, end: Date) {
        let cal = settings.calendar
        if settings.quarterFromThisWeek {
            let s = cal.startOfWeek(for: date)
            return (s, cal.addingDays(7 * 13, to: s))
        }
        let m = cal.component(.month, from: date)
        var c = cal.dateComponents([.year], from: date)
        c.month = ((m - 1) / 3) * 3 + 1
        c.day = 1
        let s = cal.date(from: c).map { cal.startOfDay(for: $0) } ?? cal.startOfDay(for: date)
        return (s, cal.date(byAdding: .month, value: 3, to: s) ?? s)
    }

    func goToday() {
        withAnimation(.snappy(duration: 0.25)) { date = Date() }
    }

    func open(day: Date, mode newMode: CalendarViewMode = .day) {
        withAnimation(.snappy(duration: 0.25)) {
            date = day
            mode = newMode
        }
    }

    /// Shows a message with an Undo button for a few seconds.
    func offerUndo(_ text: String, _ perform: @escaping () -> Void) {
        let action = UndoAction(text: text, perform: perform)
        undo = action
        Task { @MainActor in
            try? await Task.sleep(nanoseconds: 6_000_000_000)
            if undo?.id == action.id { undo = nil }
        }
    }

    func showToast(_ text: String) {
        toast = text
        Task { @MainActor in
            try? await Task.sleep(nanoseconds: 2_200_000_000)
            if toast == text { toast = nil }
        }
    }
}
