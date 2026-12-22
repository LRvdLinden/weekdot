import SwiftUI
import EventKit
import PhotosUI
import QuickLook
import UniformTypeIdentifiers
#if os(iOS)
import EventKitUI
import VisionKit
#endif

// MARK: - Weekdot's own attachments in the event screen

/// "Attachments" section: files kept with this event in Weekdot (ticket, PDF, photo, scan). Tap opens Quick Look.
struct AttachmentsSection: View {
    let item: EventItem

    @EnvironmentObject private var store: CalendarStore
    @EnvironmentObject private var state: AppState

    @State private var list: [WDAttachment] = []
    @State private var preview: URL?
    @State private var showFiles = false
    @State private var showPhotos = false
    @State private var photoItems: [PhotosPickerItem] = []
    @State private var showCamera = false
    @State private var showScanner = false
    @State private var askDelete: WDAttachment?

    private var key: String { item.styleKey }

    var body: some View {
        Section {
            ForEach(list, id: \.uid) { a in
                Button { open(a) } label: {
                    HStack(spacing: 12) {
                        Image(systemName: Attachments.symbol(for: a.type))
                            .font(.title3).foregroundStyle(.tint).frame(width: 28)
                        VStack(alignment: .leading, spacing: 2) {
                            Text(a.name).lineLimit(1).truncationMode(.middle).foregroundStyle(.primary)
                            Text(Attachments.sizeText(a.size)).font(.caption).foregroundStyle(.secondary)
                        }
                        Spacer(minLength: 0)
                    }
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .contextMenu {
                    Button { open(a) } label: { Label("Open", systemImage: "eye") }
                    if let url = store.local.fileURL(for: a) {
                        ShareLink(item: url) { Label("Share", systemImage: "square.and.arrow.up") }
                    }
                    Button(role: .destructive) { askDelete = a } label: { Label("Delete Attachment", systemImage: "trash") }
                }
                #if os(iOS)
                .swipeActions {
                    Button(role: .destructive) { askDelete = a } label: { Label("Delete", systemImage: "trash") }
                }
                #endif
            }
            Menu {
                Button { showFiles = true } label: { Label("Choose File", systemImage: "folder") }
                Button { showPhotos = true } label: { Label("Choose Photo", systemImage: "photo.on.rectangle") }
                #if os(iOS)
                if UIImagePickerController.isSourceTypeAvailable(.camera) {
                    Button { showCamera = true } label: { Label("Take Photo", systemImage: "camera") }
                }
                if VNDocumentCameraViewController.isSupported {
                    Button { showScanner = true } label: { Label("Scan Document", systemImage: "doc.viewfinder") }
                }
                #endif
            } label: {
                Label("Add Attachment", systemImage: "paperclip")
            }
        } header: {
            Text("Attachments")
        } footer: {
            Text("Attachments stay in Weekdot and sync through iCloud. They do not appear in other calendar apps.")
        }
        .onAppear(perform: reload)
        .onReceive(store.local.$attachmentsRevision) { _ in reload() }
        .quickLookPreview($preview)
        .fileImporter(isPresented: $showFiles, allowedContentTypes: [.item], allowsMultipleSelection: true) { result in
            guard case .success(let urls) = result else { return }
            Task { await importFiles(urls) }
        }
        .photosPicker(isPresented: $showPhotos, selection: $photoItems, maxSelectionCount: 10,
                      matching: .any(of: [.images, .screenshots]))
        .onChange(of: photoItems) { _, picked in
            guard !picked.isEmpty else { return }
            photoItems = []
            Task { await importPhotos(picked) }
        }
        #if os(iOS)
        .fullScreenCover(isPresented: $showCamera) {
            CameraPicker { image in
                showCamera = false
                if let data = image?.jpegData(compressionQuality: 0.85) {
                    add(name: Self.stampedName(String(localized: "Photo")), type: .jpeg, data: data)
                }
            }
            .ignoresSafeArea()
        }
        .fullScreenCover(isPresented: $showScanner) {
            DocumentScanner { pdf in
                showScanner = false
                if let pdf { add(name: Self.stampedName(String(localized: "Scan")), type: .pdf, data: pdf) }
            }
            .ignoresSafeArea()
        }
        #endif
        .confirmationDialog("Delete Attachment", isPresented: Binding(get: { askDelete != nil }, set: { if !$0 { askDelete = nil } }),
                            titleVisibility: .visible, presenting: askDelete) { a in
            Button("Delete", role: .destructive) { store.local.deleteAttachment(a); askDelete = nil }
            Button("Cancel", role: .cancel) { askDelete = nil }
        } message: { a in
            Text(a.name)
        }
    }

    private func reload() {
        list = item.isReminder ? [] : store.local.attachments(for: key)
    }

    private func open(_ a: WDAttachment) {
        preview = store.local.fileURL(for: a)
    }

    private func add(name: String, type: UTType?, data: Data) {
        guard data.count <= Attachments.maxBytes else {
            state.showToast(String(localized: "This file is too large (max. \(Attachments.sizeText(Attachments.maxBytes)))."))
            return
        }
        if !store.local.addAttachment(eventKey: key, name: name, type: type, data: data) {
            state.showToast(String(localized: "Could not add the attachment."))
        }
    }

    private func importFiles(_ urls: [URL]) async {
        for url in urls {
            let loaded: (Data, UTType?)? = await Task.detached {
                let scoped = url.startAccessingSecurityScopedResource()
                defer { if scoped { url.stopAccessingSecurityScopedResource() } }
                guard let data = try? Data(contentsOf: url) else { return nil }
                let type = (try? url.resourceValues(forKeys: [.contentTypeKey]))?.contentType
                    ?? UTType(filenameExtension: url.pathExtension)
                return (data, type)
            }.value
            if let (data, type) = loaded {
                add(name: url.lastPathComponent, type: type, data: data)
            } else {
                state.showToast(String(localized: "Could not add the attachment."))
            }
        }
    }

    private func importPhotos(_ items: [PhotosPickerItem]) async {
        for p in items {
            let type = p.supportedContentTypes.first(where: { $0.conforms(to: .image) }) ?? .jpeg
            if let data = try? await p.loadTransferable(type: Data.self) {
                add(name: Self.stampedName(String(localized: "Photo")), type: type, data: data)
            } else {
                state.showToast(String(localized: "Could not add the attachment."))
            }
        }
    }

    /// "Photo 2026-12-22 13.30"
    static func stampedName(_ base: String) -> String {
        let f = DateFormatter()
        f.locale = Locale(identifier: "en_US_POSIX")
        f.dateFormat = "yyyy-MM-dd HH.mm.ss"
        return base + " " + f.string(from: Date())
    }
}

// MARK: - Attachments of the event in Apple Calendar

/// Opens Apple's own event screen, which shows (and lets you add) the attachments Apple Calendar keeps with the
/// event. EventKit does not give these to other apps, so Weekdot cannot show them itself.
struct CalendarAttachmentsRow: View {
    let event: EKEvent
    var onClose: () -> Void = {}

    @State private var showSystem = false

    static func isAvailable(for event: EKEvent?) -> Bool {
        guard let cal = event?.calendar else { return false }
        return cal.type != .subscription && cal.type != .birthday
    }

    var body: some View {
        Button {
            #if os(iOS)
            showSystem = true
            #else
            openInCalendar()
            #endif
        } label: {
            Label("Attachments in Calendar", systemImage: "paperclip")
        }
        #if os(iOS)
        .sheet(isPresented: $showSystem, onDismiss: onClose) {
            SystemEventView(event: event) { showSystem = false }
                .ignoresSafeArea()
        }
        #endif
    }

    #if os(macOS)
    private func openInCalendar() {
        let id = event.calendarItemIdentifier
        let encoded = id.addingPercentEncoding(withAllowedCharacters: .urlPathAllowed) ?? id
        if let url = URL(string: "ical://ekevent/\(encoded)?method=show&options=more") {
            NSWorkspace.shared.open(url)
        }
    }
    #endif
}

#if os(iOS)
/// Apple's event screen (EventKitUI). It runs outside Weekdot with full access, so it shows the attachments.
struct SystemEventView: UIViewControllerRepresentable {
    let event: EKEvent
    let onDone: () -> Void

    func makeUIViewController(context: Context) -> UINavigationController {
        let vc = EKEventViewController()
        vc.event = event
        vc.allowsEditing = true
        vc.allowsCalendarPreview = false
        vc.delegate = context.coordinator
        vc.navigationItem.leftBarButtonItem = UIBarButtonItem(systemItem: .done, primaryAction: UIAction { _ in onDone() })
        return UINavigationController(rootViewController: vc)
    }

    func updateUIViewController(_ controller: UINavigationController, context: Context) {}

    func makeCoordinator() -> Coordinator { Coordinator(onDone: onDone) }

    final class Coordinator: NSObject, EKEventViewDelegate {
        let onDone: () -> Void
        init(onDone: @escaping () -> Void) { self.onDone = onDone }
        func eventViewController(_ controller: EKEventViewController, didCompleteWith action: EKEventViewAction) {
            onDone()
        }
    }
}

/// Camera for a photo attachment.
struct CameraPicker: UIViewControllerRepresentable {
    let onFinish: (UIImage?) -> Void

    func makeUIViewController(context: Context) -> UIImagePickerController {
        let p = UIImagePickerController()
        p.sourceType = .camera
        p.delegate = context.coordinator
        return p
    }

    func updateUIViewController(_ controller: UIImagePickerController, context: Context) {}

    func makeCoordinator() -> Coordinator { Coordinator(onFinish: onFinish) }

    final class Coordinator: NSObject, UIImagePickerControllerDelegate, UINavigationControllerDelegate {
        let onFinish: (UIImage?) -> Void
        init(onFinish: @escaping (UIImage?) -> Void) { self.onFinish = onFinish }
        func imagePickerController(_ picker: UIImagePickerController,
                                   didFinishPickingMediaWithInfo info: [UIImagePickerController.InfoKey: Any]) {
            onFinish(info[.originalImage] as? UIImage)
        }
        func imagePickerControllerDidCancel(_ picker: UIImagePickerController) { onFinish(nil) }
    }
}

/// Document scanner; the pages become one PDF.
struct DocumentScanner: UIViewControllerRepresentable {
    let onFinish: (Data?) -> Void

    func makeUIViewController(context: Context) -> VNDocumentCameraViewController {
        let vc = VNDocumentCameraViewController()
        vc.delegate = context.coordinator
        return vc
    }

    func updateUIViewController(_ controller: VNDocumentCameraViewController, context: Context) {}

    func makeCoordinator() -> Coordinator { Coordinator(onFinish: onFinish) }

    final class Coordinator: NSObject, VNDocumentCameraViewControllerDelegate {
        let onFinish: (Data?) -> Void
        init(onFinish: @escaping (Data?) -> Void) { self.onFinish = onFinish }

        func documentCameraViewController(_ controller: VNDocumentCameraViewController,
                                          didFinishWith scan: VNDocumentCameraScan) {
            let pages = (0..<scan.pageCount).map { scan.imageOfPage(at: $0) }
            onFinish(Self.pdf(from: pages))
        }
        func documentCameraViewControllerDidCancel(_ controller: VNDocumentCameraViewController) { onFinish(nil) }
        func documentCameraViewController(_ controller: VNDocumentCameraViewController, didFailWithError error: Error) {
            onFinish(nil)
        }

        /// Pages fitted to an A4 width (595 pt), keeping their own proportions.
        static func pdf(from images: [UIImage]) -> Data? {
            guard let first = images.first else { return nil }
            func size(_ img: UIImage) -> CGSize {
                let w: CGFloat = 595
                return CGSize(width: w, height: max(1, img.size.height * w / max(img.size.width, 1)))
            }
            let renderer = UIGraphicsPDFRenderer(bounds: CGRect(origin: .zero, size: size(first)))
            return renderer.pdfData { ctx in
                for img in images {
                    let r = CGRect(origin: .zero, size: size(img))
                    ctx.beginPage(withBounds: r, pageInfo: [:])
                    img.draw(in: r)
                }
            }
        }
    }
}
#endif

// MARK: - Settings: storage and clean-up

/// Settings > Attachments: how much is stored, and removing the files of events that no longer exist.
struct AttachmentsStorageView: View {
    @EnvironmentObject private var store: CalendarStore
    @EnvironmentObject private var state: AppState

    @State private var count = 0
    @State private var bytes = 0
    @State private var orphans: [WDAttachment] = []
    @State private var askClean = false

    var body: some View {
        List {
            Section {
                LabeledContent("Files", value: "\(count)")
                LabeledContent("Storage", value: Attachments.sizeText(bytes))
            } footer: {
                Text("Attachments stay in Weekdot and sync through iCloud. They do not appear in other calendar apps.")
            }
            Section {
                Button(role: .destructive) { askClean = true } label: {
                    LabeledContent {
                        Text(orphans.isEmpty ? "" : Attachments.sizeText(orphans.reduce(0) { $0 + $1.size }))
                    } label: {
                        Label("Remove Attachments of Deleted Events", systemImage: "trash")
                    }
                }
                .disabled(orphans.isEmpty)
            } footer: {
                Text(store.hasAccess
                     ? "Files of events that were deleted stay until you remove them here."
                     : "Turn on access to Apple Calendar to find attachments of deleted Calendar events.")
            }
        }
        .navigationTitle(Text("Attachments"))
        .onAppear(perform: reload)
        .onReceive(store.local.$attachmentsRevision) { _ in reload() }
        .confirmationDialog("Remove Attachments of Deleted Events", isPresented: $askClean, titleVisibility: .visible) {
            Button("Remove", role: .destructive) {
                store.local.deleteAttachments(orphans)
                state.showToast(String(localized: "Attachments removed"))
            }
            Button("Cancel", role: .cancel) {}
        }
    }

    private func reload() {
        let all = store.local.allAttachments()
        count = all.count
        bytes = all.reduce(0) { $0 + $1.size }
        orphans = store.orphanAttachments(all)
    }
}

extension CalendarStore {
    /// Attachments whose event no longer exists. Calendar events are only checked with full access; without it
    /// they are kept, so nothing is removed by mistake.
    func orphanAttachments(_ all: [WDAttachment]) -> [WDAttachment] {
        var exists: [String: Bool] = [:]
        func alive(_ key: String) -> Bool {
            if let known = exists[key] { return known }
            let result: Bool
            if LocalStore.isLocalID(key) {
                result = local.event(uid: String(key.dropFirst(LocalStore.prefix.count))) != nil
            } else if hasAccess {
                result = !eventStore.calendarItems(withExternalIdentifier: key).isEmpty
                    || eventStore.event(withIdentifier: key) != nil
                    || eventStore.calendarItem(withIdentifier: key) != nil
            } else {
                result = true
            }
            exists[key] = result
            return result
        }
        return all.filter { !alive($0.eventKey) }
    }
}
