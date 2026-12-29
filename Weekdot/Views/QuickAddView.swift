import SwiftUI
import PhotosUI

extension CalendarStore {
    /// Moves an event and offers Undo.
    func moveUndoable(_ item: EventItem, toStart newStart: Date, state: AppState) {
        let oldStart = item.start
        guard move(item, toStart: newStart) else { return }
        var moved = item
        let duration = item.end.timeIntervalSince(item.start)
        moved.start = newStart
        moved.end = newStart.addingTimeInterval(duration)
        moved.id = item.eventIdentifier + "|" + String(Int(newStart.timeIntervalSince1970))
        state.offerUndo(String(localized: "Event moved")) { [weak self] in
            _ = self?.move(moved, toStart: oldStart)
        }
    }
}

/// Quick Add: type a sentence like "Lunch with Sam tomorrow at 1 pm", or paste a message from a group chat, and
/// Weekdot finds the date, time, place and notes (1.1.2). With Apple Intelligence it also reads long messages.
struct QuickAddView: View {
    @EnvironmentObject private var synced: SyncedStore
    @EnvironmentObject private var store: CalendarStore
    @EnvironmentObject private var state: AppState
    @Environment(\.dismiss) private var dismiss
    @State private var text = ""
    @State private var ai: QuickAddResult?
    @State private var aiFor = ""
    @State private var reading = false
    @FocusState private var focused: Bool
    @State private var photoItem: PhotosPickerItem?
    @State private var showPhotos = false
    @State private var showCamera = false
    @State private var showImageFile = false
    @State private var readingImage = false
    @State private var conflictText: String?
    /// Set when Quick Add opens with an image (shared screenshot, paste).
    var initialImage: Data? = nil

    private var rules: QuickAddResult {
        QuickAddParser.parseFull(text, fallback: state.suggestedStart(settings: synced.settings),
                                 duration: synced.settings.defaultDurationMinutes, calendar: synced.settings.calendar)
    }

    /// The AI reading when it belongs to the current text, otherwise the rules.
    private var parsed: QuickAddResult {
        if let ai, aiFor == text { return ai }
        return rules
    }

    private var isEmpty: Bool { text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    TextField("Lunch with Sam tomorrow at 1 pm", text: $text, axis: .vertical)
                        .lineLimit(1...8)
                        .focused($focused)
                        .submitLabel(.done)
                        .onSubmit(add)
                    imageButtons
                } footer: {
                    if readingImage {
                        Label("Reading the text in the image…", systemImage: "text.viewfinder")
                    } else if WeekdotAI.isAvailable {
                        Text("Type what and when, or paste a message. Apple Intelligence helps to read longer messages.")
                    } else {
                        Text("Type what and when, or paste a message. Weekdot recognises dates, times and places.")
                    }
                }
                if !isEmpty {
                    Section {
                        preview(parsed)
                        Button("More Options…") {
                            let d = eventData(parsed)
                            dismiss()
                            DispatchQueue.main.asyncAfter(deadline: .now() + 0.4) {
                                state.editor = EditorRequest(start: d.start, allDay: d.isAllDay, prefill: d)
                            }
                        }
                    } footer: {
                        if parsed.byAI {
                            Label("Read with Apple Intelligence", systemImage: "sparkles")
                        } else if reading {
                            Label("Apple Intelligence is reading the message…", systemImage: "sparkles")
                        }
                    }
                }
            }
            .formStyle(.grouped)
            .navigationTitle(Text("Quick Add"))
            #if os(iOS)
            .navigationBarTitleDisplayMode(.inline)
            #endif
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Add", action: add).disabled(isEmpty)
                }
            }
            .onAppear {
                if let initialImage {
                    Task { await readImage(initialImage) }
                } else {
                    DispatchQueue.main.asyncAfter(deadline: .now() + 0.3) { focused = true }
                }
            }
            .alert("Overlapping Event", isPresented: Binding(get: { conflictText != nil }, set: { if !$0 { conflictText = nil } })) {
                Button("Save Anyway") { conflictText = nil; addEvent(checked: true) }
                Button("Cancel", role: .cancel) { conflictText = nil }
            } message: {
                Text(conflictText ?? "")
            }
            .photosPicker(isPresented: $showPhotos, selection: $photoItem, matching: .any(of: [.images, .screenshots]))
            .onChange(of: photoItem) { _, picked in
                guard let picked else { return }
                photoItem = nil
                Task {
                    if let data = try? await picked.loadTransferable(type: Data.self) { await readImage(data) }
                }
            }
            .fileImporter(isPresented: $showImageFile, allowedContentTypes: [.image]) { result in
                guard case .success(let url) = result else { return }
                let ok = url.startAccessingSecurityScopedResource()
                defer { if ok { url.stopAccessingSecurityScopedResource() } }
                if let data = try? Data(contentsOf: url) { Task { await readImage(data) } }
            }
            #if os(iOS)
            .fullScreenCover(isPresented: $showCamera) {
                CameraPicker { image in
                    showCamera = false
                    if let data = image?.jpegData(compressionQuality: 0.9) { Task { await readImage(data) } }
                }
                .ignoresSafeArea()
            }
            #endif
            .task(id: text) { await readWithAI() }
        }
        #if os(macOS)
        .frame(minWidth: 440, minHeight: 340)
        #endif
    }

    /// 1.1.5 (121): an event from a photo or screenshot (an invitation, a poster, a ticket, a chat).
    private var imageButtons: some View {
        HStack(spacing: 16) {
            Button { showPhotos = true } label: {
                Label("From Photo or Screenshot", systemImage: "photo.badge.plus")
            }
            #if os(iOS)
            if UIImagePickerController.isSourceTypeAvailable(.camera) {
                Button { showCamera = true } label: {
                    Label("Take Photo", systemImage: "camera")
                }
                .labelStyle(.iconOnly)
            }
            #else
            Button { showImageFile = true } label: {
                Label("Choose File", systemImage: "folder")
            }
            .labelStyle(.iconOnly)
            #endif
            Spacer(minLength: 0)
        }
        .buttonStyle(.borderless)
        .disabled(readingImage)
    }

    private func readImage(_ data: Data) async {
        readingImage = true
        let found = await TextFromImage.read(data)
        readingImage = false
        let t = found.trimmingCharacters(in: .whitespacesAndNewlines)
        if t.isEmpty {
            state.showToast(String(localized: "No text found in this image."))
        } else {
            text = t
        }
    }

    @ViewBuilder
    private func preview(_ p: QuickAddResult) -> some View {
        let start = p.start ?? Date()
        VStack(alignment: .leading, spacing: 4) {
            Text((p.emoji.isEmpty ? "" : p.emoji + " ") + (p.title.isEmpty ? String(localized: "New Event") : p.title))
                .font(.headline)
            Text(p.allDay
                 ? start.formatted(date: .complete, time: .omitted) + " · " + String(localized: "All-day")
                 : Fmt.dateTime(start, date: .complete) + (p.end.map { " – " + Fmt.time($0) } ?? ""))
                .font(.subheadline)
                .foregroundStyle(.secondary)
            if !p.location.isEmpty {
                Label(p.location, systemImage: "mappin.and.ellipse")
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
            }
            if !p.notes.isEmpty {
                Label(p.notes, systemImage: "note.text")
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
                    .lineLimit(3)
            }
            Text(store.calendarTitle(store.defaultCalendarID))
                .font(.caption)
                .foregroundStyle(.secondary)
        }
        .padding(.vertical, 2)
        .overlay {
            if p.byAI {
                RoundedRectangle(cornerRadius: 10)
                    .strokeBorder(AngularGradient(colors: [.pink, .orange, .yellow, .mint, .cyan, .purple, .pink],
                                                  center: .center), lineWidth: 1.5)
                    .padding(-6)
                    .allowsHitTesting(false)
            }
        }
    }

    /// Long or multi-line text (a pasted message): let Apple Intelligence read it, after a short pause in typing.
    private func readWithAI() async {
        let current = text
        let looksLikeMessage = current.count >= 60 || current.contains("\n")
            || current.split(whereSeparator: { ".!?".contains($0) }).count >= 2
        guard WeekdotAI.isAvailable, looksLikeMessage else { reading = false; return }
        try? await Task.sleep(nanoseconds: 800_000_000)
        guard !Task.isCancelled, current == text else { return }
        reading = true
        let s = synced.settings
        let result = await WeekdotAI.event(from: current, rules: rules, now: Date(), calendar: s.calendar,
                                           durationMinutes: s.defaultDurationMinutes)
        guard !Task.isCancelled, current == text else { return }
        reading = false
        if let result { ai = result; aiFor = current }
    }

    private func eventData(_ p: QuickAddResult) -> LocalEventData {
        let s = synced.settings
        var d = LocalEventData()
        d.title = p.title.isEmpty ? String(localized: "New Event") : p.title
        d.location = p.location
        d.notes = p.notes
        d.emoji = p.emoji
        d.isAllDay = p.allDay
        let start = p.start ?? state.suggestedStart(settings: s)
        d.start = p.allDay ? s.calendar.startOfDay(for: start) : start
        d.end = p.allDay ? d.start : (p.end ?? start.addingTimeInterval(TimeInterval(s.defaultDurationMinutes * 60)))
        if p.allDay { d.alarms = s.defaultAllDayAlarmMinutes.map { [$0] } ?? [] }
        else if s.defaultAlarmMinutes >= 0 { d.alarms = [s.defaultAlarmMinutes] }
        return d
    }

    private func add() { addEvent(checked: false) }

    private func addEvent(checked: Bool) {
        guard !isEmpty else { return }
        let d = eventData(parsed)
        if !checked, synced.settings.conflictWarning, !d.isAllDay {
            let list = store.conflicts(start: d.start, end: d.end)
            if !list.isEmpty { conflictText = CalendarStore.conflictMessage(list); return }
        }
        if store.saveEvent(d, calendarID: store.defaultCalendarID, existing: nil, span: .thisEvent) {
            state.date = d.start
            state.showToast(String(localized: "Event added"))
            dismiss()
        }
    }
}

enum QuickAddParser {
    /// Weekdot's own rules first (Dutch, English, German, French, Spanish), then the system's date detector for the
    /// other languages. Without any date or time the event starts at `fallback`.
    static func parseFull(_ text: String, fallback: Date, duration: Int, calendar: Calendar) -> QuickAddResult {
        let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
        var r = QuickParse.parse(trimmed, now: Date(), durationMinutes: duration, calendar: calendar,
                                 monthFirst: Locale.current.region?.identifier == "US")
        if r.found { return r }
        let old = parse(trimmed, fallback: fallback, duration: duration, calendar: calendar)
        if old.title != trimmed {   // the system's date detector found a date
            r.title = old.title
            r.location = ""
            r.notes = ""
        }
        r.start = old.start
        r.end = old.allDay ? old.start : old.end
        r.allDay = old.allDay
        if r.title.isEmpty { r.title = old.title }
        return r
    }

    /// The system's date detector (NSDataDetector), as before 1.1.2.
    static func parse(_ text: String, fallback: Date, duration: Int, calendar: Calendar)
        -> (title: String, start: Date, end: Date, allDay: Bool) {
        let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard let detector = try? NSDataDetector(types: NSTextCheckingResult.CheckingType.date.rawValue),
              let match = detector.firstMatch(in: trimmed, range: NSRange(trimmed.startIndex..., in: trimmed)),
              let date = match.date,
              let range = Range(match.range, in: trimmed) else {
            return (trimmed, fallback, fallback.addingTimeInterval(TimeInterval(duration * 60)), false)
        }
        var title = trimmed
        title.removeSubrange(range)
        title = title.replacingOccurrences(of: "  ", with: " ").trimmingCharacters(in: .whitespacesAndNewlines.union(.punctuationCharacters))
        let matched = String(trimmed[range])
        let h = calendar.component(.hour, from: date), m = calendar.component(.minute, from: date)
        let explicitTime = matched.range(of: #"\d{1,2}[:.h]\d{2}|\d\s?(am|pm|uur|u\b)|\b(at|om|um|à|a las)\s+\d"#,
                                         options: [.regularExpression, .caseInsensitive]) != nil
        // NSDataDetector uses 12:00 for dates without a time
        let hasTime = explicitTime || !((h == 12 || h == 0) && m == 0)
        if !hasTime {
            let day = calendar.startOfDay(for: date)
            return (title, day, day, true)
        }
        let dur = match.duration > 0 ? match.duration : TimeInterval(duration * 60)
        return (title, date, date.addingTimeInterval(dur), false)
    }
}

/// Date navigation shared by iPhone, iPad and Mac. The selected date is not
/// committed until the checkmark/Go button is pressed.
struct GoToDateView: View {
    @EnvironmentObject private var state: AppState
    @EnvironmentObject private var synced: SyncedStore
    @Environment(\.dismiss) private var dismiss
    @State private var date = Date()

    @State private var pickingWeek = false

    private var selectedWeek: Binding<Int> {
        Binding(get: { synced.settings.calendar.component(.weekOfYear, from: date) },
                set: { week in
                    let calendar = synced.settings.calendar
                    let year = calendar.component(.yearForWeekOfYear, from: date)
                    let weekday = calendar.component(.weekday, from: date)
                    var components = DateComponents()
                    components.yearForWeekOfYear = year
                    components.weekOfYear = week
                    components.weekday = weekday
                    if let chosen = calendar.date(from: components),
                       calendar.component(.weekOfYear, from: chosen) == week {
                        date = chosen
                    }
                })
    }

    private var numberOfWeeks: Int {
        let calendar = synced.settings.calendar
        let year = calendar.component(.yearForWeekOfYear, from: date)
        var components = DateComponents()
        components.yearForWeekOfYear = year
        components.weekOfYear = 1
        components.weekday = calendar.firstWeekday
        guard let first = calendar.date(from: components),
              let range = calendar.range(of: .weekOfYear, in: .yearForWeekOfYear, for: first) else { return 52 }
        return range.count
    }

    var body: some View {
        NavigationStack {
            #if os(macOS)
            macDateContent
                .navigationTitle(Text("Go to Date"))
                .toolbar {
                    ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                    ToolbarItem(placement: .confirmationAction) {
                        Button { confirm() } label: {
                            Image(systemName: "checkmark.circle.fill")
                                .font(.title2)
                                .foregroundStyle(Color.accentColor)
                        }
                        .accessibilityLabel(Text("Go"))
                    }
                }
            #else
            Form {
                Section {
                    HStack {
                        Text("Date")
                        Spacer()
                        Text(date.formatted(.dateTime.weekday(.wide).day().month(.wide).year()))
                            .foregroundStyle(.secondary)
                    }
                    if pickingWeek {
                        Picker("Week", selection: selectedWeek) {
                            ForEach(1...numberOfWeeks, id: \.self) { week in
                                Text("Week \(week)").tag(week)
                            }
                        }
                        .pickerStyle(.wheel)
                        .labelsHidden()
                        .frame(maxWidth: .infinity)
                        .accessibilityLabel(Text("Week"))
                    } else {
                        DatePicker("Date", selection: $date, displayedComponents: .date)
                            .datePickerStyle(.wheel)
                            .labelsHidden()
                            .frame(maxWidth: .infinity)
                    }
                    Button {
                        withAnimation { pickingWeek.toggle() }
                    } label: {
                        HStack {
                            Text("Week")
                            Spacer()
                            Text("\(synced.settings.calendar.weekNumber(date))")
                            Image(systemName: pickingWeek ? "checkmark.circle.fill" : "chevron.up.chevron.down")
                                .font(.footnote)
                        }
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityHint(Text("Select a week number"))
                    Button("Today") { date = Date() }
                        .frame(maxWidth: .infinity)
                }
            }
            .navigationTitle(Text("Go to Date"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button { confirm() } label: {
                        Image(systemName: "checkmark.circle.fill")
                            .font(.title2)
                            .foregroundStyle(Color.accentColor)
                    }
                    .accessibilityLabel(Text("Go"))
                }
            }
            #endif
        }
        .onAppear { date = state.date }
        #if os(macOS)
        .frame(minWidth: 690, idealWidth: 850, minHeight: 300, idealHeight: 335)
        #endif
    }

    private func confirm() {
        withAnimation { state.date = date }
        dismiss()
    }

    #if os(macOS)
    private var macDateContent: some View {
        VStack(spacing: 0) {
            HStack {
                Button("Cancel") { dismiss() }
                    .buttonStyle(.bordered)
                Spacer()
                Text("Go to Date").font(.headline)
                Spacer()
                Button { confirm() } label: {
                    Image(systemName: "checkmark")
                        .font(.headline)
                        .frame(width: 24, height: 24)
                }
                .buttonStyle(.borderedProminent)
                .accessibilityLabel(Text("Go"))
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 10)

            VStack(spacing: 0) {
                HStack {
                    Text("Date")
                        .foregroundStyle(.secondary)
                    Spacer()
                    Text(date.formatted(.dateTime.weekday(.wide).day().month(.wide).year()))
                        .foregroundStyle(.secondary)
                }
                .font(.caption)
                .padding(.horizontal, 14)
                .padding(.top, 10)
                Divider().padding(.horizontal, 14).padding(.top, 8)
                HStack(alignment: .center, spacing: 4) {
                    macWheel(.day)
                    macWheel(.month)
                    macWheel(.year)
                }
                .padding(.horizontal, 12)
                .padding(.vertical, 12)
                Divider().padding(.horizontal, 14)
                HStack {
                    Text("Week")
                        .foregroundStyle(.secondary)
                    Spacer()
                    Button {
                        pickingWeek.toggle()
                    } label: {
                        Text("\(synced.settings.calendar.weekNumber(date))")
                        Image(systemName: "chevron.up.chevron.down")
                    }
                    .buttonStyle(.plain)
                }
                .font(.caption)
                .padding(14)
                if pickingWeek {
                    Picker("Week", selection: selectedWeek) {
                        ForEach(1...numberOfWeeks, id: \.self) { week in
                            Text("Week \(week)").tag(week)
                        }
                    }
                    .pickerStyle(.menu)
                    .padding(.horizontal, 14)
                    .padding(.bottom, 10)
                }
            }
            .background(.quaternary.opacity(0.28), in: RoundedRectangle(cornerRadius: 13))
            .padding(.horizontal, 12)
            .padding(.top, 10)

            Button("Today") { date = Date() }
                .buttonStyle(.bordered)
                .padding(.top, 10)
            Spacer(minLength: 8)
        }
    }

    private enum WheelPart { case day, month, year }

    private func macWheel(_ part: WheelPart) -> some View {
        VStack(spacing: 0) {
            ForEach(-2...2, id: \.self) { offset in
                Button {
                    if offset != 0 { shift(part, by: offset) }
                } label: {
                    Text(wheelText(part, offset: offset))
                        .font(.system(size: offset == 0 ? 16 : 13, weight: offset == 0 ? .semibold : .regular))
                        .foregroundStyle(offset == 0 ? Color.primary : Color.secondary.opacity(0.58))
                        .lineLimit(1)
                        .frame(maxWidth: .infinity, minHeight: 25)
                        .background(offset == 0 ? Color.primary.opacity(0.10) : Color.clear,
                                    in: RoundedRectangle(cornerRadius: 7))
                }
                .buttonStyle(.plain)
                .disabled(offset == 0)
            }
        }
        .frame(maxWidth: .infinity)
        .accessibilityElement(children: .contain)
    }

    private func shift(_ part: WheelPart, by offset: Int) {
        let component: Calendar.Component
        switch part {
        case .day: component = .day
        case .month: component = .month
        case .year: component = .year
        }
        date = Calendar.current.date(byAdding: component, value: offset, to: date) ?? date
    }

    private func wheelText(_ part: WheelPart, offset: Int) -> String {
        let component: Calendar.Component
        switch part {
        case .day: component = .day
        case .month: component = .month
        case .year: component = .year
        }
        let value = Calendar.current.date(byAdding: component, value: offset, to: date) ?? date
        switch part {
        case .day: return value.formatted(.dateTime.day())
        case .month: return value.formatted(.dateTime.month(.wide))
        case .year: return value.formatted(.dateTime.year())
        }
    }
    #endif
}
