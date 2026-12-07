import SwiftUI

/// WeekBeheer: beheer van Weekdot (beheer.weekdot.com) voor iPhone, iPad en Mac.
/// Dezelfde functies staan ook in LRbeheer (omgeving Weekdot) en op het web.
@main
struct WeekBeheerApp: App {
    @AppStorage("ui.appearance") private var appearance: AppearanceSetting = .system
    @State private var store = WeekdotStore.shared

    var body: some Scene {
        WindowGroup {
            WeekdotRoot()
                .tint(WeekdotPalette.brand)
                .preferredColorScheme(appearance.colorScheme)
                // Rustig moment: ingelogd en het dashboard is geladen (niet op het inlogscherm).
                .reviewPrompt(isCalm: store.isSignedIn && store.overview != nil)
                #if targetEnvironment(macCatalyst)
                .frame(minWidth: 820, minHeight: 600)
                #endif
        }
    }
}

/// Tandwiel in de werkbalk van het dashboard: opent Instellingen.
struct WeekBeheerSettingsButton: View {
    @State private var show = false

    var body: some View {
        Button { show = true } label: { Label("Instellingen", systemImage: "gearshape") }
            .sheet(isPresented: $show) { WeekBeheerSettingsView() }
    }
}

struct WeekBeheerSettingsView: View {
    @Environment(\.dismiss) private var dismiss
    @AppStorage("ui.appearance") private var appearance: AppearanceSetting = .system
    @State private var store = WeekdotStore.shared
    @State private var showWhatsNew = false

    var body: some View {
        NavigationStack {
            Form {
                Section("Account") {
                    LabeledContent("Server", value: "beheer.weekdot.com")
                    Button("Uitloggen", role: .destructive) { store.signOut(); dismiss() }
                        .disabled(!store.isSignedIn)
                }
                Section("Weergave") {
                    Picker("Weergave", selection: $appearance) {
                        ForEach(AppearanceSetting.allCases) { Text($0.label).tag($0) }
                    }
                }
                Section {
                    Link(destination: URL(string: "https://weekdot.com/privacy/")!) { Label("Privacyverklaring", systemImage: "hand.raised") }
                    Link(destination: URL(string: "https://weekdot.com/support/")!) { Label("Support", systemImage: "questionmark.circle") }
                    Link(destination: URL(string: "https://beheer.weekdot.com/")!) { Label("Web-beheer openen", systemImage: "safari") }
                    Button { showWhatsNew = true } label: { Label("Wat is nieuw", systemImage: "sparkles") }
                }
                Section {
                    MoreAppsCard()
                        .listRowInsets(EdgeInsets())
                        .listRowBackground(Color.clear)
                } header: { Text(MoreAppsText.current.section) }
                Section {
                    AppInfoFooter()
                        .listRowInsets(EdgeInsets())
                        .listRowBackground(Color.clear)
                }
            }
            .navigationTitle("Instellingen")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Klaar") { dismiss() } } }
            .sheet(isPresented: $showWhatsNew) { WeekBeheerWhatsNew() }
        }
    }
}

struct WeekBeheerWhatsNew: View {
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            List {
                Section("1.0.0") {
                    Label("Downloads per platform (iPhone, iPad, Mac, Apple Watch uit App Store Connect en Android-downloadkliks op weekdot.com), per versie, per land en per dag", systemImage: "chart.bar")
                    Label("Actieve Android-installaties per versie en de huidige Android-versie instellen (melding met downloadlink in de Android-app)", systemImage: "iphone.gen3")
                    Label("Update-meldingen voor iPhone/iPad en Mac apart zodra een nieuwe versie live is in de App Store, met schakelaar, handmatig versturen, testmelding en het antwoord van Apple", systemImage: "bell.badge")
                }
            }
            .navigationTitle("Wat is nieuw")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Klaar") { dismiss() } } }
        }
    }
}
