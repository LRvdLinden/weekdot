import SwiftUI

/// 1.1.5 (121): three months at a glance, with week numbers and a coloured dot per calendar on busy days.
/// Starts at the first month of the quarter, or (Settings › Views) at the current week for 13 weeks.
struct QuarterView: View {
    @EnvironmentObject private var synced: SyncedStore
    @EnvironmentObject private var store: CalendarStore
    @EnvironmentObject private var state: AppState

    private var settings: AppSettings { synced.settings }
    private var cal: Calendar { settings.calendar }

    var body: some View {
        let range = state.quarterRange(settings: settings)
        let gridStart = cal.startOfWeek(for: range.start)
        let dayCount = max(7, cal.dayDistance(from: gridStart, to: range.end) + 7)
        let _ = store.revision
        let byDay = store.eventsByDay(from: gridStart, days: dayCount, calendar: cal)
        GeometryReader { geo in
            ScrollView {
                if settings.quarterFromThisWeek {
                    weeksBlock(start: range.start, weeks: 13, byDay: byDay)
                        .padding(.horizontal, 12)
                        .padding(.vertical, 8)
                } else {
                    let months = (0..<3).compactMap { cal.date(byAdding: .month, value: $0, to: range.start) }
                    let wide = geo.size.width > 700
                    let layout = wide ? AnyLayout(HStackLayout(alignment: .top, spacing: 18))
                                      : AnyLayout(VStackLayout(alignment: .leading, spacing: 14))
                    layout {
                        ForEach(months, id: \.self) { m in monthBlock(m, byDay: byDay) }
                    }
                    .padding(.horizontal, 12)
                    .padding(.vertical, 8)
                }
            }
        }
        .padding(.bottom, 70)
    }

    // MARK: Calendar quarter: one block per month

    private func monthBlock(_ month: Date, byDay: [Date: [EventItem]]) -> some View {
        let grid = cal.monthGrid(for: month)
        let weeks = stride(from: 0, to: grid.count, by: 7).map { Array(grid[$0..<min($0 + 7, grid.count)]) }
            .filter { week in week.contains { cal.isDate($0, equalTo: month, toGranularity: .month) } }
        let current = cal.isDate(month, equalTo: Date(), toGranularity: .month)
        return VStack(alignment: .leading, spacing: 4) {
            Button { state.open(day: month, mode: .month) } label: {
                Text(month.formatted(.dateTime.month(.wide)))
                    .font(.headline)
                    .foregroundStyle(current ? Color.accentColor : .primary)
            }
            .buttonStyle(.plain)
            weekdayHeader
            ForEach(weeks, id: \.first) { week in
                weekRow(week, month: month, byDay: byDay)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    // MARK: From this week: 13 weeks in a row, the month name where a month begins

    private func weeksBlock(start: Date, weeks: Int, byDay: [Date: [EventItem]]) -> some View {
        let first = cal.startOfWeek(for: start)
        let rows = (0..<weeks).map { cal.days(from: cal.addingDays($0 * 7, to: first), count: 7) }
        return VStack(alignment: .leading, spacing: 4) {
            weekdayHeader
            ForEach(Array(rows.enumerated()), id: \.offset) { idx, week in
                if idx == 0 || week.contains(where: { cal.component(.day, from: $0) == 1 }) {
                    let m = week.first { cal.component(.day, from: $0) == 1 } ?? week[0]
                    Text(m.formatted(.dateTime.month(.wide).year()))
                        .font(.headline)
                        .foregroundStyle(cal.isDate(m, equalTo: Date(), toGranularity: .month) ? Color.accentColor : .primary)
                        .padding(.top, idx == 0 ? 0 : 8)
                }
                weekRow(week, month: nil, byDay: byDay)
            }
        }
    }

    // MARK: Parts

    private var weekdayHeader: some View {
        HStack(spacing: 0) {
            Color.clear.frame(width: 26)
            ForEach(Array(cal.orderedShortWeekdays(veryShort: true).enumerated()), id: \.offset) { _, s in
                Text(s)
                    .font(.system(size: 11, weight: .semibold))
                    .foregroundStyle(.secondary)
                    .frame(maxWidth: .infinity)
            }
        }
    }

    private func weekRow(_ week: [Date], month: Date?, byDay: [Date: [EventItem]]) -> some View {
        HStack(spacing: 0) {
            Button { if let d = week.first { state.open(day: d, mode: .week) } } label: {
                Text("\(cal.weekNumber(week[0]))")
                    .font(.system(size: 10, weight: .medium))
                    .monospacedDigit()
                    .foregroundStyle(.tertiary)
                    .frame(width: 26, height: 34)
            }
            .buttonStyle(.plain)
            .accessibilityLabel(Text("Week \(cal.weekNumber(week[0]))"))
            ForEach(week, id: \.self) { day in
                let inMonth = month.map { cal.isDate(day, equalTo: $0, toGranularity: .month) } ?? true
                if inMonth {
                    dayCell(day, events: byDay[cal.startOfDay(for: day)] ?? [])
                } else {
                    Color.clear.frame(maxWidth: .infinity, minHeight: 34)
                }
            }
        }
    }

    private func dayCell(_ day: Date, events: [EventItem]) -> some View {
        let isToday = cal.isDateInToday(day)
        let colors = Array(NSOrderedSet(array: events.filter { !$0.isDeclined }.map(\.colorHex)).array
            .compactMap { $0 as? String }.prefix(3))
        return Button { state.open(day: day) } label: {
            VStack(spacing: 2) {
                Text(day.formatted(.dateTime.day()))
                    .font(.system(size: 13, weight: isToday ? .bold : .regular))
                    .monospacedDigit()
                    .foregroundStyle(isToday ? Color.white : (cal.isWeekend(day) ? .secondary : .primary))
                    .frame(width: 24, height: 24)
                    .background { if isToday { Circle().fill(Color.accentColor) } }
                HStack(spacing: 2) {
                    ForEach(colors, id: \.self) { hex in
                        Circle().fill(Color(hex: hex) ?? .accentColor).frame(width: 4, height: 4)
                    }
                }
                .frame(height: 4)
            }
            .frame(maxWidth: .infinity, minHeight: 34)
            .background {
                if isToday && settings.highlightToday {
                    RoundedRectangle(cornerRadius: 6, style: .continuous).fill(Color.accentColor.opacity(0.08))
                }
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(Text(day.formatted(date: .complete, time: .omitted)))
        .accessibilityValue(Text(events.isEmpty ? String(localized: "No events") : String(localized: "\(events.count.formatted()) events")))
    }
}
