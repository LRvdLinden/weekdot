import SwiftUI

struct SettingsView: View {
    var showsDoneButton = true
    @EnvironmentObject private var synced: SyncedStore
    @EnvironmentObject private var store: CalendarStore
    @EnvironmentObject private var weather: WeatherService
    @EnvironmentObject private var state: AppState
    @Environment(\.dismiss) private var dismiss
    @Environment(\.openURL) private var openURL

    private var s: Binding<AppSettings> { $synced.settings }

    /// Time of the daily overview, as minutes after midnight.
    private var dailyTime: Binding<Date> {
        Binding(get: {
            let cal = Calendar.current
            return cal.date(byAdding: .minute, value: synced.settings.dailyOverviewMinutes, to: cal.startOfDay(for: Date())) ?? Date()
        }, set: { d in
            let c = Calendar.current.dateComponents([.hour, .minute], from: d)
            synced.settings.dailyOverviewMinutes = (c.hour ?? 7) * 60 + (c.minute ?? 30)
        })
    }

    var body: some View {
        NavigationStack {
            TabView {
                Form {
                Section {
                    if store.hasAccess {
                        Toggle("Show Calendar App Calendars", isOn: s.useAppleCalendar)
                    } else {
                        Button {
                            Task { await store.requestAccess() }
                        } label: {
                            Label("Connect Apple Calendar", systemImage: "link")
                        }
                    }
                    Toggle("Show Birthdays", isOn: s.showBirthdays)
                    Toggle("Show Reminders", isOn: Binding(get: { synced.settings.showReminders }, set: { v in
                        synced.settings.showReminders = v
                        if v && !store.hasReminderAccess { Task { await store.requestReminderAccess() } }
                        store.invalidate(reminders: true)
                    }))
                    Button { state.sheet = .calendars } label: {
                        Label("Manage Calendars", systemImage: "calendar.badge.checkmark")
                    }
                    if !synced.hiddenEvents.isEmpty {
                        NavigationLink { HiddenEventsView() } label: {
                            LabeledContent {
                                Text("\(synced.hiddenEvents.count)")
                            } label: {
                                Label("Hidden Events", systemImage: "eye.slash")
                            }
                        }
                    }
                    NavigationLink { AttachmentsStorageView() } label: {
                        Label("Attachments", systemImage: "paperclip")
                    }
                } header: {
                    Text("Calendars")
                } footer: {
                    Text("Weekdot's own calendars always sync through iCloud. Calendar App calendars (iCloud, Google, Outlook, Exchange) sync through their accounts.")
                }

                Section {
                    LabeledContent("iCloud") {
                        if synced.iCloudAvailable {
                            Label("On", systemImage: "checkmark.icloud").foregroundStyle(.green)
                        } else {
                            Label("Off", systemImage: "xmark.icloud").foregroundStyle(.secondary)
                        }
                    }
                    if let last = synced.lastSync {
                        LabeledContent("Last Sync", value: Fmt.dateTime(last))
                    }
                    Button { synced.syncNow(); store.reload() } label: {
                        Label("Sync Now", systemImage: "arrow.triangle.2.circlepath")
                    }
                    if synced.quotaWarning {
                        Label("iCloud storage for Weekdot was full. The oldest colours and emoji of single events were removed so syncing works again.", systemImage: "exclamationmark.icloud")
                            .font(.footnote).foregroundStyle(.orange)
                    }
                } header: {
                    Text("Sync")
                } footer: {
                    Text("Events sync through your calendar accounts. Weekdot's own settings, templates, sets, rules, colours and emoji sync through iCloud on all your devices.")
                }

                }
                .formStyle(.grouped)
                .tabItem { Label("Calendars", systemImage: "calendar") }
                Form {
                Section("Views") {
                    Picker("Start View", selection: s.defaultView) {
                        ForEach(CalendarViewMode.allCases) { Text(LocalizedStringKey($0.titleKey)).tag($0) }
                    }
                    .onChange(of: synced.settings.defaultView) { _, v in state.mode = v }
                    Picker("Week Layout", selection: s.weekLayout) {
                        ForEach(WeekLayout.allCases) { Text(LocalizedStringKey($0.titleKey)).tag($0) }
                    }
                    if synced.settings.weekLayout == .grid {
                        Picker("Day Order", selection: s.weekGridOrder) {
                            ForEach(WeekGridOrder.allCases) { Text(LocalizedStringKey($0.titleKey)).tag($0) }
                        }
                    }
                    Stepper(value: s.multiDayCount, in: 2...6) {
                        LabeledContent("Days in Multiple Days View", value: "\(synced.settings.clampedMultiDayCount)")
                    }
                    Stepper(value: s.multiWeekCount, in: 2...4) {
                        LabeledContent("Weeks in Multiple Weeks View", value: "\(synced.settings.clampedMultiWeekCount)")
                    }
                    Picker("Week Starts On", selection: s.firstWeekday) {
                        Text("Automatic").tag(0)
                        ForEach(1...7, id: \.self) { d in
                            Text(Calendar.current.standaloneWeekdaySymbols[d - 1].capitalized).tag(d)
                        }
                    }
                    Toggle("Week Numbers", isOn: s.showWeekNumbers)
                    NavigationLink { AppIconView() } label: {
                        LabeledContent("App Icon") { Text(AppIconChoice.current.title) }
                    }
                    Picker("Alternate Calendar", selection: s.alternateCalendar) {
                        Text("Off").tag("none")
                        ForEach(AltCalendar.all, id: \.self) { id in Text(AltCalendar.name(id)).tag(id) }
                    }
                    NavigationLink {
                        TimeZonePickerView(selection: s.timeZoneOverride)
                    } label: {
                        LabeledContent("Time Zone Override", value: synced.settings.timeZoneOverride
                            .flatMap { TimeZone(identifier: $0) }
                            .map { $0.localizedName(for: .generic, locale: .current) ?? $0.identifier } ?? String(localized: "Off"))
                    }
                    Toggle("Second Time Zone", isOn: Binding(
                        get: { synced.settings.secondTimeZone != nil },
                        set: { on in
                            synced.settings.secondTimeZone = on
                                ? (TimeZone.current.identifier == "America/New_York" ? "Europe/London" : "America/New_York") : nil
                        }))
                    if synced.settings.secondTimeZone != nil {
                        NavigationLink {
                            TimeZonePickerView(selection: Binding(
                                get: { synced.settings.secondTimeZone },
                                set: { v in
                                    synced.settings.secondTimeZone = v ?? TimeZone.current.identifier
                                    synced.settings.secondTimeZoneLabel = ""
                                }))
                        } label: {
                            LabeledContent("Time Zone", value: synced.settings.secondZone
                                .map { $0.localizedName(for: .generic, locale: .current) ?? $0.identifier } ?? "")
                        }
                        LabeledContent("Short Name") {
                            TextField(synced.settings.secondZone?.abbreviation() ?? "", text: s.secondTimeZoneLabel)
                                .multilineTextAlignment(.trailing)
                                #if os(iOS)
                                .textInputAutocapitalization(.characters)
                                #endif
                                .autocorrectionDisabled()
                                .onChange(of: synced.settings.secondTimeZoneLabel) { _, v in
                                    if v.count > 5 { synced.settings.secondTimeZoneLabel = String(v.prefix(5)) }
                                }
                        }
                    }
                    Toggle("Quarter Starts This Week", isOn: s.quarterFromThisWeek)
                    Toggle("Shade Weekends", isOn: s.shadeWeekends)
                    Toggle("Highlight Today", isOn: s.highlightToday)
                    Toggle("Half-Hour Lines", isOn: s.halfHourLines)
                    Toggle("Time Line Across All Days", isOn: s.nowLineAllDays)
                    Toggle("Show Declined Events", isOn: s.showDeclined)
                    Toggle("Busy Days in Year View", isOn: s.showYearHeatmap)
                }

                Section("Appearance") {
                    Picker("Appearance", selection: s.appearance) {
                        ForEach(AppearanceMode.allCases) { Text(LocalizedStringKey($0.titleKey)).tag($0) }
                    }
                    Picker("Event Style", selection: s.eventStyle) {
                        ForEach(EventStyleMode.allCases) { Text(LocalizedStringKey($0.titleKey)).tag($0) }
                    }
                    VStack(alignment: .leading) {
                        LabeledContent("Text Size", value: "\(Int(synced.settings.textScale * 100))%")
                        Slider(value: s.textScale, in: 0.8...1.4, step: 0.05)
                    }
                    VStack(alignment: .leading) {
                        LabeledContent("Hour Height", value: "\(Int(synced.settings.hourHeight))")
                        Slider(value: s.hourHeight, in: 26...160, step: 2)
                    }
                    Picker("Scroll to", selection: s.dayStartHour) {
                        ForEach(0..<24, id: \.self) { h in Text(Fmt.hourLabel(h)).tag(h) }
                    }
                    VStack(alignment: .leading, spacing: 10) {
                        Text("Accent Color")
                        ColorPaletteRow(selection: s.accentHex, allowNone: false)
                        if synced.settings.accentHex != nil {
                            Button("Use Weekdot Red") { synced.settings.accentHex = nil }
                                .font(.footnote)
                        }
                    }
                    .padding(.vertical, 4)
                }

                }
                .formStyle(.grouped)
                .tabItem { Label("Views", systemImage: "square.grid.2x2") }
                Form {
                Section("New Events") {
                    Picker("Default Duration", selection: s.defaultDurationMinutes) {
                        ForEach([15, 30, 45, 60, 90, 120], id: \.self) { Text(Fmt.duration(minutes: $0)).tag($0) }
                    }
                    Picker("Default Alert", selection: s.defaultAlarmMinutes) {
                        Text("None").tag(-1)
                        ForEach(alarmChoices, id: \.self) { Text(Fmt.alarm(minutes: $0)).tag($0) }
                    }
                    Picker("Default Alert for All-Day Events", selection: s.defaultAllDayAlarmMinutes) {
                        Text("None").tag(Int?.none)
                        ForEach(allDayAlarmChoices, id: \.self) { Text(Fmt.allDayAlarm(minutes: $0)).tag(Optional($0)) }
                    }
                    Picker("Birthdays", selection: s.birthdayAlarmMinutes) {
                        Text("None").tag(Int?.none)
                        ForEach(allDayAlarmChoices, id: \.self) { Text(Fmt.allDayAlarm(minutes: $0)).tag(Optional($0)) }
                    }
                    Picker("Default Calendar", selection: s.defaultCalendarID) {
                        CalendarPickerContent(choices: store.writableChoices, allowAutomatic: true)
                    }
                    Toggle("Location Suggestions", isOn: s.locationSuggestions)
                    Picker("Drag Steps", selection: s.snapMinutes) {
                        ForEach([5, 10, 15, 30, 60], id: \.self) { Text(Fmt.duration(minutes: $0)).tag($0) }
                    }
                    Toggle("Suggest From Earlier Events", isOn: s.autofillFromHistory)
                    Toggle("Warn About Overlapping Events", isOn: s.conflictWarning)
                }

                Section {
                    NavigationLink { AlertCalendarsView() } label: {
                        LabeledContent("Weekdot Alerts", value: AlertCalendars.summary(synced: synced, store: store))
                    }
                } header: {
                    Text("Notifications")
                } footer: {
                    Text("Choose which calendars Weekdot alerts you for. New calendars are on automatically. The Calendar app may also alert for iCloud, Google and Exchange events.")
                }

                if EventAlarms.isSupported {
                    Section {
                        NavigationLink { AlarmCalendarsView() } label: {
                            LabeledContent("Alarms", value: synced.settings.alarmCalendarIDs.isEmpty
                                ? String(localized: "Off") : String(localized: "\(synced.settings.alarmCalendarIDs.count.formatted()) calendars"))
                        }
                    } footer: {
                        Text("Important events ring as an alarm, also in Silent mode, until you stop it.")
                    }
                }

                Section {
                    Toggle("Daily Overview", isOn: s.dailyOverview)
                    if synced.settings.dailyOverview {
                        DatePicker("Time", selection: dailyTime, displayedComponents: .hourAndMinute)
                    }
                } footer: {
                    Text("Every morning a quiet notification with what's planned for your day.")
                }


                #if os(iOS)
                Section {
                    Toggle("Live Activity", isOn: s.liveActivities)
                } footer: {
                    Text("Your current or next event on the Lock Screen and in the Dynamic Island, from an hour before it starts. It starts when you open Weekdot.")
                }
                #endif

                #if os(macOS)
                Section {
                    Toggle("Show in Menu Bar", isOn: s.menuBarExtra)
                } footer: {
                    Text("A mini calendar with your next events in the menu bar.")
                }
                #endif

                Section {
                    NavigationLink { TemplatesView() } label: {
                        Label("Templates", systemImage: "square.on.square")
                    }
                    NavigationLink { RulesView() } label: {
                        Label("Colour & Emoji Rules", systemImage: "wand.and.stars")
                    }
                }

                }
                .formStyle(.grouped)
                .tabItem { Label("Events", systemImage: "calendar.badge.plus") }
                Form {
                Section {
                    Toggle("Weather in Week View", isOn: s.showWeather)
                    TextField("Town or city (optional)", text: $weather.manualCity)
                        .onSubmit { Task { await weather.refreshIfNeeded(settings: synced.settings, force: true) } }
                    Text("Enter your town to display weather without granting location access. Leave empty to use the device location.")
                        .font(.caption).foregroundStyle(.secondary)
                    if weather.isLoading { ProgressView("Updating forecast…") }
                    if let warning = weather.statusMessage, synced.settings.showWeather {
                        Text(warning).font(.footnote).foregroundStyle(.orange)
                    }
                    if synced.settings.showWeather {
                        Button("Refresh Forecast") {
                            Task { await weather.refreshIfNeeded(settings: synced.settings, force: true) }
                        }
                    }
                    if synced.settings.showWeather {
                        Picker("Temperature", selection: s.temperatureUnit) {
                            ForEach(TemperatureUnit.allCases) { Text(LocalizedStringKey($0.titleKey)).tag($0) }
                        }
                    }
                    // WeatherKit attribution: Apple Weather mark + legal link, right where weather is switched on
                    WeatherAttributionView()
                } header: {
                    Text("Weather")
                } footer: {
                    VStack(alignment: .leading, spacing: 4) {
                        Text("Uses your approximate location. Weather data is provided only by Apple WeatherKit.")
                    }
                }

                #if os(macOS)
                Section {
                    NavigationLink { ClaudeSettingsView() } label: {
                        LabeledContent {
                            Text(ClaudeConnector.shared.isEnabled ? String(localized: "On") : String(localized: "Off"))
                        } label: {
                            Label("Claude", systemImage: "sparkle")
                        }
                    }
                } footer: {
                    Text("Let Claude read your calendar, find free time and add events. The connection stays on this Mac.")
                }
                #endif

                Section {
                    NavigationLink { VideoCallSettingsView() } label: {
                        Label("Video Calls", systemImage: "video")
                    }
                } footer: {
                    Text("Join Google Meet, Teams, FaceTime, Zoom and other calls with one tap, and add a Meet or Teams meeting to new events.")
                }

                Section {
                    NavigationLink { HomeySettingsView() } label: {
                        Label("Homey", systemImage: "house")
                    }
                } header: {
                    Text("Smart Home")
                }

                Section {
                    Picker("Time Format", selection: s.timeFormat) {
                        ForEach(TimeFormat.allCases) { Text(LocalizedStringKey($0.titleKey)).tag($0) }
                    }
                } header: {
                    Text("Time")
                } footer: {
                    Text("Applies to all times in Weekdot and in the widgets.")
                }

                Section {
                    LabeledContent("Language", value: Locale.current.localizedString(forIdentifier: Locale.current.identifier) ?? "")
                    #if os(iOS)
                    Button {
                        if let url = URL(string: UIApplication.openSettingsURLString) { openURL(url) }
                    } label: {
                        Label("Change App Language", systemImage: "globe")
                    }
                    #endif
                } header: {
                    Text("Language")
                } footer: {
                    #if os(macOS)
                    Text("Weekdot follows the language of your device. Choose another language in System Settings › General › Language & Region › Applications.")
                    #else
                    Text("Weekdot follows the language of your device. You can pick another language for Weekdot only.")
                    #endif
                }

                Section {
                    LabeledContent("Version", value: Weekdot.version)
                    Link(destination: Weekdot.website) { Label("Website", systemImage: "safari") }
                    Link(destination: Weekdot.supportURL) { Label("Help & Support", systemImage: "questionmark.circle") }
                    Link(destination: Weekdot.reviewURL) { Label("Write a Review", systemImage: "star") }
                    Link(destination: Weekdot.privacyURL) { Label("Privacy", systemImage: "hand.raised") }
                } header: {
                    Text("About Weekdot")
                }

                Section {
                    MoreAppsCard()
                        .listRowInsets(EdgeInsets())
                        .listRowBackground(Color.clear)
                } header: {
                    Text("Discover")
                }
                }
                .formStyle(.grouped)
                .tabItem { Label("More", systemImage: "gearshape") }
            }
            .navigationTitle(Text("Settings"))
            #if os(iOS)
            .navigationBarTitleDisplayMode(.inline)
            #endif
            .toolbar {
                if showsDoneButton {
                    ToolbarItem(placement: .confirmationAction) { Button("Done") { dismiss() } }
                }
            }
        }
        #if os(macOS)
        .frame(minWidth: 520, minHeight: 640)
        #endif
    }
}
