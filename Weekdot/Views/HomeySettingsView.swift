import SwiftUI

/// Settings › Homey: sign in with the Homey account, pick a Homey and choose what Weekdot sends to it.
struct HomeySettingsView: View {
    /// "1 month", "2 months", … in the app's language.
    static func monthsText(_ n: Int) -> String {
        let f = DateComponentsFormatter()
        f.unitsStyle = .full
        f.allowedUnits = [.month]
        return f.string(from: DateComponents(month: n)) ?? "\(n)"
    }

    @EnvironmentObject private var store: CalendarStore
    @ObservedObject private var homey = HomeyService.shared
    @Environment(\.openURL) private var openURL

    var body: some View {
        Form {
            Section {
                HStack(spacing: 14) {
                    Image(systemName: "house.fill")
                        .font(.system(size: 22, weight: .semibold))
                        .foregroundStyle(.white)
                        .frame(width: 44, height: 44)
                        .background(RoundedRectangle(cornerRadius: 11).fill(Color.weekdotRed))
                    VStack(alignment: .leading, spacing: 2) {
                        Text("Weekdot for Homey").font(.headline)
                        Text("Start Flows when an event begins or ends, before an appointment, or with today's agenda.")
                            .font(.footnote).foregroundStyle(.secondary)
                    }
                }
                .padding(.vertical, 4)
            }

            if !homey.isConfigured {
                Section {
                    Label("The Homey connection is not set up in this version of Weekdot.", systemImage: "exclamationmark.triangle")
                        .foregroundStyle(.orange)
                }
            } else if !homey.isSignedIn {
                Section {
                    Button {
                        Task { await homey.signIn() }
                    } label: {
                        Label("Sign In with Homey", systemImage: "person.crop.circle.badge.checkmark")
                    }
                    .disabled(homey.isBusy)
                } footer: {
                    Text("Sign in with your Homey account and choose your Homey. Weekdot then sends your upcoming events to the Weekdot app on your Homey.")
                }
            } else {
                Section {
                    if homey.homeys.isEmpty, let sel = homey.selected {
                        LabeledContent("Homey", value: sel.name)
                    } else {
                        Picker("Homey", selection: Binding(
                            get: { homey.selected?.id ?? "" },
                            set: { id in
                                if let h = homey.homeys.first(where: { $0.id == id }) { Task { await homey.choose(h) } }
                            })) {
                            if homey.selected == nil { Text("Choose…").tag("") }
                            ForEach(homey.homeys) { h in
                                Text(h.isCloud ? "\(h.name) (Homey Cloud)" : h.name).tag(h.id)
                            }
                        }
                    }
                    if homey.appInstalled == false {
                        VStack(alignment: .leading, spacing: 8) {
                            Label("The Weekdot app is not installed on this Homey yet.", systemImage: "arrow.down.app")
                                .foregroundStyle(.orange)
                            Button("Install Weekdot on Homey") { openURL(HomeyService.homeyAppStoreURL) }
                        }
                    }
                    if let last = homey.lastSync {
                        LabeledContent("Last Update", value: Fmt.dateTime(last))
                        LabeledContent("Events Sent", value: "\(homey.lastSyncCount)")
                    }
                    Button {
                        Task { await homey.sync(store: store, force: true) }
                    } label: {
                        HStack {
                            Label("Update Now", systemImage: "arrow.triangle.2.circlepath")
                            if homey.isBusy { Spacer(); ProgressView() }
                        }
                    }
                    .disabled(!homey.isLinked || homey.isBusy)
                    if let error = homey.lastError {
                        Label(error, systemImage: "exclamationmark.triangle.fill")
                            .font(.footnote).foregroundStyle(.red)
                    } else if homey.lastSync != nil, homey.appInstalled == true {
                        Label("Linked", systemImage: "checkmark.circle.fill")
                            .font(.footnote).foregroundStyle(.green)
                    }
                    if !homey.steps.isEmpty {
                        DisclosureGroup("Details") {
                            ForEach(Array(homey.steps.enumerated()), id: \.offset) { _, line in
                                Text(verbatim: line).font(.caption.monospaced()).textSelection(.enabled)
                            }
                        }
                        .font(.footnote)
                    }
                } header: {
                    Text("Your Homey")
                } footer: {
                    Text("Weekdot updates Homey when your events change, when you open the app and now and then in the background.")
                }

                Section {
                    Picker("Send to Homey", selection: $homey.monthsAhead) {
                        ForEach(HomeyService.monthChoices, id: \.self) { n in
                            Text(verbatim: Self.monthsText(n)).tag(n)
                        }
                    }
                } footer: {
                    Text("Flows on Homey can look this far ahead, for example to remind you days before an appointment.")
                }

                Section {
                    Picker("History on Homey", selection: $homey.historyDays) {
                        ForEach(HomeyService.historyChoices, id: \.self) { n in
                            if n == 0 { Text("Off").tag(n) } else { Text("\(n) days").tag(n) }
                        }
                    }
                } footer: {
                    Text("Past events stay on Homey's dashboard, grey, for this many days. Older ones are removed automatically.")
                }

                Section {
                    Toggle("Hide Details", isOn: $homey.hideDetails)
                } footer: {
                    Text("Sends only the times, with “Busy” as the title, without places or emoji.")
                }

                Section {
                    ForEach(store.allChoices.filter { !$0.isBirthday }) { c in
                        Toggle(isOn: Binding(
                            get: { !homey.excludedCalendarIDs.contains(c.id) },
                            set: { on in
                                if on { homey.excludedCalendarIDs.remove(c.id) } else { homey.excludedCalendarIDs.insert(c.id) }
                            })) {
                            HStack(spacing: 8) {
                                Circle().fill(Color(hex: c.colorHex) ?? .weekdotRed).frame(width: 10, height: 10)
                                Text(c.title)
                            }
                        }
                    }
                } header: {
                    Text("Calendars Sent to Homey")
                }

                #if os(iOS)
                Section {
                    Button {
                        openURL(HomeyService.shortcutInstallURL)
                    } label: {
                        Label("Add Shortcut", systemImage: "square.and.arrow.down.fill")
                    }
                    Button {
                        if let url = URL(string: "shortcuts://") { openURL(url) }
                    } label: {
                        Label("Open Shortcuts", systemImage: "arrow.up.forward.app.fill")
                    }
                } header: {
                    Text("Update Homey on a Schedule")
                } footer: {
                    Text("iOS decides when Weekdot may run in the background. Add the shortcut “Update Homey” with one tap and run it at set times from a personal automation in the Shortcuts app, set to run immediately.")
                }
                #endif

                Section {
                    Button("Sign Out of Homey", role: .destructive) { homey.signOut() }
                }
            }

            if let error = homey.lastError {
                Section {
                    Text(error).font(.footnote).foregroundStyle(.red)
                }
            }

            Section {
                Link(destination: HomeyService.homeyAppStoreURL) {
                    Label("Weekdot in the Homey App Store", systemImage: "arrow.up.right.square")
                }
            } footer: {
                Text("Your events go only to your own Homey, through Homey's own connection. Weekdot does not keep a copy.")
            }
        }
        .formStyle(.grouped)
        .navigationTitle("Homey")
        .task {
            homey.calendarStore = store
            guard homey.isSignedIn else { return }
            try? await homey.loadHomeys()
            if homey.selected != nil {
                await homey.checkApp()
                // linked but nothing sent yet: send now
                if homey.appInstalled == true, homey.lastSync == nil { await homey.sync(store: store, force: true) }
            }
        }
    }
}
