#if os(iOS) || os(macOS)
import AppIntents
import Combine
import Foundation

/// Where "Open in Weekdot" goes. Used by Siri and Shortcuts, by the Control Center buttons (iOS 18) and the Action button.
enum WeekdotDestination: String, AppEnum {
    case today, newEvent, quickAdd, week, month

    static var typeDisplayRepresentation: TypeDisplayRepresentation { TypeDisplayRepresentation(name: "Weekdot") }
    static var caseDisplayRepresentations: [WeekdotDestination: DisplayRepresentation] {
        [.today: DisplayRepresentation(title: "Today", image: .init(systemName: "calendar")),
         .newEvent: DisplayRepresentation(title: "New Event", image: .init(systemName: "plus")),
         .quickAdd: DisplayRepresentation(title: "Quick Add", image: .init(systemName: "text.badge.plus")),
         .week: DisplayRepresentation(title: "Week", image: .init(systemName: "calendar.day.timeline.left")),
         .month: DisplayRepresentation(title: "Month", image: .init(systemName: "calendar"))]
    }

    /// The weekdot:// link the app already understands (also used by widgets).
    var url: URL {
        switch self {
        case .today: URL(string: "weekdot://today")!
        case .newEvent: URL(string: "weekdot://new")!
        case .quickAdd: URL(string: "weekdot://quickadd")!
        case .week: URL(string: "weekdot://week")!
        case .month: URL(string: "weekdot://month")!
        }
    }
}

/// Hands links from intents to the running app (WeekdotApp listens and opens them like widget links).
@MainActor
final class IntentRouter: ObservableObject {
    static let shared = IntentRouter()
    @Published var pending: URL?
    func open(_ url: URL) { pending = url }
}

/// Opens Weekdot at today, a new event, Quick Add, the week or the month.
struct OpenWeekdotIntent: AppIntent {
    static var title: LocalizedStringResource { "Open in Weekdot" }
    static var description: IntentDescription { IntentDescription("Opens Weekdot at today, a new event, Quick Add, the week or the month.") }
    static var openAppWhenRun: Bool { true }

    @Parameter(title: "Open", default: .today)
    var destination: WeekdotDestination

    init() {}
    init(destination: WeekdotDestination) { self.destination = destination }

    static var parameterSummary: some ParameterSummary { Summary("Open \(\.$destination) in Weekdot") }

    @MainActor
    func perform() async throws -> some IntentResult {
        IntentRouter.shared.open(destination.url)
        return .result()
    }
}
#endif
