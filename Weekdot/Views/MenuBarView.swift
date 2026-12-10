#if os(macOS)
import SwiftUI
import AppKit

/// Mini calendar with the next events in the Mac menu bar (1.1.0).
struct MenuBarView: View {
    @EnvironmentObject private var synced: SyncedStore
    @EnvironmentObject private var store: CalendarStore
    @EnvironmentObject private var state: AppState
    @Environment(\.openWindow) private var openWindow
    @State private var month = Date()

    private var cal: Calendar { synced.settings.calendar }

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            header
            grid
            Divider()
            upcoming
            Divider()
            HStack {
                Button { open(nil, newEvent: true) } label: { Label("New Event", systemImage: "plus") }
                Spacer()
                Button("Open Weekdot") { open(Date(), newEvent: false) }
                Button { NSApp.terminate(nil) } label: { Image(systemName: "power") }
                    .help(Text("Quit Weekdot"))
            }
            .buttonStyle(.borderless)
        }
        .padding(14)
        .frame(width: 300)
        .onAppear { month = Date() }
    }

    private var header: some View {
        HStack {
            Text(verbatim: month.formatted(.dateTime.month(.wide).year())).font(.headline)
            Spacer()
            Button { month = cal.date(byAdding: .month, value: -1, to: month) ?? month } label: { Image(systemName: "chevron.left") }
            Button("Today") { month = Date() }
            Button { month = cal.date(byAdding: .month, value: 1, to: month) ?? month } label: { Image(systemName: "chevron.right") }
        }
        .buttonStyle(.borderless)
    }

    private var grid: some View {
        let first = cal.dateInterval(of: .month, for: month)?.start ?? month
        let start = cal.startOfWeek(for: first)
        let thisMonth = cal.component(.month, from: first)
        let busy = Set(store.events(from: start, to: cal.addingDays(42, to: start))
            .filter { !$0.isDeclined }
            .flatMap { e -> [Date] in
                var days: [Date] = []
                var d = cal.startOfDay(for: e.start)
                let end = e.isAllDay ? e.end : max(e.end, e.start.addingTimeInterval(1))
                while d < end && days.count < 42 { days.append(d); d = cal.addingDays(1, to: d) }
                return days
            })
        return VStack(spacing: 4) {
            HStack(spacing: 0) {
                ForEach(0..<7, id: \.self) { i in
                    Text(verbatim: cal.addingDays(i, to: start).formatted(.dateTime.weekday(.narrow)))
                        .font(.caption2.weight(.semibold))
                        .foregroundStyle(.secondary)
                        .frame(maxWidth: .infinity)
                }
            }
            ForEach(0..<6, id: \.self) { w in
                HStack(spacing: 0) {
                    ForEach(0..<7, id: \.self) { i in
                        let day = cal.addingDays(w * 7 + i, to: start)
                        let today = cal.isDateInToday(day)
                        Button { open(day, newEvent: false) } label: {
                            VStack(spacing: 1) {
                                Text(verbatim: day.formatted(.dateTime.day()))
                                    .font(.callout.weight(today ? .bold : .regular))
                                    .foregroundStyle(today ? Color.white : (cal.component(.month, from: day) == thisMonth ? Color.primary : Color.secondary))
                                    .frame(width: 24, height: 22)
                                    .background(today ? Color.accentColor : Color.clear, in: Circle())
                                Circle().fill(busy.contains(day) ? Color.accentColor : Color.clear).frame(width: 4, height: 4)
                            }
                            .frame(maxWidth: .infinity)
                            .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
        }
    }

    private var upcoming: some View {
        let now = Date()
        let list = store.events(from: cal.startOfDay(for: now), to: cal.addingDays(7, to: now))
            .filter { !$0.isDeclined && $0.end > now && !($0.isReminder && $0.isCompleted) }
            .sorted { $0.start < $1.start }
            .prefix(8)
        return VStack(alignment: .leading, spacing: 6) {
            Text("Coming Up").font(.caption.weight(.semibold)).foregroundStyle(.secondary)
            if list.isEmpty {
                Text("No events").font(.callout).foregroundStyle(.secondary)
            }
            ForEach(Array(list)) { e in
                Button { openEvent(e) } label: {
                    HStack(spacing: 8) {
                        RoundedRectangle(cornerRadius: 1.5).fill(Color(hex: e.colorHex) ?? .weekdotRed).frame(width: 3, height: 26)
                        VStack(alignment: .leading, spacing: 0) {
                            Text(verbatim: e.displayTitle).font(.callout.weight(.medium)).lineLimit(1)
                            Text(verbatim: when(e)).font(.caption).foregroundStyle(.secondary).lineLimit(1)
                        }
                        Spacer(minLength: 0)
                        if let c = e.conference, !e.isAllDay, e.start.timeIntervalSince(now) < 15 * 60 {
                            Button("Join") { ExternalURL.open(c.url) }.buttonStyle(.borderedProminent).controlSize(.small)
                        }
                    }
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
            }
        }
    }

    private func when(_ e: EventItem) -> String {
        let day: String
        if cal.isDateInToday(e.start) { day = String(localized: "Today") }
        else if cal.isDateInTomorrow(e.start) { day = String(localized: "Tomorrow") }
        else { day = e.start.formatted(.dateTime.weekday(.wide).day()) }
        return e.isAllDay ? day : day + " · " + Fmt.timeRange(e)
    }

    private func bringToFront() {
        NSApp.activate(ignoringOtherApps: true)
        if let w = NSApp.windows.first(where: { $0.canBecomeMain && $0.isVisible }) {
            w.makeKeyAndOrderFront(nil)
        } else {
            openWindow(id: "main")
        }
    }

    private func open(_ day: Date?, newEvent: Bool) {
        bringToFront()
        if newEvent {
            state.editor = EditorRequest(start: state.suggestedStart(settings: synced.settings))
        } else if let day {
            state.date = day
        }
    }

    private func openEvent(_ e: EventItem) {
        bringToFront()
        state.date = e.start
        state.detail = e
    }
}
#endif
