#if os(iOS)
import ActivityKit
import SwiftUI
import WidgetKit

// MARK: - Live Activity (1.1.0): current or next event on the Lock Screen and in the Dynamic Island

struct WeekdotLiveActivityWidget: Widget {
    var body: some WidgetConfiguration {
        ActivityConfiguration(for: WeekdotActivityAttributes.self) { context in
            LiveEventLockView(state: context.state)
                .padding(14)
                .activityBackgroundTint(Color("WidgetBackground"))
                .activitySystemActionForegroundColor(Color.primary)
                .widgetURL(LiveEventLinks.open(context.state))
        } dynamicIsland: { context in
            let s = context.state
            return DynamicIsland {
                DynamicIslandExpandedRegion(.leading) {
                    Label {
                        Text(LiveEventLinks.isOn(s) ? LocalizedStringKey("Now") : LocalizedStringKey("Next"))
                    } icon: {
                        Circle().fill(LiveEventLinks.color(s)).frame(width: 10, height: 10)
                    }
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(.secondary)
                }
                DynamicIslandExpandedRegion(.trailing) {
                    LiveEventTimer(state: s)
                        .font(.title3.monospacedDigit().weight(.semibold))
                        .frame(maxWidth: 90, alignment: .trailing)
                }
                DynamicIslandExpandedRegion(.center) {
                    Text(s.title).font(.headline).lineLimit(1)
                }
                DynamicIslandExpandedRegion(.bottom) {
                    HStack {
                        Text(LiveEventLinks.subtitle(s)).font(.caption).foregroundStyle(.secondary).lineLimit(1)
                        Spacer(minLength: 0)
                        if let join = s.join {
                            Link(destination: LiveEventLinks.join(join)) {
                                Label("Join", systemImage: "video.fill")
                                    .font(.caption.weight(.semibold))
                                    .padding(.horizontal, 10).padding(.vertical, 5)
                                    .background(Color.green, in: Capsule())
                                    .foregroundStyle(.white)
                            }
                        }
                    }
                }
            } compactLeading: {
                Image(systemName: "calendar")
                    .foregroundStyle(LiveEventLinks.color(s))
            } compactTrailing: {
                LiveEventTimer(state: s)
                    .monospacedDigit()
                    .frame(maxWidth: 56)
            } minimal: {
                Image(systemName: "calendar")
                    .foregroundStyle(LiveEventLinks.color(s))
            }
            .widgetURL(LiveEventLinks.open(s))
            .keylineTint(LiveEventLinks.color(s))
        }
    }
}

/// Counts down to the start; once the event is on, the time that is left.
struct LiveEventTimer: View {
    let state: WeekdotActivityAttributes.ContentState

    var body: some View {
        if LiveEventLinks.isOn(state) {
            Text(timerInterval: state.start...max(state.end, state.start.addingTimeInterval(1)), countsDown: true)
                .multilineTextAlignment(.trailing)
        } else {
            Text(timerInterval: min(state.since, state.start)...state.start, countsDown: true)
                .multilineTextAlignment(.trailing)
        }
    }
}

struct LiveEventLockView: View {
    let state: WeekdotActivityAttributes.ContentState

    var body: some View {
        HStack(alignment: .center, spacing: 12) {
            RoundedRectangle(cornerRadius: 2)
                .fill(LiveEventLinks.color(state))
                .frame(width: 5)
            VStack(alignment: .leading, spacing: 4) {
                Text(LiveEventLinks.isOn(state) ? LocalizedStringKey("Now") : LocalizedStringKey("Next"))
                    .font(.caption.weight(.bold))
                    .textCase(.uppercase)
                    .foregroundStyle(Color.weekdotRed)
                Text(state.title).font(.headline).lineLimit(1)
                Text(LiveEventLinks.subtitle(state)).font(.subheadline).foregroundStyle(.secondary).lineLimit(1)
                ProgressView(timerInterval: state.start...max(state.end, state.start.addingTimeInterval(1)),
                             countsDown: false, label: { EmptyView() }, currentValueLabel: { EmptyView() })
                    .tint(LiveEventLinks.color(state))
            }
            Spacer(minLength: 0)
            VStack(alignment: .trailing, spacing: 6) {
                LiveEventTimer(state: state)
                    .font(.title2.monospacedDigit().weight(.semibold))
                    .frame(maxWidth: 110, alignment: .trailing)
                if let join = state.join {
                    Link(destination: LiveEventLinks.join(join)) {
                        Label("Join", systemImage: "video.fill")
                            .font(.caption.weight(.semibold))
                            .padding(.horizontal, 10).padding(.vertical, 5)
                            .background(Color.green, in: Capsule())
                            .foregroundStyle(.white)
                    }
                }
            }
        }
    }
}

enum LiveEventLinks {
    static func isOn(_ s: WeekdotActivityAttributes.ContentState) -> Bool { s.start <= s.since }

    static func color(_ s: WeekdotActivityAttributes.ContentState) -> Color { Color(hex: s.colorHex) ?? .weekdotRed }

    static func subtitle(_ s: WeekdotActivityAttributes.ContentState) -> String {
        var parts = [Fmt.time(s.start) + " – " + Fmt.time(s.end)]
        if let l = s.location, !l.isEmpty { parts.append(l) }
        return parts.joined(separator: " · ")
    }

    static func open(_ s: WeekdotActivityAttributes.ContentState) -> URL {
        var c = URLComponents()
        c.scheme = "weekdot"
        c.host = "event"
        let day = Calendar.current.startOfDay(for: s.start)
        c.queryItems = [URLQueryItem(name: "id", value: s.eventID),
                        URLQueryItem(name: "d", value: String(Int(day.timeIntervalSince1970)))]
        return c.url ?? WidgetLink.today
    }

    static func join(_ url: URL) -> URL {
        var c = URLComponents()
        c.scheme = "weekdot"
        c.host = "join"
        c.queryItems = [URLQueryItem(name: "url", value: url.absoluteString)]
        return c.url ?? WidgetLink.today
    }
}

// MARK: - Control Center and Action button (iOS 18)

@available(iOS 18.0, *)
struct NewEventControl: ControlWidget {
    var body: some ControlWidgetConfiguration {
        StaticControlConfiguration(kind: "nl.lrvdlinden.weekdot.control.new") {
            ControlWidgetButton(action: OpenWeekdotIntent(destination: .newEvent)) {
                Label("New Event", systemImage: "calendar.badge.plus")
            }
        }
        .displayName("New Event")
        .description("Opens a new event in Weekdot.")
    }
}

@available(iOS 18.0, *)
struct QuickAddControl: ControlWidget {
    var body: some ControlWidgetConfiguration {
        StaticControlConfiguration(kind: "nl.lrvdlinden.weekdot.control.quickadd") {
            ControlWidgetButton(action: OpenWeekdotIntent(destination: .quickAdd)) {
                Label("Quick Add", systemImage: "text.badge.plus")
            }
        }
        .displayName("Quick Add")
        .description("Type what and when. Weekdot recognises dates and times.")
    }
}

@available(iOS 18.0, *)
struct TodayControl: ControlWidget {
    var body: some ControlWidgetConfiguration {
        StaticControlConfiguration(kind: "nl.lrvdlinden.weekdot.control.today") {
            ControlWidgetButton(action: OpenWeekdotIntent(destination: .today)) {
                Label("Today", systemImage: "calendar")
            }
        }
        .displayName("Today")
        .description("Opens Weekdot at today.")
    }
}
#endif
