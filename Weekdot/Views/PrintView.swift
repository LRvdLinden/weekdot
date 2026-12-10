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

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(alignment: .firstTextBaseline) {
                Text(verbatim: Self.title(period: period, date: date, calendar: calendar))
                    .font(.system(size: 20, weight: .bold))
                Spacer()
                Text(verbatim: "Weekdot").font(.system(size: 11, weight: .semibold)).foregroundStyle(Color.weekdotRed)
            }
            switch period {
            case .week: week
            case .month: month
            }
        }
        .padding(28)
        .foregroundStyle(.black)
        .background(Color.white)
    }

    private func items(_ day: Date) -> [EventItem] {
        store.events(from: day, to: calendar.addingDays(1, to: day))
            .filter { !$0.isDeclined }
            .sorted { ($0.isAllDay ? 0 : 1, $0.start) < ($1.isAllDay ? 0 : 1, $1.start) }
    }

    private func line(_ e: EventItem, size: CGFloat) -> some View {
        HStack(alignment: .firstTextBaseline, spacing: 4) {
            Circle().fill(Color(hex: e.colorHex) ?? .weekdotRed).frame(width: size * 0.6, height: size * 0.6)
            Text(verbatim: (e.isAllDay ? "" : Fmt.time(e.start) + " ") + e.displayTitle)
                .font(.system(size: size))
                .strikethrough(e.isReminder && e.isCompleted)
                .lineLimit(2)
        }
    }

    private var week: some View {
        let start = calendar.startOfWeek(for: date)
        return HStack(alignment: .top, spacing: 0) {
            ForEach(0..<7, id: \.self) { i in
                let day = calendar.addingDays(i, to: start)
                VStack(alignment: .leading, spacing: 4) {
                    Text(verbatim: day.formatted(.dateTime.weekday(.wide)) + " " + day.formatted(.dateTime.day()))
                        .font(.system(size: 11, weight: .bold))
                        .foregroundStyle(calendar.isDateInToday(day) ? Color.weekdotRed : Color.black)
                    Divider()
                    ForEach(items(day).prefix(16)) { e in line(e, size: 8.5) }
                    Spacer(minLength: 0)
                }
                .padding(5)
                .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
                .overlay(alignment: .trailing) { if i < 6 { Rectangle().fill(Color.black.opacity(0.15)).frame(width: 0.5) } }
            }
        }
        .overlay(RoundedRectangle(cornerRadius: 4).stroke(Color.black.opacity(0.2), lineWidth: 0.5))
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
                    Text(verbatim: calendar.addingDays(i, to: gridStart).formatted(.dateTime.weekday(.abbreviated)))
                        .font(.system(size: 9, weight: .bold))
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .padding(.horizontal, 4).padding(.bottom, 3)
                }
            }
            ForEach(0..<weeks, id: \.self) { w in
                HStack(spacing: 0) {
                    ForEach(0..<7, id: \.self) { i in
                        let day = calendar.addingDays(w * 7 + i, to: gridStart)
                        let inMonth = calendar.component(.month, from: day) == thisMonth
                        VStack(alignment: .leading, spacing: 1.5) {
                            Text(verbatim: day.formatted(.dateTime.day()))
                                .font(.system(size: 9, weight: .semibold))
                                .foregroundStyle(calendar.isDateInToday(day) ? Color.weekdotRed : (inMonth ? Color.black : Color.gray))
                            if inMonth {
                                let list = items(day)
                                ForEach(list.prefix(4)) { e in line(e, size: 7) }
                                if list.count > 4 {
                                    Text("+\(list.count - 4) more").font(.system(size: 6.5)).foregroundStyle(.gray)
                                }
                            }
                            Spacer(minLength: 0)
                        }
                        .padding(3)
                        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
                        .overlay(Rectangle().stroke(Color.black.opacity(0.15), lineWidth: 0.5))
                    }
                }
            }
        }
    }
}
