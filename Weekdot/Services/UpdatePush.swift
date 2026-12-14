import Foundation
import UserNotifications
#if os(iOS)
import UIKit
#elseif os(macOS)
import AppKit
#endif

/// Update notifications: when a new Weekdot version is live in the App Store, beheer.weekdot.com sends one push to the
/// devices of that platform (iPhone/iPad and Mac each on their own). Tapping it opens Weekdot in the App Store.
///
/// Never asks for permission itself: Weekdot already asks once at launch for event alerts (NotificationScheduler.setUp).
/// Only when that permission is given does the device register its APNs token. The token, platform, version, build,
/// language and whether Weekdot is linked to Homey are the only things sent; nothing about calendars or events.
///
/// Linked to Homey: beheer.weekdot.com sends a silent push ("wd": "homey", no alert) about once an hour, so Weekdot sends
/// changed events to Homey in the background (WeekdotAppDelegate → HomeyService.backgroundSync).
@MainActor
enum UpdatePush {
    nonisolated static let registerURL = URL(string: "https://beheer.weekdot.com/api/apple/register")!
    nonisolated static let storeURL = URL(string: "https://apps.apple.com/us/app/weekdot/id6826670273")!
    nonisolated static let notificationType = "app_update"
    private static let sentKey = "wd.updatePush.sent"

    /// Registers with APNs when notifications are allowed. Safe to call on every launch (Apple's advice).
    static func registerIfAllowed() async {
        guard !ScreenshotMode.isActive else { return }
        let settings = await UNUserNotificationCenter.current().notificationSettings()
        switch settings.authorizationStatus {
        case .authorized, .provisional: break
        #if os(iOS)
        case .ephemeral: break
        #endif
        default: return
        }
        #if os(iOS)
        UIApplication.shared.registerForRemoteNotifications()
        #elseif os(macOS)
        NSApplication.shared.registerForRemoteNotifications()
        #endif
    }

    /// Sends the token to beheer.weekdot.com when it, the app version or the build changed, or once a day (so beheer can
    /// count active devices per version; only token, platform, version, build and language are sent).
    static func didRegister(deviceToken: Data) {
        let token = deviceToken.map { String(format: "%02x", $0) }.joined()
        let info = Bundle.main.infoDictionary
        let version = info?["CFBundleShortVersionString"] as? String ?? ""
        let build = info?["CFBundleVersion"] as? String ?? ""
        let homey = HomeyService.shared.isLinked
        let homeyLink = HomeyService.shared.linkHash ?? ""
        let signature = "\(token)|\(version)|\(build)|\(homey)|\(homeyLink)"
        let defaults = UserDefaults.standard
        if defaults.string(forKey: sentKey + ".sig") == signature,
           Date().timeIntervalSince1970 - defaults.double(forKey: sentKey + ".at") < 86_400 { return }

        let body: [String: Any] = [
            "token": token, "platform": platform, "env": environment,
            "version": version, "build": build, "locale": Locale.current.identifier.replacingOccurrences(of: "_", with: "-"),
            "homey": homey,
            // 1.1.1 (111): SHA-256 of the Homey link key, so the Weekdot Homey app can wake this device right away
            "homeyLink": homeyLink,
        ]
        let url = registerURL
        let key = sentKey
        Task.detached(priority: .utility) {
            var req = URLRequest(url: url, timeoutInterval: 20)
            req.httpMethod = "POST"
            req.setValue("application/json", forHTTPHeaderField: "Content-Type")
            req.httpBody = try? JSONSerialization.data(withJSONObject: body)
            guard let (_, resp) = try? await URLSession.shared.data(for: req),
                  (resp as? HTTPURLResponse)?.statusCode == 200 else { return }
            await MainActor.run {
                UserDefaults.standard.set(signature, forKey: key + ".sig")
                UserDefaults.standard.set(Date().timeIntervalSince1970, forKey: key + ".at")
            }
        }
    }

    /// Opens the App Store for an update notification; false for any other notification.
    static func handle(_ userInfo: [AnyHashable: Any]) -> Bool {
        guard userInfo["type"] as? String == notificationType else { return false }
        // Only the Weekdot App Store page is ever opened, whatever the payload says.
        ExternalURL.open(storeURL)
        return true
    }

    private static var platform: String {
        #if os(macOS)
        return "macos"
        #else
        return UIDevice.current.userInterfaceIdiom == .pad ? "ipados" : "ios"
        #endif
    }

    /// Debug builds from Xcode use the APNs sandbox; TestFlight and the App Store use production.
    private static var environment: String {
        #if DEBUG
        return "sandbox"
        #else
        return "production"
        #endif
    }
}

#if os(iOS)
final class WeekdotAppDelegate: NSObject, UIApplicationDelegate {
    func application(_ application: UIApplication, didRegisterForRemoteNotificationsWithDeviceToken deviceToken: Data) {
        Task { @MainActor in UpdatePush.didRegister(deviceToken: deviceToken) }
    }

    /// Silent push from beheer.weekdot.com: send changed events to Homey.
    func application(_ application: UIApplication, didReceiveRemoteNotification userInfo: [AnyHashable: Any]) async -> UIBackgroundFetchResult {
        guard userInfo["wd"] as? String == "homey" else { return .noData }
        return await HomeyService.shared.backgroundSync() ? .newData : .noData
    }

    func application(_ application: UIApplication, didFailToRegisterForRemoteNotificationsWithError error: Error) {}
}
#elseif os(macOS)
final class WeekdotAppDelegate: NSObject, NSApplicationDelegate {
    func application(_ application: NSApplication, didRegisterForRemoteNotificationsWithDeviceToken deviceToken: Data) {
        Task { @MainActor in UpdatePush.didRegister(deviceToken: deviceToken) }
    }

    /// Silent push from beheer.weekdot.com: send changed events to Homey.
    func application(_ application: NSApplication, didReceiveRemoteNotification userInfo: [String: Any]) {
        guard userInfo["wd"] as? String == "homey" else { return }
        Task { @MainActor in await HomeyService.shared.backgroundSync() }
    }

    func application(_ application: NSApplication, didFailToRegisterForRemoteNotificationsWithError error: Error) {}
}
#endif
