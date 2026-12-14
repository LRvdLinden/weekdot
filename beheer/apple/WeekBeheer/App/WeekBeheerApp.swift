import SwiftUI
import UIKit
import UserNotifications

/// WeekBeheer: beheer van Weekdot (beheer.weekdot.com) voor iPhone, iPad en Mac.
/// Dezelfde functies staan ook in LRbeheer (omgeving Weekdot) en op het web.
@main
struct WeekBeheerApp: App {
    @UIApplicationDelegateAdaptor(WeekBeheerAppDelegate.self) private var delegate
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

/// Meldingen van beheer.weekdot.com: token doorgeven en een tik op een melding opent het juiste onderdeel.
final class WeekBeheerAppDelegate: NSObject, UIApplicationDelegate, UNUserNotificationCenterDelegate {
    func application(_ application: UIApplication, didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]? = nil) -> Bool {
        UNUserNotificationCenter.current().delegate = self
        Task {
            let s = await UNUserNotificationCenter.current().notificationSettings()
            if s.authorizationStatus == .authorized || s.authorizationStatus == .provisional {
                await MainActor.run { application.registerForRemoteNotifications() }
            }
        }
        return true
    }

    func application(_ application: UIApplication, didRegisterForRemoteNotificationsWithDeviceToken deviceToken: Data) {
        Task { @MainActor in WeekdotStore.shared.didRegister(deviceToken: deviceToken) }
    }

    func userNotificationCenter(_ center: UNUserNotificationCenter, willPresent notification: UNNotification) async -> UNNotificationPresentationOptions {
        [.banner, .sound, .list]
    }

    func userNotificationCenter(_ center: UNUserNotificationCenter, didReceive response: UNNotificationResponse) async {
        let info = response.notification.request.content.userInfo
        guard let s = info["url"] as? String, let url = URL(string: s) else { return }
        await MainActor.run { WeekdotStore.shared.openLink(url) }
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
    @State private var showNotifications = false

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
                    Button { showNotifications = true } label: { Label("Meldingen", systemImage: "bell.badge") }
                        .disabled(!store.isSignedIn)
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
            .sheet(isPresented: $showNotifications) { WeekdotNotificationsView(store: store) }
        }
    }
}

struct WeekBeheerWhatsNew: View {
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            List {
                Section("1.1.0 (4)") {
                    Label("Directe Homey-wekker: zet een Homey-Flow een afspraak klaar, dan krijgt de iPhone meteen een stille push. Het aantal van vandaag staat bij de Homey-wekker", systemImage: "bolt.horizontal.circle")
                }
                Section("1.1.0") {
                    Label("TestFlight-feedback en crashes met screenshots en crashlog, af te vinken; reviews met sterren per land en antwoorden vanuit de app", systemImage: "star.bubble")
                    Label("TestFlight-builds met verloopdatum, testers en groepen; weekoverzicht elke maandag met CSV-export", systemImage: "airplane")
                    Label("Overstap naar de nieuwste versie, actieve Apple-apparaten per versie, aflevering van update-meldingen en paginaweergaven van weekdot.com zonder cookies", systemImage: "chart.bar")
                    Label("Android-minimumversie met dringende melding en eigen notities per build", systemImage: "arrow.down.app")
                    Label("Meldingen voor jou (Instellingen → Meldingen) bij nieuwe feedback, reviews, een versie die live gaat, een nieuwe APK, fouten en het weekoverzicht, per soort aan of uit", systemImage: "bell.badge")
                    Label("Homey-wekker: hoeveel Apple-apparaten met Homey elk uur een stille push krijgen, zodat gewijzigde afspraken sneller op Homey staan", systemImage: "house")
                    Label("Nieuw app-icoon, zodat WeekBeheer niet meer op Weekdot lijkt", systemImage: "app.badge")
                }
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
