import Foundation

// MARK: - View modes and settings

enum CalendarViewMode: String, Codable, CaseIterable, Identifiable {
    // Keep the existing raw values for users upgrading from 1.0.0.
    // 1.1.5 (121): quarter sits between Month & List and Year in menus (raw values stay the same).
    case list, day, days, week, weeks, month, monthList, quarter, year
    var id: String { rawValue }

    var titleKey: String {
        switch self {
        case .list: return "List"
        case .day: return "Day"
        case .days: return "Multiple Days"
        case .week: return "Week"
        case .weeks: return "Multiple Weeks"
        case .month: return "Mini Month"
        case .monthList: return "Month & List"
        case .quarter: return "Quarter"
        case .year: return "Year"
        }
    }

    var symbol: String {
        switch self {
        case .list: return "list.bullet"
        case .day: return "calendar.day.timeline.left"
        case .days: return "calendar.day.timeline.right"
        case .week: return "calendar"
        case .weeks: return "calendar.badge.clock"
        case .month: return "square.grid.3x3"
        case .monthList: return "rectangle.split.1x2"
        case .quarter: return "rectangle.split.3x1"
        case .year: return "square.grid.4x3.fill"
        }
    }
}

enum AppearanceMode: String, Codable, CaseIterable, Identifiable {
    case system, light, dark
    var id: String { rawValue }
    var titleKey: String {
        switch self {
        case .system: return "Automatic"
        case .light: return "Light"
        case .dark: return "Dark"
        }
    }
}

enum EventStyleMode: String, Codable, CaseIterable, Identifiable {
    case tinted, filled, outlined
    var id: String { rawValue }
    var titleKey: String {
        switch self {
        case .tinted: return "Tinted"
        case .filled: return "Filled"
        case .outlined: return "Outlined"
        }
    }
}

enum WeekLayout: String, Codable, CaseIterable, Identifiable {
    case grid, timeline
    var id: String { rawValue }
    var titleKey: String { self == .grid ? "Grid" : "Timeline" }
}

/// 1.1.1: order of the days in the week grid. Columns = Mon–Wed down the left, Thu–Sun down the right.
/// Rows = left to right per row: Mon Tue / Wed Thu / Fri Sat-Sun.
enum WeekGridOrder: String, Codable, CaseIterable, Identifiable {
    case columns, rows
    var id: String { rawValue }
    var titleKey: String { self == .columns ? "Top to Bottom" : "Left to Right" }
}

enum TemperatureUnit: String, Codable, CaseIterable, Identifiable {
    case system, celsius, fahrenheit
    var id: String { rawValue }
    var titleKey: String {
        switch self {
        case .system: return "Automatic"
        case .celsius: return "Celsius"
        case .fahrenheit: return "Fahrenheit"
        }
    }
}

/// How times are shown everywhere in Weekdot (app, widgets, watch).
enum TimeFormat: String, Codable, CaseIterable, Identifiable {
    case system, h24, h12
    var id: String { rawValue }
    var titleKey: String {
        switch self {
        case .system: return "Automatic"
        case .h24: return "24-Hour"
        case .h12: return "12-Hour (AM/PM)"
        }
    }
}

struct AppSettings: Codable, Equatable {
    /// 0 = follow the system, 1 = Sunday … 7 = Saturday.
    var firstWeekday: Int = 0
    /// Kept to decode old settings. Week view always shows seven days in 1.0.0.
    var weekDayCount: Int = 7
    var multiDayCount: Int = 3
    var multiWeekCount: Int = 2
    var defaultView: CalendarViewMode = .week
    /// Week view as day boxes (grid, default) or as a time line.
    var weekLayout: WeekLayout = .grid
    /// 1.1.1: day order in the week grid.
    var weekGridOrder: WeekGridOrder = .columns
    var hourHeight: Double = 52
    var dayStartHour: Int = 7
    var showWeekNumbers: Bool = true
    var shadeWeekends: Bool = true
    /// 1.1.5: thin line at every half hour in the time grid.
    var halfHourLines: Bool = true
    /// 1.1.5: today's column / cell gets a light tint in every view.
    var highlightToday: Bool = true
    /// 1.1.5: the current-time line runs over all days in the time grid (strong on today).
    var nowLineAllDays: Bool = true
    /// 1.1.5 (119): "Happy New Year" from team Weekdot at 00:00 on 1 January, local time.
    /// Build 120: no longer a setting (always on); kept so settings from build 119 still decode.
    var newYearGreeting: Bool = true
    /// 1.1.5 (121): the quarter view starts at the current week (13 weeks) instead of the first month of the quarter.
    var quarterFromThisWeek: Bool = false
    /// 1.1.5 (121): second hour column in the time grid (off = nil). The label is shown above the column.
    var secondTimeZone: String? = nil
    var secondTimeZoneLabel: String = ""
    /// 1.1.5 (121): warn when a new or changed event overlaps another one (events shown as Free don't count).
    var conflictWarning: Bool = true
    /// 1.1.5 (121): events in these calendars ring as an alarm (AlarmKit on iPhone and iPad, iOS 26 and later).
    var alarmCalendarIDs: [String] = []
    /// 1.1.5 (121): single events that ring as an alarm (event identifier).
    var alarmEventIDs: [String] = []
    var defaultDurationMinutes: Int = 60
    /// Minutes before the start; -1 = no alert.
    var defaultAlarmMinutes: Int = 15
    var defaultCalendarID: String? = nil
    var hiddenCalendarIDs: [String] = []
    var appearance: AppearanceMode = .system
    var eventStyle: EventStyleMode = .tinted
    var textScale: Double = 1.0
    var showWeather: Bool = true
    var temperatureUnit: TemperatureUnit = .system
    var snapMinutes: Int = 15
    var showDeclined: Bool = true
    var showYearHeatmap: Bool = true
    var autofillFromHistory: Bool = true
    var accentHex: String? = nil
    var activeSetID: UUID? = nil
    /// Also show the calendars of the Apple Calendar app (iCloud, Google, Exchange …).
    var useAppleCalendar: Bool = true
    var onboardingDone: Bool = false
    /// Like Apple Calendar: show all times in this time zone (nil = off).
    var timeZoneOverride: String? = nil
    /// "none", "chinese", "hebrew", "islamic", "persian", "indian", "japanese", "buddhist"
    var alternateCalendar: String = "none"
    var showReminders: Bool = false
    /// Default alert for all-day events (minutes before 00:00; negative = on the day, e.g. -540 = 09:00). nil = none.
    var defaultAllDayAlarmMinutes: Int? = nil
    /// Alert for birthdays (same encoding as all-day). nil = none.
    var birthdayAlarmMinutes: Int? = nil
    var locationSuggestions: Bool = true
    var showBirthdays: Bool = true
    /// Weekdot also sends the alerts of Apple Calendar events (on by default).
    var alertsForAllCalendars: Bool = true
    var timeFormat: TimeFormat = .system
    /// Calendars (Weekdot or Apple) that Weekdot does NOT alert for. Everything else, also every new calendar, alerts.
    var mutedAlertCalendarIDs: [String] = []
    /// 1.1.0: a morning notification with the day's events ("Daily overview"), at this many minutes after midnight.
    var dailyOverview: Bool = false
    var dailyOverviewMinutes: Int = 450
    /// 1.1.0: Live Activity on the Lock Screen and in the Dynamic Island for the current or next event (iPhone).
    var liveActivities: Bool = true
    /// 1.1.0: mini calendar with the next events in the Mac menu bar.
    var menuBarExtra: Bool = true

    init() {}

    enum CodingKeys: String, CodingKey {
        case firstWeekday, weekDayCount, multiDayCount, multiWeekCount, defaultView, weekLayout, hourHeight, dayStartHour, showWeekNumbers, shadeWeekends,
             defaultDurationMinutes, defaultAlarmMinutes, defaultCalendarID, hiddenCalendarIDs, appearance,
             eventStyle, textScale, showWeather, temperatureUnit, snapMinutes, showDeclined, showYearHeatmap,
             autofillFromHistory, accentHex, activeSetID, useAppleCalendar, onboardingDone, timeZoneOverride,
             alternateCalendar, showReminders, defaultAllDayAlarmMinutes, birthdayAlarmMinutes, locationSuggestions,
             showBirthdays, timeFormat, mutedAlertCalendarIDs, dailyOverview, dailyOverviewMinutes, liveActivities, menuBarExtra,
             weekGridOrder, halfHourLines, highlightToday, nowLineAllDays, newYearGreeting,
             quarterFromThisWeek, secondTimeZone, secondTimeZoneLabel, conflictWarning, alarmCalendarIDs, alarmEventIDs
        // New key name so the old "off" default from build 7 doesn't stick: alerts are on for everyone.
        case alertsForAllCalendars = "alertsForAllCalendarsOn"
    }

    // Tolerant decoding: new settings get their default instead of wiping everything.
    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        let d = AppSettings()
        firstWeekday = (try? c.decode(Int.self, forKey: .firstWeekday)) ?? d.firstWeekday
        weekDayCount = (try? c.decode(Int.self, forKey: .weekDayCount)) ?? d.weekDayCount
        multiDayCount = (try? c.decode(Int.self, forKey: .multiDayCount)) ?? d.multiDayCount
        multiWeekCount = (try? c.decode(Int.self, forKey: .multiWeekCount)) ?? d.multiWeekCount
        defaultView = (try? c.decode(CalendarViewMode.self, forKey: .defaultView)) ?? d.defaultView
        weekLayout = (try? c.decode(WeekLayout.self, forKey: .weekLayout)) ?? d.weekLayout
        hourHeight = (try? c.decode(Double.self, forKey: .hourHeight)) ?? d.hourHeight
        dayStartHour = (try? c.decode(Int.self, forKey: .dayStartHour)) ?? d.dayStartHour
        showWeekNumbers = (try? c.decode(Bool.self, forKey: .showWeekNumbers)) ?? d.showWeekNumbers
        shadeWeekends = (try? c.decode(Bool.self, forKey: .shadeWeekends)) ?? d.shadeWeekends
        defaultDurationMinutes = (try? c.decode(Int.self, forKey: .defaultDurationMinutes)) ?? d.defaultDurationMinutes
        defaultAlarmMinutes = (try? c.decode(Int.self, forKey: .defaultAlarmMinutes)) ?? d.defaultAlarmMinutes
        defaultCalendarID = try? c.decode(String.self, forKey: .defaultCalendarID)
        hiddenCalendarIDs = (try? c.decode([String].self, forKey: .hiddenCalendarIDs)) ?? d.hiddenCalendarIDs
        appearance = (try? c.decode(AppearanceMode.self, forKey: .appearance)) ?? d.appearance
        eventStyle = (try? c.decode(EventStyleMode.self, forKey: .eventStyle)) ?? d.eventStyle
        textScale = (try? c.decode(Double.self, forKey: .textScale)) ?? d.textScale
        showWeather = (try? c.decode(Bool.self, forKey: .showWeather)) ?? d.showWeather
        temperatureUnit = (try? c.decode(TemperatureUnit.self, forKey: .temperatureUnit)) ?? d.temperatureUnit
        snapMinutes = (try? c.decode(Int.self, forKey: .snapMinutes)) ?? d.snapMinutes
        showDeclined = (try? c.decode(Bool.self, forKey: .showDeclined)) ?? d.showDeclined
        showYearHeatmap = (try? c.decode(Bool.self, forKey: .showYearHeatmap)) ?? d.showYearHeatmap
        autofillFromHistory = (try? c.decode(Bool.self, forKey: .autofillFromHistory)) ?? d.autofillFromHistory
        accentHex = try? c.decode(String.self, forKey: .accentHex)
        activeSetID = try? c.decode(UUID.self, forKey: .activeSetID)
        useAppleCalendar = (try? c.decode(Bool.self, forKey: .useAppleCalendar)) ?? d.useAppleCalendar
        onboardingDone = (try? c.decode(Bool.self, forKey: .onboardingDone)) ?? d.onboardingDone
        timeZoneOverride = try? c.decode(String.self, forKey: .timeZoneOverride)
        alternateCalendar = (try? c.decode(String.self, forKey: .alternateCalendar)) ?? d.alternateCalendar
        showReminders = (try? c.decode(Bool.self, forKey: .showReminders)) ?? d.showReminders
        defaultAllDayAlarmMinutes = try? c.decode(Int.self, forKey: .defaultAllDayAlarmMinutes)
        birthdayAlarmMinutes = try? c.decode(Int.self, forKey: .birthdayAlarmMinutes)
        locationSuggestions = (try? c.decode(Bool.self, forKey: .locationSuggestions)) ?? d.locationSuggestions
        alertsForAllCalendars = (try? c.decode(Bool.self, forKey: .alertsForAllCalendars)) ?? d.alertsForAllCalendars
        showBirthdays = (try? c.decode(Bool.self, forKey: .showBirthdays)) ?? d.showBirthdays
        timeFormat = (try? c.decode(TimeFormat.self, forKey: .timeFormat)) ?? d.timeFormat
        mutedAlertCalendarIDs = (try? c.decode([String].self, forKey: .mutedAlertCalendarIDs)) ?? d.mutedAlertCalendarIDs
        dailyOverview = (try? c.decode(Bool.self, forKey: .dailyOverview)) ?? d.dailyOverview
        dailyOverviewMinutes = (try? c.decode(Int.self, forKey: .dailyOverviewMinutes)) ?? d.dailyOverviewMinutes
        liveActivities = (try? c.decode(Bool.self, forKey: .liveActivities)) ?? d.liveActivities
        menuBarExtra = (try? c.decode(Bool.self, forKey: .menuBarExtra)) ?? d.menuBarExtra
        weekGridOrder = (try? c.decode(WeekGridOrder.self, forKey: .weekGridOrder)) ?? d.weekGridOrder
        halfHourLines = (try? c.decode(Bool.self, forKey: .halfHourLines)) ?? d.halfHourLines
        highlightToday = (try? c.decode(Bool.self, forKey: .highlightToday)) ?? d.highlightToday
        nowLineAllDays = (try? c.decode(Bool.self, forKey: .nowLineAllDays)) ?? d.nowLineAllDays
        newYearGreeting = (try? c.decode(Bool.self, forKey: .newYearGreeting)) ?? d.newYearGreeting
        quarterFromThisWeek = (try? c.decode(Bool.self, forKey: .quarterFromThisWeek)) ?? d.quarterFromThisWeek
        secondTimeZone = try? c.decode(String.self, forKey: .secondTimeZone)
        secondTimeZoneLabel = (try? c.decode(String.self, forKey: .secondTimeZoneLabel)) ?? d.secondTimeZoneLabel
        conflictWarning = (try? c.decode(Bool.self, forKey: .conflictWarning)) ?? d.conflictWarning
        alarmCalendarIDs = (try? c.decode([String].self, forKey: .alarmCalendarIDs)) ?? d.alarmCalendarIDs
        alarmEventIDs = (try? c.decode([String].self, forKey: .alarmEventIDs)) ?? d.alarmEventIDs
    }

    /// Does Weekdot alert for events in this calendar? (Before 1.0.9 there was one switch for all Apple calendars:
    /// when that is still off, Apple calendars stay silent until the user picks calendars in the new screen.)
    func alerts(forCalendarID id: String, isApple: Bool) -> Bool {
        if isApple && !alertsForAllCalendars { return false }
        return !mutedAlertCalendarIDs.contains(id)
    }

    /// 1.1.5 (121): does this event ring as an alarm?
    func ringsAsAlarm(_ item: EventItem) -> Bool {
        alarmEventIDs.contains(item.eventIdentifier) || alarmCalendarIDs.contains(item.calendarID)
    }

    /// 1.1.5 (121): the second time zone of the time grid, or nil when it is off.
    var secondZone: TimeZone? { secondTimeZone.flatMap(TimeZone.init(identifier:)) }

    /// 1.1.5 (121): short label above the second hour column ("NYC"), or the zone's abbreviation.
    var secondZoneLabel: String {
        let t = secondTimeZoneLabel.trimmingCharacters(in: .whitespaces)
        if !t.isEmpty { return String(t.prefix(5)) }
        return secondZone?.abbreviation() ?? ""
    }

    /// The calendar used for all date math (respects the chosen first weekday).
    var calendar: Calendar {
        var c = Calendar.autoupdatingCurrent
        if (1...7).contains(firstWeekday) { c.firstWeekday = firstWeekday }
        c.minimumDaysInFirstWeek = Calendar.autoupdatingCurrent.minimumDaysInFirstWeek
        if let id = timeZoneOverride, let tz = TimeZone(identifier: id) { c.timeZone = tz }
        return c
    }

    var clampedDayCount: Int { max(1, min(7, weekDayCount)) }
    var clampedMultiDayCount: Int { max(2, min(6, multiDayCount)) }
    var clampedMultiWeekCount: Int { max(2, min(4, multiWeekCount)) }
}

// MARK: - Synced user content

/// Per-event look (emoji + colour) that Weekdot keeps on top of the calendar data.
struct EventStyle: Codable, Hashable {
    var emoji: String?
    var colorHex: String?
    /// Travel time before the event (minutes), shown in the views.
    var travelMinutes: Int?
    /// Hidden by Weekdot (older versions; whole series). New hides are stored as `HiddenEvent`s per occurrence.
    var hidden: Bool?
    /// When the style was last set; the oldest styles are dropped first when the iCloud store gets full.
    var usedAt: Date?

    var isEmpty: Bool {
        (emoji ?? "").isEmpty && (colorHex ?? "").isEmpty && (travelMinutes ?? 0) == 0 && hidden != true
    }

    init(emoji: String? = nil, colorHex: String? = nil, travelMinutes: Int? = nil, hidden: Bool? = nil) {
        self.emoji = emoji; self.colorHex = colorHex; self.travelMinutes = travelMinutes; self.hidden = hidden
    }
}

/// An event the user hid in Weekdot (a read-only event that was "deleted", or replaced by an edited Weekdot copy).
/// Only that one occurrence is hidden; `start == nil` means the whole series (older Weekdot versions).
struct HiddenEvent: Codable, Hashable, Identifiable {
    var key: String
    var start: Date?
    var title: String
    var calendarTitle: String = ""
    var hiddenAt: Date = Date()

    var id: String { start.map { Self.id(key: key, start: $0) } ?? key }
    static func id(key: String, start: Date) -> String { key + "@" + String(Int(start.timeIntervalSince1970)) }
}

/// Automatically gives events an emoji and/or colour when the title contains a keyword.
struct StyleRule: Codable, Identifiable, Hashable {
    var id = UUID()
    var keyword: String
    var emoji: String?
    var colorHex: String?
    var enabled: Bool = true

    func matches(_ title: String) -> Bool {
        let k = keyword.trimmingCharacters(in: .whitespaces)
        guard enabled, !k.isEmpty else { return false }
        return title.range(of: k, options: [.caseInsensitive, .diacriticInsensitive]) != nil
    }
}

/// A saved event that can be added with one tap.
struct EventTemplate: Codable, Identifiable, Hashable {
    var id = UUID()
    var name: String
    var title: String
    var location: String = ""
    var notes: String = ""
    var urlString: String = ""
    var durationMinutes: Int = 60
    var isAllDay: Bool = false
    var alarmMinutes: [Int] = []
    var calendarID: String? = nil
    var emoji: String? = nil
    var colorHex: String? = nil
    /// Optional fixed start time (minutes after midnight).
    var startMinutes: Int? = nil
}

/// A named selection of visible calendars ("Work", "Family", …).
struct CalendarSet: Codable, Identifiable, Hashable {
    var id = UUID()
    var name: String
    var calendarIDs: [String]
}

/// What Weekdot remembers about earlier events with the same title (for auto-fill).
struct TitleMemory: Codable, Hashable {
    var title: String
    var durationMinutes: Int
    var location: String
    var alarmMinutes: [Int]
    var calendarID: String?
    var isAllDay: Bool
    var lastUsed: Date
}

// MARK: - Render model

/// A lightweight, platform-neutral copy of an event occurrence.
struct EventItem: Identifiable, Hashable, Codable {
    var id: String
    var eventIdentifier: String
    var styleKey: String
    var title: String
    var location: String?
    var start: Date
    var end: Date
    var isAllDay: Bool
    var calendarID: String
    var calendarTitle: String
    var colorHex: String
    var emoji: String?
    var isRecurring: Bool
    var canEdit: Bool
    var isDeclined: Bool = false
    var hasAlarms: Bool = false
    /// Weekdot's own event (stored in Weekdot, synced via iCloud) instead of an Apple Calendar event.
    var isLocal: Bool = false
    var isFree: Bool = false
    var travelMinutes: Int = 0
    /// A reminder (from the Reminders app) shown in the calendar.
    var isReminder: Bool = false
    var isCompleted: Bool = false
    /// Video call found in the event's URL, location or notes (Join button).
    var conference: Conference? = nil

    var displayTitle: String {
        let t = title.isEmpty ? String(localized: "New Event") : title
        if let e = emoji, !e.isEmpty { return e + " " + t }
        return t
    }

    var durationMinutes: Int { max(0, Int(end.timeIntervalSince(start) / 60)) }

    /// Does this event cover any part of `day` (start of day)?
    func overlaps(dayStart: Date, dayEnd: Date) -> Bool {
        if isAllDay { return start < dayEnd && end > dayStart }
        return start < dayEnd && (end > dayStart || (end == start && start >= dayStart))
    }
}

/// Events written by the app for the widgets (works even when the widget may not read the calendar itself).
struct WidgetSnapshot: Codable {
    var generated: Date
    var firstWeekday: Int
    var items: [EventItem]
    /// Whether the app showed Apple calendars when it wrote this snapshot.
    var appleEnabled: Bool?

    static var fileURL: URL? { Weekdot.groupContainer?.appendingPathComponent("widget-snapshot.json") }

    static func load() -> WidgetSnapshot? {
        guard let url = fileURL, let data = try? Data(contentsOf: url) else { return nil }
        let dec = JSONDecoder()
        dec.dateDecodingStrategy = .secondsSince1970
        return try? dec.decode(WidgetSnapshot.self, from: data)
    }

    /// After ticking off a reminder in a widget: show it right away, before Weekdot writes a new snapshot.
    static func setReminder(_ identifier: String, completed: Bool) {
        guard var snap = load() else { return }
        for i in snap.items.indices where snap.items[i].isReminder && snap.items[i].eventIdentifier == identifier {
            snap.items[i].isCompleted = completed
        }
        snap.save()
    }

    func save() {
        guard let url = WidgetSnapshot.fileURL else { return }
        let enc = JSONEncoder()
        enc.dateEncodingStrategy = .secondsSince1970
        if let data = try? enc.encode(self) { try? data.write(to: url, options: .atomic) }
    }
}
