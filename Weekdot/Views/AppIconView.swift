import SwiftUI

/// Settings > Display > App Icon (1.1.4): choose the app icon and a week / day number badge on it.
struct AppIconView: View {
    @EnvironmentObject private var state: AppState
    @EnvironmentObject private var store: CalendarStore

    @State private var current = AppIconChoice.all[0]
    @AppStorage(IconBadge.key) private var badge: IconBadgeMode = .off
    @State private var badgeDenied = false

    private let columns = [GridItem(.adaptive(minimum: 72), spacing: 12)]

    var body: some View {
        Form {
            if AppIconChoice.isSupported {
                Section {
                    LazyVGrid(columns: columns, spacing: 16) {
                        ForEach(AppIconChoice.all) { c in
                            Button { pick(c) } label: { tile(c) }
                                .buttonStyle(.plain)
                                .accessibilityAddTraits(c == current ? [.isSelected] : [])
                        }
                    }
                    .padding(.vertical, 8)
                } footer: {
                    #if os(macOS)
                    Text("The Dock shows the chosen icon while Weekdot is open.")
                    #else
                    Text("iOS confirms the change with a short message.")
                    #endif
                }
            }
            Section {
                Picker("Badge on App Icon", selection: $badge) {
                    ForEach(IconBadgeMode.allCases) { m in Text(m.title).tag(m) }
                }
                #if os(iOS)
                .pickerStyle(.inline)
                #endif
            } header: {
                Text("Badge on App Icon")
            } footer: {
                if badgeDenied {
                    Text("Allow badges for Weekdot in Settings › Notifications to see the number on the icon.")
                } else {
                    Text("Shows the week number or the day of the month on the app icon. It changes by itself at midnight or when a new week starts.")
                }
            }
        }
        .formStyle(.grouped)
        .navigationTitle(Text("App Icon"))
        .onAppear { current = AppIconChoice.current }
        .onChange(of: badge) { _, new in
            Task {
                badgeDenied = new != .off ? !(await IconBadge.requestPermission()) : false
                await NotificationScheduler.reschedule(store: store)
            }
        }
    }

    private func tile(_ c: AppIconChoice) -> some View {
        let selected = c == current
        return VStack(spacing: 6) {
            Image("IconPreview-" + c.id)
                .resizable()
                .frame(width: 60, height: 60)
                .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 14, style: .continuous)
                        .strokeBorder(selected ? Color.accentColor : Color.primary.opacity(0.12), lineWidth: selected ? 3 : 0.5)
                )
            Text(c.title)
                .font(.caption)
                .foregroundStyle(selected ? Color.accentColor : .secondary)
        }
        .frame(maxWidth: .infinity)
        .contentShape(Rectangle())
    }

    private func pick(_ c: AppIconChoice) {
        guard c != current else { return }
        Task {
            if await AppIconChoice.choose(c) {
                current = c
            } else {
                state.showToast(String(localized: "Could not change the app icon."))
            }
        }
    }
}
