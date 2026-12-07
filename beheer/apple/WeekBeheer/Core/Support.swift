import SwiftUI

/// Tegel met titel, getal en notitie (zelfde als BekendrTile in LRbeheer).
struct WeekdotTile: View {
    let title: LocalizedStringKey
    let value: Int
    let symbol: String
    let color: Color
    var note: LocalizedStringKey?

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            Label(title, systemImage: symbol)
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(color)
            Text(value.formatted())
                .font(Theme.display(.title))
                .monospacedDigit()
                .contentTransition(.numericText())
            if let note { Text(note).font(.caption).foregroundStyle(.secondary) }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .lrCard()
    }
}

/// "2026-12-07" ↔ Date (dagen van de API, in de tijdzone van Amsterdam).
enum WeekdotDay {
    static let formatter: DateFormatter = {
        let f = DateFormatter()
        f.calendar = Calendar(identifier: .gregorian)
        f.locale = Locale(identifier: "en_US_POSIX")
        f.timeZone = TimeZone(identifier: "Europe/Amsterdam")
        f.dateFormat = "yyyy-MM-dd"
        return f
    }()
}
