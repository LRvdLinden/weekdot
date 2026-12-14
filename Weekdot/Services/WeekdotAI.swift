import Foundation
#if canImport(FoundationModels)
import FoundationModels
#endif

/// Apple Intelligence in Weekdot (1.1.2): the on-device model writes the Insights summary and helps Quick Add read a
/// pasted message. Everything runs on the device; nothing is sent anywhere. Without Apple Intelligence (older device,
/// switched off, or a language it does not speak) Weekdot uses its own sentences and rules, so nothing is missing.
/// The model never computes numbers or dates: Weekdot works those out itself and only lets the model write.
enum WeekdotAI {
    /// The language Weekdot is shown in (the app language), e.g. "nl".
    static var appLanguageCode: String {
        let id = Bundle.main.preferredLocalizations.first ?? Locale.current.identifier
        return Locale(identifier: id).language.languageCode?.identifier ?? "en"
    }

    /// Its English name, for the model ("Dutch").
    static var appLanguageName: String {
        Locale(identifier: "en").localizedString(forLanguageCode: appLanguageCode) ?? "English"
    }

    /// True when Apple Intelligence is on and speaks the app language on this device.
    static var isAvailable: Bool {
        #if canImport(FoundationModels)
        if #available(iOS 26.0, macOS 26.0, *) {
            let model = SystemLanguageModel.default
            guard case .available = model.availability else { return false }
            let code = appLanguageCode
            return model.supportedLanguages.contains { $0.languageCode?.identifier == code }
        }
        #endif
        return false
    }

    /// A short summary of a period, written from facts Weekdot computed. Nil when Apple Intelligence is not available
    /// or the model declined.
    static func summary(facts: String) async -> String? {
        guard isAvailable else { return nil }
        #if canImport(FoundationModels)
        if #available(iOS 26.0, macOS 26.0, *) {
            let session = LanguageModelSession(instructions: """
                You write a short, friendly summary of someone's calendar for the Insights screen of a calendar app. \
                Use only the facts and events you are given. Never invent events, and never compute or change a \
                number: repeat the numbers exactly as given. Write two or three short sentences, no lists, no \
                headings, no emoji. Address the reader as "you" in the requested language. You may point out \
                something useful, such as the busiest day, a good free moment or a pattern in the events.
                """)
            let prompt = "Write the summary in \(appLanguageName).\n\n" + facts
            do {
                let response = try await session.respond(to: prompt)
                let text = response.content.trimmingCharacters(in: .whitespacesAndNewlines)
                return text.isEmpty ? nil : text
            } catch {
                return nil
            }
        }
        #endif
        return nil
    }

    /// Reads one event from a pasted message. Only the title, place and notes are taken from the model when Weekdot's
    /// own rules found a date or time; the date comes from the model only when the rules found none.
    static func event(from text: String, rules: QuickAddResult, now: Date, calendar: Calendar,
                      durationMinutes: Int) async -> QuickAddResult? {
        guard isAvailable else { return nil }
        #if canImport(FoundationModels)
        if #available(iOS 26.0, macOS 26.0, *) {
            let session = LanguageModelSession(instructions: """
                You read a message, for example from a group chat, and find the one event it is about, for a \
                calendar. Use only what the message says. The title is short (a few words), names the event itself \
                and leaves out the date, the time and the place. Keep the language of the message. Notes hold other \
                useful details from the message, such as what to bring; leave greetings and sign-offs out.
                """)
            let f = DateFormatter()
            f.locale = Locale(identifier: "en_US_POSIX")
            f.calendar = calendar
            f.dateFormat = "EEEE yyyy-MM-dd"
            let prompt = "Today is \(f.string(from: now)).\n\nMessage:\n\(text)"
            do {
                let draft = try await session.respond(to: prompt, generating: AIEventDraft.self).content
                return merge(draft, rules: rules, now: now, calendar: calendar, durationMinutes: durationMinutes)
            } catch {
                return nil
            }
        }
        #endif
        return nil
    }

    #if canImport(FoundationModels)
    @available(iOS 26.0, macOS 26.0, *)
    private static func merge(_ d: AIEventDraft, rules: QuickAddResult, now: Date, calendar: Calendar,
                              durationMinutes: Int) -> QuickAddResult? {
        var r = rules
        let title = d.title.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !title.isEmpty else { return nil }
        r.title = String(title.prefix(80))
        let place = d.location.trimmingCharacters(in: .whitespacesAndNewlines)
        if !place.isEmpty { r.location = place }
        let notes = d.notes.trimmingCharacters(in: .whitespacesAndNewlines)
        if !notes.isEmpty { r.notes = notes }
        r.byAI = true
        if !rules.found {
            // the rules found no date: take the model's date and time, when they are valid
            let df = DateFormatter()
            df.locale = Locale(identifier: "en_US_POSIX")
            df.calendar = calendar
            df.timeZone = calendar.timeZone
            df.dateFormat = "yyyy-MM-dd"
            guard let day = df.date(from: d.date.trimmingCharacters(in: .whitespaces)),
                  day >= calendar.startOfDay(for: now).addingTimeInterval(-86_400) else { return r }
            func at(_ hhmm: String) -> Date? {
                let p = hhmm.split(separator: ":").compactMap { Int($0.trimmingCharacters(in: .whitespaces)) }
                guard p.count == 2, (0...23).contains(p[0]), (0...59).contains(p[1]) else { return nil }
                return calendar.date(bySettingHour: p[0], minute: p[1], second: 0, of: day)
            }
            if let s = at(d.startTime) {
                r.start = s
                r.allDay = false
                if let e = at(d.endTime), e > s { r.end = e } else { r.end = s.addingTimeInterval(TimeInterval(durationMinutes * 60)) }
            } else {
                r.start = calendar.startOfDay(for: day)
                r.end = r.start
                r.allDay = true
            }
            r.found = true
        }
        return r
    }
    #endif
}

#if canImport(FoundationModels)
@available(iOS 26.0, macOS 26.0, *)
@Generable
struct AIEventDraft {
    @Guide(description: "Short title of the event, in the language of the message, without date, time or place")
    var title: String
    @Guide(description: "Date of the event as yyyy-MM-dd, worked out from today's date")
    var date: String
    @Guide(description: "Start time as HH:mm in 24-hour time, or an empty string when the message gives no time")
    var startTime: String
    @Guide(description: "End time as HH:mm in 24-hour time, or an empty string")
    var endTime: String
    @Guide(description: "The place, or an empty string")
    var location: String
    @Guide(description: "Other useful details from the message, or an empty string")
    var notes: String
}
#endif
