import SwiftUI
import EventKit

struct MainView: View {
    @EnvironmentObject private var synced: SyncedStore
    @EnvironmentObject private var store: CalendarStore
    @EnvironmentObject private var state: AppState
    @EnvironmentObject private var weather: WeatherService
    #if os(iOS)
    @Environment(\.horizontalSizeClass) private var horizontalSizeClass
    #endif


    private var settings: AppSettings { synced.settings }
    private var cal: Calendar { settings.calendar }

    var body: some View {
        calendarScreen
        .sheet(item: $state.editor) { req in
            EventEditorView(request: req)
                .environmentObject(synced).environmentObject(store).environmentObject(state)
        }
        .sheet(item: $state.detail) { item in
            EventDetailView(item: item)
                .environmentObject(synced).environmentObject(store).environmentObject(state)
        }
        .sheet(item: $state.sheet) { sheet in
            Group {
                switch sheet {
                case .calendars: CalendarsView()
                case .search: SearchView()
                case .settings: SettingsView()
                case .templates: NavigationStack { TemplatesView() }
                case .rules: NavigationStack { RulesView() }
                case .quickAdd: QuickAddView().presentationDetents([.medium])
                case .goToDate: GoToDateView().presentationDetents([.medium, .large])
                case .print: PrintView()
                case .insights: InsightsView()
                }
            }
            .environmentObject(synced).environmentObject(store).environmentObject(state).environmentObject(weather)
        }
        .confirmationDialog("This is a repeating event.", isPresented: pendingBinding, titleVisibility: .visible,
                            presenting: state.pendingChange) { change in
            Button("This Event Only") { apply(change, span: .thisEvent) }
            Button("All Future Events") { apply(change, span: .futureEvents) }
            Button("Cancel", role: .cancel) { store.invalidate() }
        }
        .onChange(of: state.pendingStep) { _, v in
            guard v != 0 else { return }
            state.step(v, settings: settings)
            state.pendingStep = 0
        }
        .onChange(of: settings) { _, _ in store.invalidate() }
        .task(id: weatherKey) { await weather.refreshIfNeeded(settings: settings) }
        .task(id: store.revision) {
            try? await Task.sleep(nanoseconds: 1_500_000_000)
            guard !Task.isCancelled else { return }
            await NotificationScheduler.reschedule(store: store)
            #if os(iOS)
            await LiveActivityManager.update(store: store)
            #endif
            HomeyService.shared.syncSoon(store: store)
        }
        .alert("Something went wrong", isPresented: errorBinding) {
            Button("OK", role: .cancel) { store.lastError = nil }
        } message: {
            Text(store.lastError ?? "")
        }
        .reviewPrompt()
    }

    private var calendarScreen: some View {
        GeometryReader { geo in
            NavigationStack {
                #if os(iOS)
                if DuoLayout.useSideRail(size: geo.size) {
                    railScreen
                } else {
                    standardScreen
                }
                #else
                standardScreen
                #endif
            }
        }
    }

    /// 1.1.5: "Today" capsule next to the title, only when the period on screen doesn't contain today.
    @ViewBuilder private var todayButton: some View {
        if !state.showsToday(settings: settings) {
            Button { state.goToday() } label: {
                Text("Today")
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(Color.accentColor)
                    .padding(.horizontal, 9).padding(.vertical, 3)
                    .overlay(Capsule().strokeBorder(Color.accentColor, lineWidth: 1))
                    .contentShape(Capsule())
            }
            .buttonStyle(.plain)
            .transition(.opacity.combined(with: .scale(scale: 0.9)))
        }
    }

    private var titleButton: some View {
                    Button { state.sheet = .goToDate } label: {
                        HStack(spacing: 6) {
                            Text(periodTitle)
                                .font(.headline.weight(.semibold))
                                .lineLimit(1)
                                #if os(macOS)
                                .fixedSize(horizontal: true, vertical: false)
                                #else
                                .minimumScaleFactor(0.65)
                                #endif
                            Image(systemName: "chevron.down")
                                .font(.caption.weight(.bold))
                                .foregroundStyle(Color.accentColor)
                        }
                        #if os(macOS)
                        // Give the full month/year label breathing room without reducing its font.
                        .padding(.horizontal, 20)
                        .frame(minWidth: 390, minHeight: 24)
                        #endif
                    }
                    .buttonStyle(.plain)
                    .accessibilityHint(Text("Go to Date"))
                    .contextMenu {
                        Button("Previous") { state.step(-1, settings: settings) }
                        Button("Today") { state.goToday() }
                        Button("Next") { state.step(1, settings: settings) }
                    }
    }

    private var standardScreen: some View {
            calendarSurface
            .toolbar {
                ToolbarItem(placement: .principal) {
                    HStack(spacing: 8) {
                        titleButton
                        todayButton
                    }
                    .animation(.snappy, value: state.showsToday(settings: settings))
                }
                ToolbarItem(placement: .navigation) {
                    Button { state.sheet = .calendars } label: {
                        Label("Calendars", systemImage: "calendar.badge.checkmark")
                    }
                }
                ToolbarItem(placement: .primaryAction) {
                    Button { state.sheet = .settings } label: {
                        Label("Settings", systemImage: "gearshape")
                    }
                }
            }
            #if os(iOS)
            .navigationBarTitleDisplayMode(.inline)
            #endif
    }

    #if os(iOS)
    /// 1.1.5: iPhone Duo opened (wide and low): a low title row and the actions in a slim rail on the right,
    /// so almost as much of the calendar shows as on a regular iPhone.
    private var railScreen: some View {
        HStack(spacing: 0) {
            VStack(spacing: 0) {
                HStack(spacing: 8) {
                    titleButton
                    todayButton
                    Spacer(minLength: 0)
                }
                .padding(.horizontal, 12)
                .frame(height: 30)
                .animation(.snappy, value: state.showsToday(settings: settings))
                calendarBody
            }
            sideRail
        }
        .toolbar(.hidden, for: .navigationBar)
    }

    private var sideRail: some View {
        VStack(spacing: 2) {
            Button { state.sheet = .settings } label: { railLabel("Settings", symbol: "gearshape") }
            Button { state.sheet = .calendars } label: { railLabel("Calendars", symbol: "calendar.badge.checkmark") }
            Spacer(minLength: 4)
            navigationButtons(rail: true)
            Spacer(minLength: 4)
        }
        .buttonStyle(.plain)
        .padding(.vertical, 8)
        .frame(width: 52)
        .background(.ultraThinMaterial)
        .overlay(alignment: .leading) { Rectangle().fill(Color.primary.opacity(0.1)).frame(width: 0.5) }
    }

    private func railLabel(_ title: LocalizedStringKey, symbol: String) -> some View {
        Image(systemName: symbol)
            .font(.system(size: 20))
            .foregroundStyle(Color.primary)
            .frame(width: 44, height: 40)
            .contentShape(Rectangle())
            .accessibilityLabel(Text(title))
    }
    #endif

    private var calendarSurface: some View {
        calendarBody.safeAreaInset(edge: .bottom, spacing: 0) { bottomNavigation }
    }

    private var calendarBody: some View {
        VStack(spacing: 0) {
            content
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .simultaneousGesture(swipeGesture)
        }
        .overlay(alignment: .bottom) { bottomOverlay }
    }

    // MARK: Header

    private var periodTitle: String {
        switch state.mode {
        case .week, .weeks:
            return String(localized: "Week \(cal.weekNumber(state.weekStart(settings: settings)))")
                + ", " + Fmt.monthYear(state.date)
        default: return title
        }
    }

    private var title: String {
        switch state.mode {
        case .year: return state.date.formatted(.dateTime.year())
        case .quarter:
            let r = state.quarterRange(settings: settings)
            if settings.quarterFromThisWeek {
                return dateRangeTitle(start: r.start, count: 7 * 13)
            }
            let q = (cal.component(.month, from: r.start) - 1) / 3 + 1
            return String(localized: "Quarter \(q)") + " " + r.start.formatted(.dateTime.year())
        case .day: return state.date.formatted(.dateTime.day().month(.wide).year())
        case .days:
            return dateRangeTitle(start: state.date, count: settings.clampedMultiDayCount)
        case .week:
            let start = state.weekStart(settings: settings)
            let end = cal.addingDays(6, to: start)
            if cal.isDate(start, equalTo: end, toGranularity: .month) { return Fmt.monthYear(start) }
            return start.formatted(.dateTime.month(.abbreviated)) + " – " + end.formatted(.dateTime.month(.abbreviated).year())
        case .weeks:
            return dateRangeTitle(start: state.weekStart(settings: settings), count: 7 * settings.clampedMultiWeekCount)
        default: return Fmt.monthYear(state.date)
        }
    }

    private func dateRangeTitle(start: Date, count: Int) -> String {
        let end = cal.addingDays(count - 1, to: start)
        let first = start.formatted(.dateTime.day().month(.abbreviated))
        let last = end.formatted(.dateTime.day().month(.abbreviated).year())
        return "\(first) – \(last)"
    }

    private var subtitle: String? {
        switch state.mode {
        case .day:
            return state.date.formatted(.dateTime.weekday(.wide)) + " · " + String(localized: "Week \(cal.weekNumber(state.date))")
        case .week, .weeks:
            return String(localized: "Week \(cal.weekNumber(state.weekStart(settings: settings)))")
        case .days:
            return String(localized: "\(settings.clampedMultiDayCount) days")
        default:
            return nil
        }
    }

    // MARK: Content

    @ViewBuilder private var content: some View {
        switch state.mode {
        case .day:
            TimeGridView(days: [cal.startOfDay(for: state.date)])
        case .days:
            TimeGridView(days: cal.days(from: cal.startOfDay(for: state.date), count: settings.clampedMultiDayCount))
        case .week:
            let days = cal.days(from: state.weekStart(settings: settings), count: 7)
            if settings.weekLayout == .grid {
                WeekGridView(days: days)
            } else {
                TimeGridView(days: days)
            }
        case .weeks:
            CompactCalendarView(anchor: state.date, weekCount: settings.clampedMultiWeekCount)
        case .month:
            MonthView(month: state.date)
        case .monthList:
            MonthListView()
        case .quarter:
            QuarterView()
        case .year:
            YearView(year: state.date)
        case .list:
            AgendaListView(from: state.date)
        }
    }

    private var swipeGesture: some Gesture {
        DragGesture(minimumDistance: 40)
            .onEnded { v in
                guard !state.isDraggingEvent else { return }
                let dx = v.translation.width, dy = v.translation.height
                guard abs(dx) > 90, abs(dx) > abs(dy) * 2 else { return }
                state.step(dx < 0 ? 1 : -1, settings: settings)
            }
    }

    @ViewBuilder private var bottomOverlay: some View {
        VStack(spacing: 8) {
            if let clip = state.clipboard {
                HStack(spacing: 10) {
                    Image(systemName: "doc.on.clipboard")
                    Text("Tap a time or day to paste “\(clip.title)”")
                        .font(.subheadline)
                        .lineLimit(2)
                    Spacer(minLength: 0)
                    Button("Done") { state.clipboard = nil }
                        .font(.subheadline.weight(.semibold))
                }
                .padding(.horizontal, 16).padding(.vertical, 12)
                .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                .padding(.horizontal, 16)
                .transition(.move(edge: .bottom).combined(with: .opacity))
            }
            if let undo = state.undo {
                HStack(spacing: 12) {
                    Text(undo.text).font(.subheadline.weight(.medium))
                    Button("Undo") {
                        undo.perform()
                        state.undo = nil
                    }
                    .font(.subheadline.weight(.bold))
                }
                .padding(.horizontal, 16).padding(.vertical, 10)
                .background(.regularMaterial, in: Capsule())
                .transition(.move(edge: .bottom).combined(with: .opacity))
            }
            if let toast = state.toast {
                Text(toast)
                    .font(.subheadline.weight(.medium))
                    .padding(.horizontal, 16).padding(.vertical, 10)
                    .background(.regularMaterial, in: Capsule())
                    .transition(.opacity)
            }
        }
        .padding(.bottom, 12)
        .animation(.snappy, value: state.clipboard?.id)
        .animation(.snappy, value: state.toast)
        .animation(.snappy, value: state.undo?.id)
    }

    // MARK: Bottom navigation for the main calendar actions.

    private var bottomNavigation: some View {
        HStack {
            Spacer(minLength: 0)
            floatingNavigation
            Spacer(minLength: 0)
        }
        .padding(.horizontal, 12)
        #if os(macOS)
        .padding(.bottom, 18)
        .offset(y: 0)
        #else
        .padding(.bottom, 0)
        .offset(y: 8)
        #endif
    }

    /// A centred, floating glass capsule rather than a full-width attached bar.
    @ViewBuilder private var floatingNavigation: some View {
        if #available(iOS 26.0, macOS 26.0, *) {
            navigationActions
                .glassEffect()
                .shadow(color: .black.opacity(0.12), radius: 12, y: 5)
        } else {
            navigationActions
                .background(.ultraThinMaterial, in: Capsule())
                .overlay(Capsule().strokeBorder(Color.primary.opacity(0.12), lineWidth: 0.7))
                .shadow(color: .black.opacity(0.12), radius: 12, y: 5)
        }
    }

    private var navigationActions: some View {
        HStack(spacing: 4) { navigationButtons(rail: false) }
        .buttonStyle(.plain)
        .padding(.horizontal, 8)
        .padding(.vertical, 3)
    }

    /// The Views, Add and Search buttons; in a row at the bottom, or stacked in the iPhone Duo rail.
    @ViewBuilder private func navigationButtons(rail: Bool) -> some View {
            Menu {
                viewModeButtons
                Divider()
                Button { state.sheet = .insights } label: {
                    Label("Insights", systemImage: "chart.bar.xaxis")
                }
                Button { state.sheet = .print } label: {
                    Label("Print or Save as PDF…", systemImage: "printer")
                }
            } label: {
                navigationLabel("Views", symbol: "rectangle.3.group", compact: rail)
                    .foregroundStyle(Color.accentColor)
            }
            Menu {
                Button {
                    state.editor = EditorRequest(start: state.suggestedStart(settings: settings))
                } label: { Label("New Event", systemImage: "plus") }
                Button { state.sheet = .quickAdd } label: { Label("Quick Add", systemImage: "text.badge.plus") }
                if !synced.templates.isEmpty {
                    Section("Templates") {
                        ForEach(synced.templates) { t in
                            Button {
                                state.editor = EditorRequest(start: nil, template: t)
                            } label: {
                                Text(((t.emoji ?? "").isEmpty ? "" : (t.emoji ?? "") + " ") + t.name)
                            }
                        }
                    }
                }
                Button { state.sheet = .templates } label: {
                    Label("Manage Templates", systemImage: "square.on.square")
                }
            } label: {
                navigationLabel("Add", symbol: "plus.circle.fill", emphasized: true, compact: rail)
                    .foregroundStyle(Color.accentColor)
            }
            Button { state.sheet = .search } label: {
                navigationLabel("Search", symbol: "magnifyingglass", compact: rail)
                    .foregroundStyle(Color.accentColor)
            }
    }

    private var viewModeButtons: some View {
        ForEach(CalendarViewMode.allCases) { mode in
            Button { withAnimation(.snappy) { state.mode = mode } } label: {
                Label {
                    Text(LocalizedStringKey(mode.titleKey))
                } icon: {
                    Image(systemName: state.mode == mode ? "checkmark.circle.fill" : mode.symbol)
                }
            }
        }
    }

    private func navigationLabel(_ title: LocalizedStringKey, symbol: String, emphasized: Bool = false, compact: Bool = false) -> some View {
        Image(systemName: symbol)
            .font(.system(size: compact ? (emphasized ? 30 : 21) : (emphasized ? 35 : 26), weight: .regular))
            .foregroundStyle(emphasized ? Color.weekdotRed : Color.primary)
            // Compact, label-free controls with consistent touch targets.
            .frame(width: compact ? 44 : (emphasized ? 70 : 64), height: compact ? 46 : 53)
            .contentShape(Rectangle())
            .accessibilityLabel(Text(title))
    }

    // MARK: Helpers

    private var weatherKey: String {
        "\(settings.showWeather)-\(settings.temperatureUnit.rawValue)-\(weather.manualCity)"
    }

    private var pendingBinding: Binding<Bool> {
        Binding(get: { state.pendingChange != nil }, set: { if !$0 { state.pendingChange = nil } })
    }

    private var errorBinding: Binding<Bool> {
        Binding(get: { store.lastError != nil }, set: { if !$0 { store.lastError = nil } })
    }

    private func apply(_ change: PendingChange, span: EKSpan) {
        switch change.kind {
        case .move(let date, let allDay): store.move(change.item, toStart: date, allDay: allDay, span: span)
        case .resize(let end): store.resize(change.item, toEnd: end, span: span)
        case .delete: store.delete(change.item, span: span)
        }
        state.pendingChange = nil
    }
}
