import Foundation

/// What Quick Add found in a typed sentence or a pasted message (1.1.2).
struct QuickAddResult: Equatable {
    var title = ""
    var location = ""
    var notes = ""
    var emoji = ""
    var start: Date?
    var end: Date?
    var allDay = false
    /// False when no date or time was recognised (the caller uses its own start).
    var found = false
    /// Written by Apple Intelligence instead of the rules.
    var byAI = false
}

/// Quick Add recognition (1.1.2), without AI. Finds the date, time, place, title and notes in a typed sentence or in a
/// pasted message ("Hoi allemaal! Zaterdag de 20e om 3 uur de verjaardag van oma, bij tante Ria in Deventer").
/// Knows Dutch, English, German, French and Spanish words. The same rules are in android/…/core/QuickParse.java,
/// which has the tests (tools/quickparse); keep both equal.
enum QuickParse {
    private static let L = "(?<![\\p{L}\\p{N}])"
    private static let R = "(?![\\p{L}\\p{N}])"
    private static let maskChar: unichar = 0x0001

    // MARK: words

    private static let weekdays: [String: Int] = {
        var m: [String: Int] = [:]
        let rows: [(Int, [String])] = [
            (1, ["monday", "maandag", "montag", "lundi", "lunes"]),
            (2, ["tuesday", "dinsdag", "dienstag", "mardi", "martes"]),
            (3, ["wednesday", "woensdag", "mittwoch", "mercredi", "miércoles", "miercoles"]),
            (4, ["thursday", "donderdag", "donnerstag", "jeudi", "jueves"]),
            (5, ["friday", "vrijdag", "freitag", "vendredi", "viernes"]),
            (6, ["saturday", "zaterdag", "samstag", "sonnabend", "samedi", "sábado", "sabado"]),
            (7, ["sunday", "zondag", "sonntag", "dimanche", "domingo"]),
        ]
        for (d, names) in rows { for n in names { m[n] = d } }
        return m
    }()

    private static let months: [String: Int] = {
        var m: [String: Int] = [:]
        let rows: [(Int, [String])] = [
            (1, ["january", "januari", "januar", "jänner", "janvier", "enero", "jan"]),
            (2, ["february", "februari", "februar", "février", "fevrier", "febrero", "feb", "febr"]),
            (3, ["march", "maart", "märz", "maerz", "mars", "marzo", "mar", "mrt", "mär"]),
            (4, ["april", "avril", "abril", "apr", "avr"]),
            (5, ["may", "mei", "mai", "mayo"]),
            (6, ["june", "juni", "juin", "junio", "jun"]),
            (7, ["july", "juli", "juillet", "julio", "jul"]),
            (8, ["august", "augustus", "août", "aout", "agosto", "aug"]),
            (9, ["september", "septembre", "septiembre", "setiembre", "sep", "sept"]),
            (10, ["october", "oktober", "octobre", "octubre", "oct", "okt"]),
            (11, ["november", "novembre", "noviembre", "nov"]),
            (12, ["december", "dezember", "décembre", "decembre", "diciembre", "dec", "dez", "déc", "dic"]),
        ]
        for (d, names) in rows { for n in names { m[n] = d } }
        return m
    }()

    private static let shortWeekdays: [String: Int] = {
        var m: [String: Int] = [:]
        let rows: [(Int, [String])] = [
            (1, ["ma", "mon", "mo", "lun"]), (2, ["di", "tue", "tues", "mar"]), (3, ["wo", "wed", "mi", "mer", "mié"]),
            (4, ["do", "thu", "thur", "thurs", "jeu", "jue"]), (5, ["vr", "fri", "fr", "ven", "vie"]),
            (6, ["za", "sat", "sa", "sam", "sáb"]), (7, ["zo", "sun", "so", "dim", "dom"]),
        ]
        for (d, names) in rows { for n in names { m[n] = d } }
        return m
    }()

    private static func alternation(_ words: some Collection<String>) -> String {
        words.sorted { $0.count > $1.count }.map { NSRegularExpression.escapedPattern(for: $0) }.joined(separator: "|")
    }

    /// today / tomorrow / the day after, with Dutch compounds that also say the part of the day.
    private static let relative: [(String, Int, String)] = [
        ("morgenochtend", 1, "m"), ("morgenmiddag", 1, "a"), ("morgenavond", 1, "e"),
        ("vanochtend", 0, "m"), ("vanmorgen", 0, "m"), ("vanmiddag", 0, "a"), ("vanavond", 0, "e"),
        ("tonight", 0, "e"), ("this evening", 0, "e"), ("this afternoon", 0, "a"), ("this morning", 0, "m"),
        ("heute abend", 0, "e"), ("heute nachmittag", 0, "a"), ("heute morgen", 0, "m"), ("ce soir", 0, "e"),
        ("tomorrow morning", 1, "m"), ("tomorrow afternoon", 1, "a"), ("tomorrow evening", 1, "e"),
        ("morgen früh", 1, "m"), ("morgen abend", 1, "e"), ("morgen nachmittag", 1, "a"),
        ("day after tomorrow", 2, ""), ("overmorgen", 2, ""), ("übermorgen", 2, ""), ("uebermorgen", 2, ""),
        ("après-demain", 2, ""), ("apres-demain", 2, ""), ("pasado mañana", 2, ""),
        ("today", 0, ""), ("vandaag", 0, ""), ("heute", 0, ""), ("aujourd'hui", 0, ""), ("hoy", 0, ""),
        ("tomorrow", 1, ""), ("morgen", 1, ""), ("demain", 1, ""), ("mañana", 1, ""),
    ]

    // MARK: patterns

    // swiftlint:disable:next force_try
    private static let never = try! NSRegularExpression(pattern: "(?!)")

    private static func re(_ p: String) -> NSRegularExpression {
        // The patterns are fixed and tested in Java; if one would not compile, it simply never matches.
        (try? NSRegularExpression(pattern: p, options: [.caseInsensitive]))
            ?? never
    }

    private static let ord = "(?:e|ste|de|th|st|nd|rd|er)"
    private static let yearP = "(?:,?\\s+(?:de\\s+)?(\\d{4}))?"
    private static let nextWords = "next|volgende|nächsten|nächste|naechsten|naechste"
    private static let nearWords = "on|op|am|le|el|this|deze|coming|komende|aanstaande|diesen|kommenden|ce"
    private static let partSuffix = "(ochtend|middag|avond|nacht|morgen|vormittag|nachmittag|abend)?"
    private static let pre = "(?:(?:om|at|um|à|a las|a la|vers|rond|around|tegen|van|vanaf|from|von|ab)\\s+)?"
    private static let ampmP = "(?:\\s*([ap])\\.?\\s?m\\.?(?![\\p{L}]))"

    private static let relativeP = re(L + "(" + alternation(relative.map { $0.0 }) + ")" + R)
    private static let dayMonthP = re(L + "(?:(?:on|op|am|le|el)\\s+)?(?:(?:de|the|den)\\s+)?(\\d{1,2})(?:" + ord
        + "|\\.)?\\s*(?:de\\s+|of\\s+)?(" + alternation(months.keys) + ")\\.?" + yearP + R)
    private static let monthDayP = re(L + "(" + alternation(months.keys) + ")\\.?\\s+(?:the\\s+)?(\\d{1,2})(?:st|nd|rd|th)?" + yearP + R)
    private static let numericP = re(L + "(\\d{1,2})([-/.])(\\d{1,2})(?:\\2(\\d{4}|\\d{2}))?(\\.)?(?![\\p{N}:])")
    private static let dayOnlyP = re(L + "(?:(?:(?:on|op|le|el)\\s+)?(?:de|the|den)\\s+)?(\\d{1,2})" + ord + R
        + "|" + L + "(?:den|am)\\s+(\\d{1,2})\\.")
    private static let nextWeekP = re(L + "(volgende week|next week|nächste woche|naechste woche|la semaine prochaine|semaine prochaine|la próxima semana|la semana que viene)" + R)
    private static let weekdayP = re(L + "(?:(" + nextWords + "|" + nearWords + "|el próximo|el proximo|próximo|proximo)\\s+)?("
        + alternation(weekdays.keys) + ")" + partSuffix + "(?:\\s+(a\\.s\\.|aanstaande|prochain|próximo|proximo|que viene))?" + R + "(?:\\s*,)?")
    private static let weekdayShortP = re(L + "(" + alternation(shortWeekdays.keys) + ")\\.?(?=\\s*\\d)")

    private static let timeColonP = re(L + pre + "(\\d{1,2})[:.](\\d{2})(?![\\p{N}])" + ampmP + "?(?:\\s*(?:uur|u|h|uhr)" + R + ")?")
    private static let timeUnitP = re(L + pre + "(\\d{1,2})\\s*(?:uur|u|h|uhr|heures?)(?:\\s*(\\d{2}))?" + R)
    private static let timeAmpmP = re(L + pre + "(\\d{1,2})" + ampmP)
    private static let timeHalfP = re(L + "(?:om\\s+)?half\\s+(\\d{1,2})" + R + "(?:\\s*(?:uur|u)" + R + ")?")
    private static let timeBareP = re(L + "(?:om|at|um|à|a las|a la|vers|rond|around|tegen)\\s+(\\d{1,2})(?![\\p{L}\\p{N}]|[:.]\\d)")
    /// van 3 tot 5, from 3 to 5, tussen 3 en 5
    private static let timeRangeWordP = re(L + "(?:van|from|von|vanaf|tussen|between)\\s+(\\d{1,2})(?:[:.](\\d{2}))?(?=\\s*(?:-|–|—|tot|to|until|till|bis|en|and)\\s*\\d)")
    /// 3-5pm, 10-12 uur
    private static let timeRangeUnitP = re(L + "(\\d{1,2})(?:[:.](\\d{2}))?(?=\\s*(?:-|–|—)\\s*\\d{1,2}(?:[:.]\\d{2})?\\s*(?:[ap]\\.?\\s?m|uur|u|h|uhr)(?![\\p{L}]))")
    private static let rangeEndP = re("\\s*(?:-|–|—|tot|to|until|till|t/m|bis|à|hasta|en|and)\\s*(\\d{1,2})(?:[:.h](\\d{2}))?" + ampmP + "?(?:\\s*(?:uur|u|h|uhr)" + R + ")?(?![\\p{N}])")
    private static let partP = re(L + "(?:(?:'s|in de|in the|am|le|la|por la|en la|de la|tussen de)\\s*)?('?s?avonds?|evening|abends?|soir|noche|'?s?middags?|afternoon|nachmittags?|après-midi|apres-midi|tarde|'?s?ochtends?|morning|morgens|vormittags?|matin)" + R)

    private static let abbreviationP = re(L + "(dr|mr|mrs|ms|st|prof|ir|ing|mw|dhr|nr|ca|bv|evt|zgn|ong|vs|etc|jr|sr)$")
    private static let greetingP = re("^(hoi|hi|hey|hallo|hello|hoihoi|dag|beste|lieve|dear|liebe|lieber|hola|salut|bonjour|goedemorgen|goedemiddag|goedenavond|good morning|good afternoon|guten tag|moi|yo|hee|heey)" + R)
    private static let locationP = re(L + "(bij|bei|chez|at|in|im|@)\\s+")
    private static let locationStopP = re(L + "(om|met|with|mit|avec|con|voor|for|für|pour|and|und|et|naar|to|from|vanaf)" + R)
    private static let leadWordsP = re("^(?:(?:en|and|und|et|y|op|on|am|om|at|is|zijn|we|wij|er|there|it's|het|de|een|the|a|an|der|die|das|le|la|les|el|los|las)\\s+)+")
    private static let trailWordsP = re("(?:\\s+(?:en|and|und|et|y|op|on|am|om|at|van|from|vanaf|voor|for|de|het|the|is|zijn|in|bij|met|with|tot))+$")
    private static let afterNumericP = re("^\\s*(uur|u|h|uhr|am|pm)(?![\\p{L}])")
    private static let beforeNumericP = re("(van|from|von|om|at)\\s+$")
    private static let articleP = re("^(de|het|der|die|das|the)\\s+")
    private static let articleInP = re("^(de|het|der|die|das|dem|den)\\s+")
    private static let edgeP = re("^[\\s\\-–—…\"'“”‘’.!?]+|[\\s\\-–—…\"'“”‘’.!?]+$")
    private static let spacesP = re("\\s+")
    private static let noteEdgeP = re("^[\\p{P}\\p{S}\\s]+|[\\s,;:]+$")

    // MARK: helpers

    private final class State {
        let s: NSString
        var used: [Bool]
        var spans: [NSRange] = []
        init(_ s: NSString) { self.s = s; used = Array(repeating: false, count: s.length) }

        func free(_ r: NSRange) -> Bool {
            guard r.length > 0 else { return false }
            for i in r.location..<(r.location + r.length) where used[i] { return false }
            return true
        }

        func take(_ r: NSRange) {
            for i in r.location..<(r.location + r.length) { used[i] = true }
            spans.append(r)
        }

        func first(_ p: NSRegularExpression) -> NSTextCheckingResult? {
            for m in p.matches(in: s as String, range: NSRange(location: 0, length: s.length)) where free(m.range) {
                return m
            }
            return nil
        }

        func group(_ m: NSTextCheckingResult, _ i: Int) -> String? {
            guard i < m.numberOfRanges else { return nil }
            let r = m.range(at: i)
            return r.location == NSNotFound ? nil : s.substring(with: r)
        }
    }

    private static func int(_ s: String?) -> Int? { s.flatMap { Int($0) } }

    private static func isEmoji(_ v: UInt32) -> Bool {
        (0x1F000...0x1FAFF).contains(v) || (0x2600...0x27BF).contains(v) || (0x2B00...0x2BFF).contains(v)
            || v == 0x200D || v == 0xFE0F || v == 0x20E3
    }

    private static func matches(_ p: NSRegularExpression, _ s: String) -> Bool {
        p.firstMatch(in: s, range: NSRange(location: 0, length: (s as NSString).length)) != nil
    }

    private static func replace(_ p: NSRegularExpression, in s: String, with t: String = "") -> String {
        p.stringByReplacingMatches(in: s, range: NSRange(location: 0, length: (s as NSString).length), withTemplate: t)
    }

    private static func replaceFirst(_ p: NSRegularExpression, in s: String) -> String {
        guard let m = p.firstMatch(in: s, range: NSRange(location: 0, length: (s as NSString).length)) else { return s }
        return (s as NSString).replacingCharacters(in: m.range, with: "")
    }

    private static func applyAmPm(_ h: Int, _ ap: String) -> Int {
        let pm = ap.lowercased() == "p"
        if h == 12 { return pm ? 12 : 0 }
        return pm ? h + 12 : h
    }

    private static func partOf(_ w: String) -> String {
        var x = w.lowercased().replacingOccurrences(of: "'", with: "")
        if x.hasPrefix("s") && !x.hasPrefix("soir") { x.removeFirst() }
        for p in ["avond", "evening", "abend", "soir", "noche", "nacht"] where x.hasPrefix(p) { return "e" }
        for p in ["middag", "afternoon", "nachmittag", "après", "apres", "tarde"] where x.hasPrefix(p) { return "a" }
        return "m"
    }

    private static func hasLetter(_ t: String) -> Bool { t.unicodeScalars.contains { CharacterSet.letters.contains($0) } }

    private static func capitalize(_ t: String) -> String {
        guard let f = t.first else { return t }
        return String(f).uppercased() + t.dropFirst()
    }

    private static func clean(_ c: String) -> String {
        var x = replace(spacesP, in: c.replacingOccurrences(of: "\u{1}", with: " "), with: " ")
            .trimmingCharacters(in: .whitespaces)
        x = replace(edgeP, in: x)
        var before = ""
        repeat {
            before = x
            x = replaceFirst(leadWordsP, in: x)
            if x.trimmingCharacters(in: .whitespaces).isEmpty { x = before.trimmingCharacters(in: .whitespaces) }
            x = replaceFirst(trailWordsP, in: x)
            x = replace(edgeP, in: x).trimmingCharacters(in: .whitespaces)
        } while x != before && !x.isEmpty
        return hasLetter(x) ? x : ""
    }

    private static func sentences(_ s: NSString) -> [NSRange] {
        var out: [NSRange] = []
        var start = 0
        let n = s.length
        func digit(_ i: Int) -> Bool { i >= 0 && i < n && (0x30...0x39).contains(s.character(at: i)) }
        func letter(_ i: Int) -> Bool {
            guard i >= 0 && i < n, let u = Unicode.Scalar(s.character(at: i)) else { return false }
            return CharacterSet.letters.contains(u)
        }
        func space(_ i: Int) -> Bool {
            guard i < n else { return true }
            guard let u = Unicode.Scalar(s.character(at: i)) else { return false }
            return CharacterSet.whitespacesAndNewlines.contains(u)
        }
        for i in 0..<n {
            let c = s.character(at: i)
            var brk = c == 0x0A || c == 0x21 || c == 0x3F   // \n ! ?
            if c == 0x2E {   // .
                brk = space(i + 1) && !(digit(i - 1) && digit(i + 1))
                // a.s. / e.g.: a single letter before the dot is an abbreviation
                if brk && letter(i - 1) && !letter(i - 2) { brk = false }
                if brk {
                    let from = max(0, i - 5)
                    if matches(abbreviationP, s.substring(with: NSRange(location: from, length: i - from))) { brk = false }
                }
            }
            if brk {
                if i > start { out.append(NSRange(location: start, length: i - start)) }
                start = i + 1
            }
        }
        if start < n { out.append(NSRange(location: start, length: n - start)) }
        return out
    }

    private static func isGreeting(_ t: String) -> Bool {
        if t.contains("\u{1}") { return false }
        let x = t.trimmingCharacters(in: .whitespaces)
        guard matches(greetingP, x) else { return false }
        return x.split(whereSeparator: \.isWhitespace).count <= 4
    }

    // MARK: parse

    /// - Parameter monthFirst: numeric dates as month/day (United States) instead of day/month.
    static func parse(_ text: String, now: Date, durationMinutes: Int, calendar cal: Calendar,
                      monthFirst: Bool) -> QuickAddResult {
        var r = QuickAddResult()
        // emoji: the first one becomes the event's emoji, all of them become a clause break
        var plain = ""
        var emoji = ""
        var inEmoji = false, emojiDone = false
        for u in text.unicodeScalars {
            let skin = (0x1F3FB...0x1F3FF).contains(u.value)
            if isEmoji(u.value) || (inEmoji && skin) {
                if !emojiDone { emoji.unicodeScalars.append(u) }
                plain += String(repeating: ";", count: String(u).utf16.count)
                inEmoji = true
            } else {
                if inEmoji && !emoji.isEmpty { emojiDone = true }
                inEmoji = false
                plain.unicodeScalars.append(u)
            }
        }
        r.emoji = emoji.replacingOccurrences(of: "\u{200D}", with: "").isEmpty ? "" : emoji
        let s = plain.replacingOccurrences(of: "\r", with: "\n") as NSString
        let st = State(s)
        let today = cal.startOfDay(for: now)
        func isoWeekday(_ d: Date) -> Int { (cal.component(.weekday, from: d) + 5) % 7 + 1 }
        func ymd(_ y: Int, _ m: Int, _ d: Int) -> Date? {
            guard let date = cal.date(from: DateComponents(year: y, month: m, day: d)) else { return nil }
            let c = cal.dateComponents([.year, .month, .day], from: date)
            return c.year == y && c.month == m && c.day == d ? date : nil
        }

        // ---- dates
        var relDays = -1
        var part = ""
        if let m = st.first(relativeP), let w = st.group(m, 1)?.lowercased() {
            if let rel = relative.first(where: { $0.0 == w }) { relDays = rel.1; part = rel.2 }
            st.take(m.range)
        }
        var day = -1, month = -1, year = -1
        if let m = st.first(dayMonthP), let mo = st.group(m, 2).flatMap({ months[$0.lowercased()] }), let d = int(st.group(m, 1)) {
            day = d; month = mo
            if let y = int(st.group(m, 3)) { year = y }
            st.take(m.range)
        } else if let m = st.first(monthDayP), let mo = st.group(m, 1).flatMap({ months[$0.lowercased()] }), let d = int(st.group(m, 2)) {
            month = mo; day = d
            if let y = int(st.group(m, 3)) { year = y }
            st.take(m.range)
        }
        if day < 0 {
            for nm in numericP.matches(in: s as String, range: NSRange(location: 0, length: s.length)) where st.free(nm.range) {
                let sep = st.group(nm, 2) ?? ""
                let hasYear = st.group(nm, 4) != nil
                if sep == "." && !hasYear && st.group(nm, 5) == nil { continue }      // 15.30 is a time
                let end = nm.range.location + nm.range.length
                if matches(afterNumericP, s.substring(from: end)) { continue }        // 10-12 uur is a range
                if sep == "-" && matches(beforeNumericP, s.substring(to: nm.range.location).lowercased()) { continue }
                guard let a = int(st.group(nm, 1)), let b = int(st.group(nm, 3)) else { continue }
                let d = monthFirst ? b : a, mo = monthFirst ? a : b
                if mo < 1 || mo > 12 || d < 1 || d > 31 { continue }
                day = d; month = mo
                if hasYear, var y = int(st.group(nm, 4)) { if y < 100 { y += 2000 }; year = y }
                st.take(nm.range)
                break
            }
        }
        if day < 0, let m = st.first(dayOnlyP), let d = int(st.group(m, 1) ?? st.group(m, 2)), (1...31).contains(d) {
            day = d
            st.take(m.range)
        }
        var weekday = -1
        var next = false, nextWeek = false
        if let m = st.first(nextWeekP) { nextWeek = true; st.take(m.range) }
        if let m = st.first(weekdayP), let w = st.group(m, 2).flatMap({ weekdays[$0.lowercased()] }) {
            weekday = w
            let mod = st.group(m, 1)?.lowercased() ?? ""
            next = mod.range(of: "^(" + nextWords + ")$", options: .regularExpression) != nil
            if let p = st.group(m, 3), part.isEmpty { part = partOf(p) }
            st.take(m.range)
        } else if let m = st.first(weekdayShortP), let w = st.group(m, 1).flatMap({ shortWeekdays[$0.lowercased()] }) {
            weekday = w
            st.take(m.range)
        }

        // ---- time
        var hour = -1, minute = 0
        var ampm = false
        var kind = -1
        var best: NSTextCheckingResult?
        let timePatterns = [timeColonP, timeUnitP, timeAmpmP, timeHalfP, timeBareP, timeRangeWordP, timeRangeUnitP]
        for (k, p) in timePatterns.enumerated() {
            for tm in p.matches(in: s as String, range: NSRange(location: 0, length: s.length)) {
                guard st.free(tm.range), validTime(k, tm, st) else { continue }
                if best == nil || tm.range.location < best!.range.location
                    || (tm.range.location == best!.range.location && tm.range.length > best!.range.length) {
                    best = tm; kind = k
                }
                break
            }
        }
        var timeEnd = -1
        if let b = best {
            switch kind {
            case 0:
                hour = int(st.group(b, 1)) ?? 0; minute = int(st.group(b, 2)) ?? 0
                if let ap = st.group(b, 3) { hour = applyAmPm(hour, ap); ampm = true }
            case 1: hour = int(st.group(b, 1)) ?? 0; minute = int(st.group(b, 2)) ?? 0
            case 2: hour = applyAmPm(int(st.group(b, 1)) ?? 0, st.group(b, 2) ?? "a"); ampm = true
            case 3: hour = (int(st.group(b, 1)) ?? 1) - 1; minute = 30; if hour < 0 { hour = 23 }
            case 5, 6: hour = int(st.group(b, 1)) ?? 0; minute = int(st.group(b, 2)) ?? 0
            default: hour = int(st.group(b, 1)) ?? 0
            }
            timeEnd = b.range.location + b.range.length
            st.take(b.range)
        }
        var endHour = -1, endMinute = 0
        var endAmpm = false
        if hour >= 0, let em = rangeEndP.firstMatch(in: s as String, options: .anchored,
                                                    range: NSRange(location: timeEnd, length: s.length - timeEnd)),
           st.free(em.range), var eh = int(st.group(em, 1)) {
            let emin = int(st.group(em, 2)) ?? 0
            if let ap = st.group(em, 3) { eh = applyAmPm(eh, ap); endAmpm = true }
            if eh <= 23 && emin <= 59 {
                endHour = eh; endMinute = emin
                st.take(em.range)
                if !ampm && endAmpm && hour < 12 && hour + 12 <= endHour { hour += 12; ampm = true }
                else if !ampm && endAmpm { ampm = true }
            }
        }
        if part.isEmpty, let m = st.first(partP), let w = st.group(m, 1) {
            part = partOf(w)
            st.take(m.range)
        }
        if hour >= 0 && !ampm {
            if hour < 12 && (part == "a" || part == "e") { hour += 12 }
            else if part.isEmpty && (1...6).contains(hour) && kind != 0 { hour += 12 }   // "om 3 uur" is in the afternoon, 6:30 stays
        }
        if endHour >= 0 && !endAmpm && hour >= 0 {
            if endHour < 12 && endHour * 60 + endMinute <= hour * 60 + minute && endHour + 12 <= 23 { endHour += 12 }
        }
        if hour < 0 && !part.isEmpty { hour = part == "m" ? 9 : part == "a" ? 14 : 19 }

        // ---- resolve
        var date: Date?
        let todayC = cal.dateComponents([.year, .month, .day], from: today)
        if day > 0 && month > 0 {
            let y = year > 0 ? year : (todayC.year ?? 2026)
            date = ymd(y, month, day)
            if let d = date, year < 0, d < today { date = ymd(y + 1, month, day) }
        } else if day > 0 {
            var firstHit: Date?
            var i = 0
            while i < 13 && (firstHit == nil || i < 2) {
                let base = cal.date(byAdding: .month, value: i, to: ymd(todayC.year!, todayC.month!, 1) ?? today) ?? today
                let bc = cal.dateComponents([.year, .month], from: base)
                i += 1
                guard let c = ymd(bc.year!, bc.month!, day), c >= today else { continue }
                if firstHit == nil { firstHit = c }
                if weekday < 0 || isoWeekday(c) == weekday { date = c; break }
            }
            if date == nil { date = firstHit }
        } else if relDays >= 0 {
            date = cal.addingDays(relDays, to: today)
        } else if weekday > 0 && nextWeek {
            date = cal.addingDays(7 + weekday - isoWeekday(today), to: today)
        } else if weekday > 0 {
            var diff = (weekday - isoWeekday(today) + 7) % 7
            if diff == 0 && next { diff = 7 }
            date = cal.addingDays(diff, to: today)
        } else if nextWeek {
            date = cal.addingDays(7, to: today)
        }
        if date == nil && hour >= 0 {
            date = today
            let nowC = cal.dateComponents([.hour, .minute], from: now)
            let nowMin = (nowC.hour ?? 0) * 60 + (nowC.minute ?? 0)
            if min(hour, 23) * 60 + min(minute, 59) < nowMin - 60 && (nowC.hour ?? 0) >= 1 { date = cal.addingDays(1, to: today) }
        }
        r.found = date != nil
        if let date {
            if (0...23).contains(hour) && minute <= 59, let start = cal.date(bySettingHour: hour, minute: minute, second: 0, of: date) {
                r.allDay = false
                r.start = start
                if endHour >= 0, var e = cal.date(bySettingHour: endHour, minute: endMinute, second: 0, of: date) {
                    if e <= start { e = cal.addingDays(1, to: e) }
                    r.end = e
                } else {
                    r.end = start.addingTimeInterval(TimeInterval(max(5, durationMinutes) * 60))
                }
            } else {
                r.allDay = true
                r.start = date
                r.end = date
            }
        }

        // ---- title, place and notes
        let masked = NSMutableString(string: s as String)
        for sp in st.spans {
            masked.replaceCharacters(in: sp, with: String(repeating: "\u{1}", count: sp.length))
        }
        let ms = masked as NSString
        let sents = sentences(ms)
        var firstSpan = st.spans.map(\.location).min() ?? Int.max
        if let b = best { firstSpan = b.range.location }   // a message: the sentence with the time is the event
        var mainIndex = sents.firstIndex(where: { firstSpan >= $0.location && firstSpan < $0.location + $0.length }) ?? -1
        var skip = Set<Int>()
        for (i, se) in sents.enumerated() {
            let t = ms.substring(with: se).trimmingCharacters(in: .whitespaces)
            if i != mainIndex && (isGreeting(t) || !hasLetter(t)) { skip.insert(i) }
        }
        if mainIndex < 0 { mainIndex = sents.indices.first(where: { !skip.contains($0) }) ?? -1 }
        var notes: [String] = []
        if mainIndex >= 0 {
            var main = ms.substring(with: sents[mainIndex])
            let mainNS = main as NSString
            for lm in locationP.matches(in: main, range: NSRange(location: 0, length: mainNS.length)) {
                let from = lm.range.location + lm.range.length
                var to = from
                let stops = Set(",;:!?()\n\u{1}".utf16)
                while to < mainNS.length && !stops.contains(mainNS.character(at: to)) { to += 1 }
                var rest = mainNS.substring(with: NSRange(location: from, length: to - from))
                if let stop = locationStopP.firstMatch(in: rest, range: NSRange(location: 0, length: (rest as NSString).length)),
                   stop.range.location > 0 {
                    rest = (rest as NSString).substring(to: stop.range.location)
                }
                var place = rest.trimmingCharacters(in: .whitespaces)
                let trigger = mainNS.substring(with: lm.range(at: 1)).lowercased()
                guard let f = place.unicodeScalars.first, CharacterSet.alphanumerics.contains(f) else { continue }
                if trigger == "in" || trigger == "im" {
                    let bare = replaceFirst(articleP, in: place)
                    guard let b = bare.first, b.isUppercase else { continue }
                }
                if trigger == "at", let c = place.first, c.isNumber { continue }
                if place.split(whereSeparator: \.isWhitespace).count > 7 { continue }
                if trigger == "in" || trigger == "im" || trigger == "at" { place = replaceFirst(articleInP, in: place) }
                r.location = capitalize(place)
                let placeEnd = from + (rest as NSString).length
                let mm = NSMutableString(string: main)
                let cut = NSRange(location: lm.range.location, length: placeEnd - lm.range.location)
                mm.replaceCharacters(in: cut, with: String(repeating: "\u{1}", count: cut.length))
                main = mm as String
                break
            }
            let chunks = main.components(separatedBy: CharacterSet(charactersIn: "\u{1},;:()\n"))
                .map(clean).filter(hasLetter)
            if let f = chunks.first {
                r.title = capitalize(f)
                notes += chunks.dropFirst().map(capitalize)
            }
        }
        for (i, se) in sents.enumerated() where i != mainIndex && !skip.contains(i) {
            var t = replace(spacesP, in: ms.substring(with: se).replacingOccurrences(of: "\u{1}", with: " ")
                .replacingOccurrences(of: ";", with: " "), with: " ").trimmingCharacters(in: .whitespaces)
            t = replaceFirst(trailWordsP, in: t)
            t = replace(noteEdgeP, in: t)
            if hasLetter(t) { notes.append(capitalize(t)) }
        }
        r.notes = notes.joined(separator: "\n")
        if r.title.count > 80 { r.title = String(r.title.prefix(80)).trimmingCharacters(in: .whitespaces) }
        return r
    }

    private static func validTime(_ kind: Int, _ m: NSTextCheckingResult, _ st: State) -> Bool {
        guard let h = int(st.group(m, 1)) else { return false }
        switch kind {
        case 0: return h <= 23 && (int(st.group(m, 2)) ?? 99) <= 59 && (st.group(m, 3) == nil || (1...12).contains(h))
        case 1, 5, 6: return h <= 23 && (int(st.group(m, 2)) ?? 0) <= 59
        case 2: return (1...12).contains(h)
        case 3: return (1...24).contains(h)
        default: return h <= 23
        }
    }
}
