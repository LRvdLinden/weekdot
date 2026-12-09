import WidgetKit
import SwiftUI

// MARK: - Date & Clock widget
//
// Widgets can't redraw every second. The trick: one timeline entry per minute shows the hours and minutes as
// plain text, and the seconds come from a running timer that starts at that minute ("0:00" … "0:59"), of which
// only the last two digits are visible. WidgetKit keeps a timer text running by itself, without reloads.
// Hours and minutes follow Settings › Time Format (24-hour or AM/PM).

struct ClockWidget: Widget {
    static let kind = "WeekdotClock"

    var body: some WidgetConfiguration {
        StaticConfiguration(kind: ClockWidget.kind, provider: ClockProvider()) { entry in
            ClockWidgetView(entry: entry)
        }
        .configurationDisplayName(Text("Date & Clock"))
        .description(Text("Today's date and the time with seconds, with your next events."))
        .supportedFamilies(ClockWidget.families)
    }

    static var families: [WidgetFamily] {
        #if os(iOS)
        return [.systemSmall, .systemMedium, .systemLarge, .accessoryRectangular]
        #else
        return [.systemSmall, .systemMedium, .systemLarge]
        #endif
    }
}

struct ClockProvider: TimelineProvider {
    func placeholder(in context: Context) -> WeekdotEntry {
        WeekdotEntry(date: Date(), items: [], firstWeekday: Calendar.current.firstWeekday)
    }

    func getSnapshot(in context: Context, completion: @escaping (WeekdotEntry) -> Void) {
        let cal = WidgetData.calendar
        let now = Date()
        let data = WidgetData.load(from: cal.startOfDay(for: now), to: cal.addingDays(15, to: cal.startOfDay(for: now)))
        completion(WeekdotEntry(date: now, items: data.items, firstWeekday: data.firstWeekday, calendar: cal))
    }

    func getTimeline(in context: Context, completion: @escaping (Timeline<WeekdotEntry>) -> Void) {
        let cal = WidgetData.calendar
        let now = Date()
        let today = cal.startOfDay(for: now)
        let data = WidgetData.load(from: today, to: cal.addingDays(15, to: today))
        // One entry per minute for the next hour; the first starts at the current minute.
        let minute = cal.dateInterval(of: .minute, for: now)?.start ?? now
        let entries = (0..<61).map { i in
            WeekdotEntry(date: minute.addingTimeInterval(TimeInterval(i * 60)), items: data.items,
                         firstWeekday: data.firstWeekday, calendar: cal)
        }
        completion(Timeline(entries: entries, policy: .after(minute.addingTimeInterval(60 * 60))))
    }
}

/// "14:05" or "2:05" + "PM", in the chosen time format.
struct ClockParts {
    let hoursMinutes: String
    let dayPeriod: String?

    init(_ date: Date, calendar cal: Calendar) {
        let c = cal.dateComponents([.hour, .minute], from: date)
        let h = c.hour ?? 0, m = c.minute ?? 0
        if TimeStyle.uses12Hour {
            let h12 = h % 12 == 0 ? 12 : h % 12
            hoursMinutes = String(format: "%d:%02d", h12, m)
            var f = Calendar(identifier: .gregorian)
            f.locale = TimeStyle.locale
            dayPeriod = h < 12 ? f.amSymbol : f.pmSymbol
        } else {
            hoursMinutes = String(format: "%02d:%02d", h, m)
            dayPeriod = nil
        }
    }
}

/// HH:MM:SS with live seconds (see the note at the top).
struct LiveClockText: View {
    let minute: Date
    let calendar: Calendar
    var size: CGFloat = 30
    var weight: Font.Weight = .semibold
    var secondsStyle: AnyShapeStyle = AnyShapeStyle(.secondary)

    var body: some View {
        let parts = ClockParts(minute, calendar: calendar)
        HStack(alignment: .firstTextBaseline, spacing: 0) {
            Text(parts.hoursMinutes + ":")
            seconds.foregroundStyle(secondsStyle)
            if let p = parts.dayPeriod {
                Text(" " + p).font(.system(size: size * 0.5, weight: .semibold))
            }
        }
        .font(.system(size: size, weight: weight).monospacedDigit())
        .lineLimit(1)
        .minimumScaleFactor(0.6)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(Text(minute, style: .time))
    }

    /// The last two digits of a timer that counts up from this minute.
    ///
    /// The box is the size of "00". The running timer ("0:00" … "0:59") gets a fixed frame that is much wider than
    /// it will ever be, with the text right-aligned in it, laid over that box from the right; everything left of the
    /// last two digits is clipped. No .fixedSize(): on the Home Screen WidgetKit lays out a running timer itself,
    /// and with an "ideal size" it ended up outside the box, so the seconds were empty (Weekdot 1.0.7–1.0.9).
    private var seconds: some View {
        Text(verbatim: "00")
            .hidden()
            .overlay(alignment: .trailing) {
                Text(minute, style: .timer)
                    .multilineTextAlignment(.trailing)
                    .lineLimit(1)
                    .frame(width: size * 5, alignment: .trailing)
            }
            .clipped()
    }
}

struct ClockWidgetView: View {
    let entry: WeekdotEntry
    @Environment(\.widgetFamily) private var family

    private var cal: Calendar { entry.calendar }

    var body: some View {
        content
            .environment(\.locale, TimeStyle.locale)
            .widgetURL(WidgetLink.today)
    }

    @ViewBuilder private var content: some View {
        switch family {
        #if os(iOS)
        case .accessoryRectangular:
            VStack(alignment: .leading, spacing: 0) {
                LiveClockText(minute: entry.date, calendar: cal, size: 26, weight: .bold,
                              secondsStyle: AnyShapeStyle(.primary))
                    .widgetAccentable()
                Text(nextLine).font(.caption).lineLimit(1)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .containerBackground(for: .widget) { AccessoryWidgetBackground() }
        #endif
        case .systemMedium:
            HStack(alignment: .top, spacing: 14) {
                dateBlock(number: 52)
                    .frame(width: 118, alignment: .leading)
                WidgetAgendaList(entry: entry, kind: ClockWidget.kind, headerForToday: false)
            }
            .containerBackground(for: .widget) { Color("WidgetBackground") }
        case .systemLarge:
            VStack(alignment: .leading, spacing: 6) {
                HStack(alignment: .lastTextBaseline) {
                    VStack(alignment: .leading, spacing: -2) {
                        weekday
                        HStack(alignment: .lastTextBaseline, spacing: 6) {
                            Text(entry.date.formatted(.dateTime.day())).font(.system(size: 34))
                            Text(entry.date.formatted(.dateTime.month(.wide)))
                                .font(.system(size: 15, weight: .medium))
                                .foregroundStyle(.secondary)
                        }
                    }
                    Spacer(minLength: 6)
                    LiveClockText(minute: entry.date, calendar: cal, size: 28)
                }
                WidgetAgendaList(entry: entry, kind: ClockWidget.kind, headerForToday: true)
            }
            .containerBackground(for: .widget) { Color("WidgetBackground") }
        default:
            dateBlock(number: 64)
                .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
                .containerBackground(for: .widget) { Color("WidgetBackground") }
        }
    }

    private var weekday: some View {
        Text(entry.date.formatted(.dateTime.weekday(.wide)))
            .textCase(.uppercase)
            .font(.system(size: 13, weight: .bold))
            .foregroundStyle(Color.weekdotRed)
            .widgetAccentable()
            .lineLimit(1)
            .minimumScaleFactor(0.7)
    }

    /// Weekday, big day number, month, and the clock at the bottom.
    private func dateBlock(number: CGFloat) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            weekday
            Text(entry.date.formatted(.dateTime.day()))
                .font(.system(size: number, weight: .light))
                .lineLimit(1)
            Text(entry.date.formatted(.dateTime.month(.wide)))
                .font(.system(size: 14, weight: .medium))
                .foregroundStyle(.secondary)
                .lineLimit(1)
            Spacer(minLength: 2)
            LiveClockText(minute: entry.date, calendar: cal, size: 24)
        }
    }

    /// Lock Screen: "Mon 7 Dec · Stand-up 11:00".
    private var nextLine: String {
        let date = entry.date.formatted(.dateTime.weekday(.abbreviated).day().month(.abbreviated))
        let today = cal.startOfDay(for: entry.date)
        let next = Agenda.upcoming(entry.items, now: entry.date, cal: cal)
            .first { $0.day == today && !$0.item.isAllDay && $0.item.start >= entry.date }
        guard let e = next else { return date }
        return date + " · " + e.item.displayTitle + " " + Fmt.time(e.item.start)
    }
}
