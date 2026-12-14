import SwiftUI
#if os(macOS)
import PDFKit
#endif

/// Print or save the week or month as a PDF (1.1.0). The page is A4 landscape and always light.
struct PrintView: View {
    enum Period: String, CaseIterable, Identifiable { case week, month; var id: String { rawValue } }

    @EnvironmentObject private var synced: SyncedStore
    @EnvironmentObject private var store: CalendarStore
    @EnvironmentObject private var state: AppState
    @Environment(\.dismiss) private var dismiss
    @State private var period: Period = .week
    @State private var file: URL?

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    Picker("View", selection: $period) {
                        Text("Week").tag(Period.week)
                        Text("Month").tag(Period.month)
                    }
                    .pickerStyle(.segmented)
                } footer: {
                    Text(verbatim: PrintPage.title(period: period, date: state.date, calendar: synced.settings.calendar))
                }
                Section {
                    Button { printFile() } label: { Label("Print", systemImage: "printer") }
                        .disabled(file == nil)
                    if let file {
                        ShareLink(item: file) { Label("Share or Save as PDF", systemImage: "square.and.arrow.up") }
                    }
                }
            }
            .formStyle(.grouped)
            .navigationTitle(Text("Print or Save as PDF…"))
            #if os(iOS)
            .navigationBarTitleDisplayMode(.inline)
            #endif
            .toolbar {
                ToolbarItem(placement: .confirmationAction) { Button("Done") { dismiss() } }
            }
            .task(id: period) { file = makePDF() }
        }
        #if os(macOS)
        .frame(minWidth: 420, minHeight: 280)
        #endif
    }

    private func makePDF() -> URL? {
        let cal = synced.settings.calendar
        let page = PrintPage(period: period, date: state.date, calendar: cal, store: store)
            .environment(\.locale, TimeStyle.locale(for: synced.settings.timeFormat))
            .environment(\.colorScheme, .light)
        let renderer = ImageRenderer(content: page.frame(width: PrintPage.size.width, height: PrintPage.size.height))
        let name = "Weekdot " + PrintPage.title(period: period, date: state.date, calendar: cal)
            .replacingOccurrences(of: "/", with: "-") + ".pdf"
        let url = FileManager.default.temporaryDirectory.appendingPathComponent(name)
        var ok = false
        renderer.render { _, draw in
            var box = CGRect(origin: .zero, size: PrintPage.size)
            guard let ctx = CGContext(url as CFURL, mediaBox: &box, nil) else { return }
            ctx.beginPDFPage(nil)
            draw(ctx)
            ctx.endPDFPage()
            ctx.closePDF()
            ok = true
        }
        return ok ? url : nil
    }

    private func printFile() {
        guard let file else { return }
        #if os(iOS)
        let pc = UIPrintInteractionController.shared
        let info = UIPrintInfo(dictionary: nil)
        info.outputType = .general
        info.orientation = .landscape
        info.jobName = file.deletingPathExtension().lastPathComponent
        pc.printInfo = info
        pc.printingItem = file
        pc.present(animated: true)
        #elseif os(macOS)
        guard let doc = PDFDocument(url: file) else { return }
        let info = NSPrintInfo.shared
        info.orientation = .landscape
        doc.printOperation(for: info, scalingMode: .pageScaleToFit, autoRotate: true)?.run()
        #endif
    }
}

/// One printed page: a week in seven columns, or a month as a grid.
struct PrintPage: View {
    static let size = CGSize(width: 842, height: 595)

    let period: PrintView.Period
    let date: Date
    let calendar: Calendar
    let store: CalendarStore

    static func title(period: PrintView.Period, date: Date, calendar cal: Calendar) -> String {
        switch period {
        case .week:
            let start = cal.startOfWeek(for: date)
            let end = cal.addingDays(6, to: start)
            let week = cal.component(.weekOfYear, from: start)
            let range = start.formatted(.dateTime.day().month(.abbreviated)) + " – " + end.formatted(.dateTime.day().month(.abbreviated).year())
            return String(localized: "Week \(week)") + " · " + range
        case .month:
            return date.formatted(.dateTime.month(.wide).year())
        }
    }

    /// When the page was made, for the footer.
    var printed: Date = Date()

    private static let red = Color.weekdotRed
    private static let ink = Color(red: 0.07, green: 0.07, blue: 0.08)
    private static let muted = Color(red: 0.45, green: 0.45, blue: 0.48)
    private static let hairline = Color.black.opacity(0.12)
    private static let weekend = Color(red: 0.975, green: 0.975, blue: 0.98)

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            header
            VStack(alignment: .leading, spacing: 12) {
                titleRow
                switch period {
                case .week: week
                case .month: month
                }
                footer
            }
            .padding(.horizontal, 28)
            .padding(.top, 14)
            .padding(.bottom, 16)
        }
        .frame(width: Self.size.width, height: Self.size.height, alignment: .topLeading)
        .foregroundStyle(Self.ink)
        .background(Color.white)
    }

    // MARK: header and footer (1.1.2, build 114)

    /// The red band of the Weekdot logo, with its seven dots.
    private var header: some View {
        HStack(spacing: 10) {
            Image("WeekdotLogo")
                .resizable()
                .interpolation(.high)
                .frame(width: 26, height: 26)
                .clipShape(RoundedRectangle(cornerRadius: 6))
                .overlay(RoundedRectangle(cornerRadius: 6).stroke(Color.white.opacity(0.9), lineWidth: 1))
            Text(verbatim: "Weekdot")
                .font(.system(size: 15, weight: .bold))
                .foregroundStyle(.white)
            Spacer()
            HStack(spacing: 6) {
                ForEach(0..<7, id: \.self) { _ in
                    Circle().fill(Color.white).frame(width: 5.5, height: 5.5)
                }
            }
        }
        .padding(.horizontal, 28)
        .frame(height: 44)
        .frame(maxWidth: .infinity)
        .background(Self.red)
    }

    private var titleRow: some View {
        HStack(alignment: .lastTextBaseline, spacing: 10) {
            Text(verbatim: Self.heading(period: period, date: date, calendar: calendar))
                .font(.system(size: 24, weight: .heavy))
            Text(verbatim: Self.subheading(period: period, date: date, calendar: calendar))
                .font(.system(size: 13, weight: .medium))
                .foregroundStyle(Self.muted)
            Spacer()
        }
    }

    /// The calendars on this page with their colors, and when it was printed.
    private var footer: some View {
        let used = calendarsOnPage
        return VStack(spacing: 6) {
            Rectangle().fill(Self.hairline).frame(height: 0.5)
            HStack(alignment: .center, spacing: 12) {
                ForEach(used.prefix(6)) { c in
                    HStack(spacing: 4) {
                        Circle().fill(Color(hex: c.color) ?? Self.red).frame(width: 6, height: 6)
                        Text(verbatim: c.title).font(.system(size: 7.5)).lineLimit(1)
                    }
                }
                Spacer(minLength: 8)
                Text(verbatim: String(localized: "Printed on \(printed.formatted(.dateTime.day().month(.wide).year().hour().minute()))"))
                    .font(.system(size: 7.5))
                    .foregroundStyle(Self.muted)
                Text(verbatim: "weekdot.com")
                    .font(.system(size: 7.5, weight: .semibold))
                    .foregroundStyle(Self.red)
            }
        }
    }

    static func heading(period: PrintView.Period, date: Date, calendar cal: Calendar) -> String {
        switch period {
        case .week: return String(localized: "Week \(cal.component(.weekOfYear, from: cal.startOfWeek(for: date)))")
        case .month: return date.formatted(.dateTime.month(.wide)).capitalized(with: Locale.current)
        }
    }

    static func subheading(period: PrintView.Period, date: Date, calendar cal: Calendar) -> String {
        switch period {
        case .week:
            let start = cal.startOfWeek(for: date)
            let end = cal.addingDays(6, to: start)
            return start.formatted(.dateTime.day().month(.wide)) + " – " + end.formatted(.dateTime.day().month(.wide).year())
        case .month:
            return date.formatted(.dateTime.year())
        }
    }

    private var pageRange: (Date, Date) {
        switch period {
        case .week:
            let s = calendar.startOfWeek(for: date)
            return (s, calendar.addingDays(7, to: s))
        case .month:
            let iv = calendar.dateInterval(of: .month, for: date)
            return (iv?.start ?? date, iv?.end ?? date)
        }
    }

    private struct Legend: Identifiable {
        var title: String
        var color: String
        var id: String { title }
    }

    private var calendarsOnPage: [Legend] {
        let (a, b) = pageRange
        var seen = Set<String>()
        var out: [Legend] = []
        for e in store.events(from: a, to: b) where !e.isDeclined && !e.calendarTitle.isEmpty {
            if seen.insert(e.calendarTitle).inserted { out.append(Legend(title: e.calendarTitle, color: e.colorHex)) }
        }
        return out
    }

    private func items(_ day: Date) -> [EventItem] {
        store.events(from: day, to: calendar.addingDays(1, to: day))
            .filter { !$0.isDeclined }
            .sorted { ($0.isAllDay ? 0 : 1, $0.start) < ($1.isAllDay ? 0 : 1, $1.start) }
    }

    private func isWeekend(_ day: Date) -> Bool { calendar.isDateInWeekend(day) }

    /// An event as a small chip: a colored bar, the time in bold, the title.
    private func chip(_ e: EventItem, size: CGFloat) -> some View {
        let color = Color(hex: e.colorHex) ?? Self.red
        return HStack(alignment: .firstTextBaseline, spacing: 3) {
            if !e.isAllDay {
                Text(verbatim: Fmt.time(e.start)).font(.system(size: size, weight: .semibold)).monospacedDigit()
            }
            Text(verbatim: e.displayTitle)
                .font(.system(size: size))
                .strikethrough(e.isReminder && e.isCompleted)
                .lineLimit(2)
        }
        .padding(.leading, 4)
        .padding(.trailing, 2)
        .padding(.vertical, 1.5)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(color.opacity(e.isAllDay ? 0.22 : 0.10), in: RoundedRectangle(cornerRadius: 2.5))
        .overlay(alignment: .leading) {
            if !e.isAllDay { Rectangle().fill(color).frame(width: 1.8) }
        }
        .clipShape(RoundedRectangle(cornerRadius: 2.5))
    }

    /// The day number; today in a red circle, like in the app.
    private func dayNumber(_ day: Date, size: CGFloat, faded: Bool = false) -> some View {
        let today = calendar.isDateInToday(day)
        return Text(verbatim: day.formatted(.dateTime.day()))
            .font(.system(size: size, weight: .bold))
            .monospacedDigit()
            .foregroundStyle(today ? Color.white : (faded ? Self.muted.opacity(0.6) : Self.ink))
            .frame(minWidth: size * 1.7, minHeight: size * 1.7)
            .background { if today { Circle().fill(Self.red) } }
    }

    private var week: some View {
        let start = calendar.startOfWeek(for: date)
        return HStack(alignment: .top, spacing: 0) {
            ForEach(0..<7, id: \.self) { i in
                let day = calendar.addingDays(i, to: start)
                VStack(alignment: .leading, spacing: 3) {
                    HStack(spacing: 4) {
                        dayNumber(day, size: 13)
                        Text(verbatim: day.formatted(.dateTime.weekday(.wide)).uppercased())
                            .font(.system(size: 7.5, weight: .semibold))
                            .kerning(0.4)
                            .foregroundStyle(calendar.isDateInToday(day) ? Self.red : Self.muted)
                            .lineLimit(1)
                    }
                    .padding(.bottom, 2)
                    ForEach(items(day).prefix(15)) { e in chip(e, size: 7.5) }
                    Spacer(minLength: 0)
                }
                .padding(5)
                .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
                .background(isWeekend(day) ? Self.weekend : Color.white)
                .overlay(alignment: .trailing) { if i < 6 { Rectangle().fill(Self.hairline).frame(width: 0.5) } }
            }
        }
        .clipShape(RoundedRectangle(cornerRadius: 6))
        .overlay(RoundedRectangle(cornerRadius: 6).stroke(Self.hairline, lineWidth: 0.75))
    }

    private var month: some View {
        let first = calendar.dateInterval(of: .month, for: date)?.start ?? date
        let gridStart = calendar.startOfWeek(for: first)
        let thisMonth = calendar.component(.month, from: first)
        let last = calendar.date(byAdding: DateComponents(month: 1, day: -1), to: first) ?? first
        let weeks = (calendar.dateComponents([.day], from: gridStart, to: last).day ?? 30) / 7 + 1
        return VStack(spacing: 0) {
            HStack(spacing: 0) {
                ForEach(0..<7, id: \.self) { i in
                    Text(verbatim: calendar.addingDays(i, to: gridStart).formatted(.dateTime.weekday(.abbreviated)).uppercased())
                        .font(.system(size: 7.5, weight: .semibold))
                        .kerning(0.4)
                        .foregroundStyle(Self.muted)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .padding(.horizontal, 5).padding(.vertical, 4)
                }
            }
            .background(Self.weekend)
            ForEach(0..<weeks, id: \.self) { w in
                HStack(spacing: 0) {
                    ForEach(0..<7, id: \.self) { i in
                        let day = calendar.addingDays(w * 7 + i, to: gridStart)
                        let inMonth = calendar.component(.month, from: day) == thisMonth
                        VStack(alignment: .leading, spacing: 1.5) {
                            dayNumber(day, size: 8.5, faded: !inMonth)
                            if inMonth {
                                let list = items(day)
                                ForEach(list.prefix(4)) { e in chip(e, size: 6.5) }
                                if list.count > 4 {
                                    Text("+\(list.count - 4) more").font(.system(size: 6)).foregroundStyle(Self.muted)
                                }
                            }
                            Spacer(minLength: 0)
                        }
                        .padding(3)
                        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
                        .background(isWeekend(day) || !inMonth ? Self.weekend : Color.white)
                        .overlay(Rectangle().stroke(Self.hairline, lineWidth: 0.5))
                    }
                }
            }
        }
        .clipShape(RoundedRectangle(cornerRadius: 6))
        .overlay(RoundedRectangle(cornerRadius: 6).stroke(Self.hairline, lineWidth: 0.75))
    }
}
