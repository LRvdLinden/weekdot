#if os(iOS) && canImport(ActivityKit)
import ActivityKit
import Foundation

/// Keeps one Live Activity for the event that is on now, or starts within the hour (1.1.0, Settings › Live Activity).
/// iOS only lets an app start a Live Activity while it is open, so it starts when Weekdot is opened or a change is
/// made; updates and the end also happen during background refresh.
@MainActor
enum LiveActivityManager {
    private static let lead: TimeInterval = 60 * 60

    static func update(store: CalendarStore) async {
        guard !ScreenshotMode.isActive else { return }
        let running = Activity<WeekdotActivityAttributes>.activities
        let settings = store.synced.settings
        guard settings.liveActivities, ActivityAuthorizationInfo().areActivitiesEnabled else {
            for a in running { await a.end(nil, dismissalPolicy: .immediate) }
            return
        }
        let now = Date()
        let cal = settings.calendar
        let items = store.events(from: cal.startOfDay(for: now), to: now.addingTimeInterval(lead))
            .filter { !$0.isAllDay && !$0.isReminder && !$0.isDeclined && !$0.isFree && $0.end > now && $0.start <= now.addingTimeInterval(lead) }
        // the event that is on (the one that started last), otherwise the next one
        let target = items.filter { $0.start <= now }.max { $0.start < $1.start }
            ?? items.filter { $0.start > now }.min { $0.start < $1.start }
        guard let e = target else {
            for a in running { await a.end(nil, dismissalPolicy: .immediate) }
            return
        }
        let state = WeekdotActivityAttributes.ContentState(
            eventID: e.id, title: e.displayTitle, location: e.location, start: e.start, end: e.end,
            colorHex: e.colorHex, join: e.conference?.url, since: now)
        let content = ActivityContent(state: state, staleDate: e.end, relevanceScore: 50)
        var kept = false
        for a in running {
            if !kept, a.content.state.eventID == e.id {
                kept = true
                if a.content.state.title != state.title || a.content.state.start != state.start
                    || a.content.state.end != state.end || a.content.state.location != state.location {
                    await a.update(content)
                }
            } else {
                await a.end(nil, dismissalPolicy: .immediate)
            }
        }
        if !kept {
            do {
                _ = try Activity.request(attributes: WeekdotActivityAttributes(), content: content, pushType: nil)
            } catch {
                NSLog("[Weekdot] Live Activity not started: %@", error.localizedDescription)
            }
        }
    }
}
#endif
