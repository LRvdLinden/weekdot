import Foundation
import SwiftData
import UniformTypeIdentifiers

// MARK: - Weekdot's own attachments (files kept with an event in Weekdot, synced through iCloud/CloudKit)
//
// Apple's EventKit does not give apps the attachments of Calendar events, so Weekdot keeps its own: a ticket,
// a PDF or a screenshot added to an event in Weekdot. They are stored next to Weekdot's own calendars (same
// SwiftData/CloudKit database) under the event's `styleKey`, which stays the same on every device. They are only
// visible in Weekdot; other calendar apps do not see them.

@Model
final class WDAttachment {
    var uid: String = UUID().uuidString
    /// `EventItem.styleKey` of the event (for a repeating event: the whole series).
    var eventKey: String = ""
    var name: String = ""
    var typeIdentifier: String = ""
    var size: Int = 0
    var created: Date = Date()
    @Attribute(.externalStorage) var data: Data? = nil

    init(eventKey: String, name: String, typeIdentifier: String, data: Data) {
        self.eventKey = eventKey
        self.name = name
        self.typeIdentifier = typeIdentifier
        self.size = data.count
        self.data = data
    }

    var type: UTType? { UTType(typeIdentifier) }
}

enum Attachments {
    /// Largest file Weekdot accepts (keeps iCloud storage and sync time reasonable).
    static let maxBytes = 25 * 1024 * 1024

    static func sizeText(_ bytes: Int) -> String {
        ByteCountFormatter.string(fromByteCount: Int64(bytes), countStyle: .file)
    }

    /// SF Symbol for a file type.
    static func symbol(for type: UTType?) -> String {
        guard let type else { return "doc" }
        if type.conforms(to: .pdf) { return "doc.richtext" }
        if type.conforms(to: .image) { return "photo" }
        if type.conforms(to: .movie) || type.conforms(to: .video) { return "film" }
        if type.conforms(to: .audio) { return "waveform" }
        if type.conforms(to: .emailMessage) { return "envelope" }
        if type.conforms(to: .calendarEvent) { return "calendar" }
        if type.conforms(to: .text) { return "doc.text" }
        if type.conforms(to: .archive) { return "doc.zipper" }
        return "doc"
    }

    /// A safe file name with the right extension.
    static func fileName(_ raw: String, type: UTType?) -> String {
        var name = raw.trimmingCharacters(in: .whitespacesAndNewlines)
            .replacingOccurrences(of: "/", with: "-").replacingOccurrences(of: ":", with: "-")
        if name.isEmpty { name = "Attachment" }
        if (name as NSString).pathExtension.isEmpty, let ext = type?.preferredFilenameExtension {
            name += "." + ext
        }
        return name
    }
}

extension LocalStore {
    func attachments(for key: String) -> [WDAttachment] {
        guard let context = container?.mainContext, !key.isEmpty else { return [] }
        let d = FetchDescriptor<WDAttachment>(predicate: #Predicate { $0.eventKey == key },
                                              sortBy: [SortDescriptor(\.created)])
        return (try? context.fetch(d)) ?? []
    }

    func allAttachments() -> [WDAttachment] {
        guard let context = container?.mainContext else { return [] }
        return (try? context.fetch(FetchDescriptor<WDAttachment>())) ?? []
    }

    /// Adds a file to an event. Returns false when the file is too large or could not be saved.
    @discardableResult
    func addAttachment(eventKey: String, name: String, type: UTType?, data: Data) -> Bool {
        guard let context = container?.mainContext, !eventKey.isEmpty, !data.isEmpty, data.count <= Attachments.maxBytes
        else { return false }
        let a = WDAttachment(eventKey: eventKey, name: Attachments.fileName(name, type: type),
                             typeIdentifier: (type ?? .data).identifier, data: data)
        context.insert(a)
        return saveAttachments()
    }

    func deleteAttachment(_ a: WDAttachment) {
        container?.mainContext.delete(a)
        saveAttachments()
    }

    func deleteAttachments(_ list: [WDAttachment]) {
        guard !list.isEmpty else { return }
        for a in list { container?.mainContext.delete(a) }
        saveAttachments()
    }

    /// Writes the file to a temporary folder so Quick Look, Share and other apps can open it.
    func fileURL(for a: WDAttachment) -> URL? {
        guard let data = a.data else { return nil }
        let dir = FileManager.default.temporaryDirectory
            .appendingPathComponent("Attachments", isDirectory: true)
            .appendingPathComponent(a.uid, isDirectory: true)
        let url = dir.appendingPathComponent(Attachments.fileName(a.name, type: a.type))
        do {
            try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
            if !FileManager.default.fileExists(atPath: url.path) { try data.write(to: url, options: .atomic) }
            return url
        } catch {
            return nil
        }
    }

    @discardableResult
    private func saveAttachments() -> Bool {
        guard let context = container?.mainContext else { return false }
        do {
            try context.save()
            attachmentsRevision += 1
            return true
        } catch {
            context.rollback()
            attachmentsRevision += 1
            return false
        }
    }
}
