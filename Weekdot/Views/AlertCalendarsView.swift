import SwiftUI

/// Per calendar: does Weekdot alert for its events? On for every calendar by default, also for new ones.
/// Update notifications from Weekdot (new version) are separate and can't be turned off here.
struct AlertCalendarsView: View {
    @EnvironmentObject private var synced: SyncedStore
    @EnvironmentObject private var store: CalendarStore

    private var appleGroups: [(String, [CalendarChoice])] {
        let apple = store.allChoices.filter { !$0.isLocal }
        let groups = Dictionary(grouping: apple) { $0.sourceTitle }
        return groups.keys.sorted().map { ($0, groups[$0] ?? []) }
    }

    var body: some View {
        Form {
            Section {
                Button("Turn All On") { setAll(true) }
                Button("Turn All Off") { setAll(false) }
            } footer: {
                Text("Choose which calendars Weekdot alerts you for. New calendars are on automatically. The Calendar app may also alert for iCloud, Google and Exchange events.")
            }
            let local = store.allChoices.filter(\.isLocal)
            if !local.isEmpty {
                Section("Weekdot") { ForEach(local) { row($0) } }
            }
            if store.appleEnabled {
                ForEach(appleGroups, id: \.0) { source, list in
                    Section(source) { ForEach(list) { row($0) } }
                }
            }
        }
        .formStyle(.grouped)
        .navigationTitle(Text("Weekdot Alerts"))
    }

    private func row(_ c: CalendarChoice) -> some View {
        Toggle(isOn: Binding(
            get: { synced.settings.alerts(forCalendarID: c.id, isApple: !c.isLocal) },
            set: { AlertCalendars.set(c.id, on: $0, synced: synced, store: store) }
        )) {
            HStack(spacing: 10) {
                Circle().fill(Color(hex: c.colorHex) ?? .gray).frame(width: 12, height: 12)
                Text(c.title)
            }
        }
    }

    private func setAll(_ on: Bool) {
        AlertCalendars.migrate(synced: synced, store: store)
        synced.settings.mutedAlertCalendarIDs = on ? [] : store.allChoices.map(\.id)
        Task { await NotificationScheduler.reschedule(store: store) }
    }
}

@MainActor
enum AlertCalendars {
    /// Turns the old all-or-nothing switch (off) into per-calendar choices, so it can be changed per calendar.
    static func migrate(synced: SyncedStore, store: CalendarStore) {
        guard !synced.settings.alertsForAllCalendars else { return }
        let apple = store.allChoices.filter { !$0.isLocal }.map(\.id)
        synced.settings.mutedAlertCalendarIDs = Array(Set(synced.settings.mutedAlertCalendarIDs + apple))
        synced.settings.alertsForAllCalendars = true
    }

    static func set(_ id: String, on: Bool, synced: SyncedStore, store: CalendarStore) {
        migrate(synced: synced, store: store)
        var muted = Set(synced.settings.mutedAlertCalendarIDs)
        if on { muted.remove(id) } else { muted.insert(id) }
        synced.settings.mutedAlertCalendarIDs = Array(muted).sorted()
        Task { await NotificationScheduler.reschedule(store: store) }
    }

    /// "All Calendars" or "3 of 5 calendars" for the Settings row.
    static func summary(synced: SyncedStore, store: CalendarStore) -> String {
        let all = store.allChoices
        let on = all.filter { synced.settings.alerts(forCalendarID: $0.id, isApple: !$0.isLocal) }.count
        if on == all.count { return String(localized: "All Calendars") }
        return String(localized: "\(on) of \(all.count) calendars")
    }
}

/// 1.1.5 (121): calendars whose events ring as an alarm (AlarmKit, iPhone and iPad with iOS 26 and later).
struct AlarmCalendarsView: View {
    @EnvironmentObject private var synced: SyncedStore
    @EnvironmentObject private var store: CalendarStore

    var body: some View {
        Form {
            Section {
                if EventAlarms.isDenied {
                    Label("Alarms are off for Weekdot. Turn them on in the Settings app.", systemImage: "exclamationmark.triangle")
                        .foregroundStyle(.orange)
                }
            } footer: {
                Text("Events in these calendars ring as an alarm at their alert time (or at the start), also in Silent mode and Focus, until you stop it. You can also turn this on for a single event.")
            }
            let local = store.allChoices.filter(\.isLocal)
            if !local.isEmpty {
                Section("Weekdot") { ForEach(local) { row($0) } }
            }
            if store.appleEnabled {
                let apple = store.allChoices.filter { !$0.isLocal }
                let groups = Dictionary(grouping: apple) { $0.sourceTitle }
                ForEach(groups.keys.sorted(), id: \.self) { source in
                    Section(source) { ForEach(groups[source] ?? []) { row($0) } }
                }
            }
            if !synced.settings.alarmEventIDs.isEmpty {
                Section {
                    Button("Turn Off for Single Events", role: .destructive) {
                        synced.settings.alarmEventIDs = []
                        Task { await NotificationScheduler.reschedule(store: store) }
                    }
                } footer: {
                    Text("\(synced.settings.alarmEventIDs.count.formatted()) events")
                }
            }
        }
        .formStyle(.grouped)
        .navigationTitle(Text("Alarms"))
    }

    private func row(_ c: CalendarChoice) -> some View {
        Toggle(isOn: Binding(
            get: { synced.settings.alarmCalendarIDs.contains(c.id) },
            set: { on in
                var ids = synced.settings.alarmCalendarIDs.filter { $0 != c.id }
                if on { ids.append(c.id) }
                synced.settings.alarmCalendarIDs = ids
                Task {
                    if on { await EventAlarms.requestAuthorization() }
                    await NotificationScheduler.reschedule(store: store)
                }
            }
        )) {
            HStack(spacing: 10) {
                Circle().fill(Color(hex: c.colorHex) ?? .gray).frame(width: 12, height: 12)
                Text(c.title)
            }
        }
    }
}
