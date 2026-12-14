import SwiftUI

// MARK: - Insights (1.1.2)
//
// How the week, month or year looks: time in events per calendar, the busiest day, the longest free block, video
// calls and a comparison with the period before. Weekdot computes every number itself; Apple Intelligence (when it
// is on and speaks the app language) only writes the summary sentence from those numbers. Everything stays on the
// device.

enum InsightsPeriod: String, CaseIterable, Identifiable {
    case week, month, year
    var id: String { rawValue }

    var component: Calendar.Component {
        switch self {
        case .week: return .weekOfYear
        case .month: return .month
        case .year: return .year
        }
    }
}

struct CalendarShare: Identifiable, Equatable {
    var id: String
    var title: String
    var colorHex: String
    var minutes: Int
}

struct Insights: Equatable {
    var period: InsightsPeriod
    var start: Date
    var end: Date
    /// Time in events, overlapping events counted once.
    var busyMinutes = 0
    var previousBusyMinutes = 0
    var eventCount = 0
    var allDayCount = 0
    var perCalendar: [CalendarShare] = []
    var busiestDay: Date?
    var busiestMinutes = 0
    /// Longest free stretch between 08:00 and 20:00 from now on, of an hour or more.
    var freeStart: Date?
    var freeEnd: Date?
    var videoCalls = 0
    var videoMinutes = 0
    /// Timed events of the period, for the AI summary.
    var events: [EventItem] = []

    var isEmpty: Bool { eventCount == 0 }
}

enum InsightsEngine {
    static func interval(_ period: InsightsPeriod, around date: Date, calendar cal: Calendar) -> DateInterval {
        cal.dateInterval(of: period.component, for: date) ?? DateInterval(start: cal.startOfDay(for: date), duration: 7 * 86_400)
    }

    /// Union of busy intervals per day, clipped to the day.
    private static func busyByDay(_ events: [EventItem], from: Date, to: Date, calendar cal: Calendar) -> [Date: [(Date, Date)]] {
        var map: [Date: [(Date, Date)]] = [:]
        for e in events where !e.isAllDay {
            var day = cal.startOfDay(for: max(e.start, from))
            while day < min(e.end, to) {
                let next = cal.addingDays(1, to: day)
                let s = max(e.start, day), en = min(e.end, next)
                if en > s { map[day, default: []].append((s, en)) }
                day = next
            }
        }
        for (k, v) in map {
            let sorted = v.sorted { $0.0 < $1.0 }
            var merged: [(Date, Date)] = []
            for iv in sorted {
                if let last = merged.last, iv.0 <= last.1 { merged[merged.count - 1].1 = max(last.1, iv.1) }
                else { merged.append(iv) }
            }
            map[k] = merged
        }
        return map
    }

    private static func counted(_ items: [EventItem]) -> [EventItem] {
        items.filter { !$0.isReminder && !$0.isDeclined && !$0.isFree }
    }

    @MainActor
    static func compute(_ period: InsightsPeriod, around date: Date, store: CalendarStore, calendar cal: Calendar,
                        now: Date = Date()) -> Insights {
        let iv = interval(period, around: date, calendar: cal)
        var r = Insights(period: period, start: iv.start, end: iv.end)
        let items = counted(store.events(from: iv.start, to: iv.end))
        r.eventCount = items.count
        r.allDayCount = items.filter(\.isAllDay).count
        let timed = items.filter { !$0.isAllDay }
        r.events = timed

        let byDay = busyByDay(timed, from: iv.start, to: iv.end, calendar: cal)
        func minutes(_ ivs: [(Date, Date)]) -> Int { ivs.reduce(0) { $0 + Int($1.1.timeIntervalSince($1.0) / 60) } }
        r.busyMinutes = byDay.values.reduce(0) { $0 + minutes($1) }
        if let top = byDay.max(by: { minutes($0.value) < minutes($1.value) }), minutes(top.value) > 0 {
            r.busiestDay = top.key
            r.busiestMinutes = minutes(top.value)
        }

        // time per calendar (each event counted fully within the period)
        var shares: [String: CalendarShare] = [:]
        for e in timed {
            let m = max(0, Int((min(e.end, iv.end).timeIntervalSince(max(e.start, iv.start))) / 60))
            shares[e.calendarID, default: CalendarShare(id: e.calendarID, title: e.calendarTitle, colorHex: e.colorHex, minutes: 0)].minutes += m
        }
        r.perCalendar = shares.values.filter { $0.minutes > 0 }.sorted { $0.minutes > $1.minutes }

        let calls = timed.filter { $0.conference != nil }
        r.videoCalls = calls.count
        r.videoMinutes = calls.reduce(0) { $0 + $1.durationMinutes }

        // longest free block from now on, 08:00–20:00
        var bestLen: TimeInterval = 3600 - 1
        var day = cal.startOfDay(for: max(iv.start, now))
        while day < iv.end {
            if let open = cal.date(bySettingHour: 8, minute: 0, second: 0, of: day),
               let close = cal.date(bySettingHour: 20, minute: 0, second: 0, of: day) {
                var cursor = max(open, now)
                for b in (byDay[day] ?? []) + [(close, close)] {
                    let gapEnd = min(b.0, close)
                    if gapEnd.timeIntervalSince(cursor) > bestLen {
                        bestLen = gapEnd.timeIntervalSince(cursor)
                        r.freeStart = cursor
                        r.freeEnd = gapEnd
                    }
                    cursor = max(cursor, b.1)
                    if cursor >= close { break }
                }
            }
            day = cal.addingDays(1, to: day)
        }

        let previous = interval(period, around: iv.start.addingTimeInterval(-3600), calendar: cal)
        let before = counted(store.events(from: previous.start, to: previous.end)).filter { !$0.isAllDay }
        r.previousBusyMinutes = busyByDay(before, from: previous.start, to: previous.end, calendar: cal)
            .values.reduce(0) { $0 + minutes($1) }
        return r
    }

    // MARK: words

    /// "31 hours", "45 minutes"; whole hours from ten hours on.
    static func longDuration(_ minutes: Int) -> String {
        let f = DateComponentsFormatter()
        f.unitsStyle = .full
        let m = minutes >= 600 ? Int((Double(minutes) / 60).rounded()) * 60 : minutes
        f.allowedUnits = m >= 60 ? (m % 60 == 0 ? [.hour] : [.hour, .minute]) : [.minute]
        return f.string(from: TimeInterval(m * 60)) ?? Fmt.duration(minutes: m)
    }

    static func dayName(_ d: Date, period: InsightsPeriod) -> String {
        period == .week ? d.formatted(.dateTime.weekday(.wide)) : d.formatted(.dateTime.weekday(.wide).day().month(.wide))
    }

    static func freeText(_ i: Insights) -> String? {
        guard let s = i.freeStart, let e = i.freeEnd else { return nil }
        return dayName(s, period: i.period) + " " + Fmt.time(s) + "–" + Fmt.time(e)
    }

    static func previousText(_ i: Insights) -> String {
        let d = longDuration(i.previousBusyMinutes)
        switch i.period {
        case .week: return String(localized: "Last week: \(d).")
        case .month: return String(localized: "Last month: \(d).")
        case .year: return String(localized: "Last year: \(d).")
        }
    }

    /// Weekdot's own summary, used without Apple Intelligence.
    static func plainSummary(_ i: Insights) -> String {
        guard !i.isEmpty else { return String(localized: "No events in this period.") }
        var parts: [String] = []
        if let day = i.busiestDay {
            parts.append(String(localized: "\(longDuration(i.busyMinutes)) of events, busiest on \(dayName(day, period: i.period))."))
        }
        if let free = freeText(i) { parts.append(String(localized: "Your longest free block is \(free).")) }
        parts.append(previousText(i))
        return parts.joined(separator: " ")
    }

    /// The facts for Apple Intelligence, in English, with the exact phrases it must use for numbers.
    static func aiFacts(_ i: Insights, now: Date, calendar cal: Calendar) -> String {
        let en = Locale(identifier: "en_US_POSIX")
        let dayFmt = DateFormatter()
        dayFmt.locale = en
        dayFmt.calendar = cal
        dayFmt.dateFormat = "EEE d MMM"
        let timeFmt = DateFormatter()
        timeFmt.locale = en
        timeFmt.calendar = cal
        timeFmt.dateFormat = "HH:mm"
        var lines: [String] = []
        let name: String = i.period == .week ? "week" : i.period == .month ? "month" : "year"
        lines.append("Period: one \(name), \(dayFmt.string(from: i.start)) to \(dayFmt.string(from: i.end.addingTimeInterval(-1))).")
        lines.append("Now: \(dayFmt.string(from: now)) \(timeFmt.string(from: now)).")
        lines.append("Use these exact phrases for the numbers:")
        lines.append("- time in events: \"\(longDuration(i.busyMinutes))\" (\(i.eventCount) events, \(i.allDayCount) all-day)")
        if let d = i.busiestDay {
            lines.append("- busiest day: \"\(dayName(d, period: i.period))\" with \"\(longDuration(i.busiestMinutes))\"")
        }
        if let free = freeText(i) { lines.append("- longest free block (08:00–20:00, from now on): \"\(free)\"") }
        lines.append("- previous \(name): \"\(longDuration(i.previousBusyMinutes))\"")
        if i.videoCalls > 0 { lines.append("- video calls: \(i.videoCalls), \"\(longDuration(i.videoMinutes))\"") }
        for c in i.perCalendar.prefix(5) { lines.append("- calendar \"\(c.title)\": \"\(longDuration(c.minutes))\"") }
        let list = i.events.sorted { $0.start < $1.start }.prefix(40)
        if !list.isEmpty {
            lines.append("Events:")
            for e in list {
                lines.append("- \(dayFmt.string(from: e.start)) \(timeFmt.string(from: e.start))–\(timeFmt.string(from: e.end)) \(e.title) [\(e.calendarTitle)]")
            }
        }
        return lines.joined(separator: "\n")
    }
}

struct InsightsView: View {
    @EnvironmentObject private var synced: SyncedStore
    @EnvironmentObject private var store: CalendarStore
    @EnvironmentObject private var state: AppState
    @Environment(\.dismiss) private var dismiss
    @AppStorage("insightsPeriod") private var periodRaw = InsightsPeriod.week.rawValue
    @State private var anchor = Date()
    @State private var aiText: String?
    @State private var aiKey = ""
    @State private var writing = false

    private var period: InsightsPeriod { InsightsPeriod(rawValue: periodRaw) ?? .week }
    private var cal: Calendar { synced.settings.calendar }
    private var insights: Insights { InsightsEngine.compute(period, around: anchor, store: store, calendar: cal) }
    private var key: String { "\(periodRaw)|\(InsightsEngine.interval(period, around: anchor, calendar: cal).start.timeIntervalSince1970)|\(store.revision)" }

    var body: some View {
        let i = insights
        NavigationStack {
            Form {
                Section {
                    Picker("Period", selection: $periodRaw) {
                        Text("Week").tag(InsightsPeriod.week.rawValue)
                        Text("Month").tag(InsightsPeriod.month.rawValue)
                        Text("Year").tag(InsightsPeriod.year.rawValue)
                    }
                    .pickerStyle(.segmented)
                    HStack {
                        Button { step(-1) } label: { Image(systemName: "chevron.left") }
                            .accessibilityLabel(Text("Previous"))
                        Spacer()
                        Text(verbatim: title(i)).font(.headline)
                        Spacer()
                        Button { step(1) } label: { Image(systemName: "chevron.right") }
                            .accessibilityLabel(Text("Next"))
                    }
                    .buttonStyle(.borderless)
                }

                Section {
                    summary(i)
                } header: {
                    Text("Summary")
                }

                if !i.perCalendar.isEmpty {
                    Section("Time per Calendar") {
                        let maxM = max(1, i.perCalendar.first?.minutes ?? 1)
                        ForEach(i.perCalendar.prefix(8)) { c in
                            HStack(spacing: 10) {
                                Circle().fill(Color(hex: c.colorHex) ?? .accentColor).frame(width: 9, height: 9)
                                Text(verbatim: c.title).lineLimit(1).frame(width: 110, alignment: .leading)
                                GeometryReader { g in
                                    Capsule().fill(Color.secondary.opacity(0.15))
                                        .overlay(alignment: .leading) {
                                            Capsule().fill(Color(hex: c.colorHex) ?? .accentColor)
                                                .frame(width: max(6, g.size.width * CGFloat(c.minutes) / CGFloat(maxM)))
                                        }
                                }
                                .frame(height: 8)
                                Text(verbatim: Fmt.duration(minutes: c.minutes))
                                    .font(.subheadline.monospacedDigit())
                                    .foregroundStyle(.secondary)
                                    .frame(minWidth: 54, alignment: .trailing)
                            }
                            .accessibilityElement(children: .combine)
                        }
                    }
                }

                Section {
                    LabeledContent("Time in Events", value: Fmt.duration(minutes: i.busyMinutes))
                    LabeledContent("Events", value: "\(i.eventCount)")
                    if i.allDayCount > 0 { LabeledContent("All-day Events", value: "\(i.allDayCount)") }
                    if let d = i.busiestDay {
                        LabeledContent("Busiest Day", value: InsightsEngine.dayName(d, period: period) + " · " + Fmt.duration(minutes: i.busiestMinutes))
                    }
                    LabeledContent("Longest Free Block", value: InsightsEngine.freeText(i) ?? String(localized: "None"))
                    if i.videoCalls > 0 {
                        LabeledContent("Video Calls", value: "\(i.videoCalls) · " + Fmt.duration(minutes: i.videoMinutes))
                    }
                    LabeledContent(previousLabel, value: Fmt.duration(minutes: i.previousBusyMinutes))
                } header: {
                    Text("Overview")
                } footer: {
                    Text("Calculated on your device. Your calendar never leaves it.")
                }
            }
            .formStyle(.grouped)
            .navigationTitle(Text("Insights"))
            #if os(iOS)
            .navigationBarTitleDisplayMode(.inline)
            #endif
            .toolbar {
                ToolbarItem(placement: .confirmationAction) { Button("Done") { dismiss() } }
            }
            .task(id: key) { await write(i) }
        }
        .onAppear { anchor = state.date }
        #if os(macOS)
        .frame(minWidth: 480, minHeight: 560)
        #endif
    }

    private var previousLabel: LocalizedStringKey {
        switch period {
        case .week: return "Last Week"
        case .month: return "Last Month"
        case .year: return "Last Year"
        }
    }

    @ViewBuilder
    private func summary(_ i: Insights) -> some View {
        let ai = aiKey == key ? aiText : nil
        VStack(alignment: .leading, spacing: 6) {
            if ai != nil || writing {
                Label(writing && ai == nil ? LocalizedStringKey("Apple Intelligence is writing…") : LocalizedStringKey("Apple Intelligence"),
                      systemImage: "sparkles")
                    .font(.caption)
                    .foregroundStyle(.secondary)
            }
            Text(verbatim: ai ?? InsightsEngine.plainSummary(i))
                .fixedSize(horizontal: false, vertical: true)
        }
        .padding(.vertical, 4)
        .overlay {
            if ai != nil {
                RoundedRectangle(cornerRadius: 10)
                    .strokeBorder(AngularGradient(colors: [.pink, .orange, .yellow, .mint, .cyan, .purple, .pink],
                                                  center: .center), lineWidth: 1.5)
                    .padding(-6)
                    .allowsHitTesting(false)
            }
        }
    }

    private func title(_ i: Insights) -> String {
        switch period {
        case .week:
            let last = i.end.addingTimeInterval(-1)
            return String(localized: "Week \(cal.component(.weekOfYear, from: i.start))") + " · "
                + i.start.formatted(.dateTime.day().month(.abbreviated)) + " – " + last.formatted(.dateTime.day().month(.abbreviated))
        case .month: return Fmt.monthYear(i.start)
        case .year: return i.start.formatted(.dateTime.year())
        }
    }

    private func step(_ dir: Int) {
        anchor = cal.date(byAdding: period.component, value: dir, to: anchor) ?? anchor
    }

    private func write(_ i: Insights) async {
        let k = key
        guard WeekdotAI.isAvailable, !i.isEmpty else { writing = false; return }
        if aiKey == k, aiText != nil { return }
        writing = true
        let text = await WeekdotAI.summary(facts: InsightsEngine.aiFacts(i, now: Date(), calendar: cal))
        guard !Task.isCancelled, k == key else { return }
        writing = false
        aiText = text
        aiKey = k
    }
}
