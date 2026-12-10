#if os(iOS) && canImport(ActivityKit)
import ActivityKit
import Foundation

/// Live Activity (1.1.0): the current or next event on the Lock Screen and in the Dynamic Island.
/// Started and updated by the app (LiveActivityManager); drawn by the widget extension (WeekdotLiveActivityWidget).
struct WeekdotActivityAttributes: ActivityAttributes {
    struct ContentState: Codable, Hashable {
        var eventID: String
        var title: String
        var location: String?
        var start: Date
        var end: Date
        var colorHex: String
        /// Video-call link (Join button), if any.
        var join: URL?
        /// When this content was made (lower bound of the countdown).
        var since: Date
    }
}
#endif
