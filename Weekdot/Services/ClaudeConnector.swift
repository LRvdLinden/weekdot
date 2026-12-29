#if os(macOS)
import Foundation
import Network
import SwiftUI
import EventKit

/// 1.1.5 (121): Weekdot as an MCP server for Claude on the Mac (Settings › Claude).
///
/// A small server that only listens on this Mac (127.0.0.1) and only answers requests with the secret key.
/// Claude Desktop reaches it through the Weekdot extension (.mcpb) that Weekdot makes in Settings; other MCP
/// clients use the address and the key directly. Claude can read your calendars and events, find free time,
/// add events and move them. It cannot delete anything. Nothing goes through a server of Weekdot.
@MainActor
final class ClaudeConnector: ObservableObject {
    static let shared = ClaudeConnector()
    static let port: UInt16 = 51207
    private static let enabledKey = "wd.claude.enabled"
    private static let tokenKey = "wd.claude.token"

    @Published private(set) var isRunning = false
    @Published private(set) var lastError: String?
    @Published private(set) var lastUse: Date?

    weak var store: CalendarStore?
    private var listener: NWListener?

    var isEnabled: Bool {
        get { UserDefaults.standard.bool(forKey: Self.enabledKey) }
        set {
            UserDefaults.standard.set(newValue, forKey: Self.enabledKey)
            objectWillChange.send()
            newValue ? start() : stop()
        }
    }

    /// The secret key the client sends as "Authorization: Bearer …". Made once, on this Mac only.
    var token: String {
        if let t = UserDefaults.standard.string(forKey: Self.tokenKey), t.count >= 32 { return t }
        let t = Self.newToken()
        UserDefaults.standard.set(t, forKey: Self.tokenKey)
        return t
    }

    func newKey() {
        UserDefaults.standard.set(Self.newToken(), forKey: Self.tokenKey)
        objectWillChange.send()
    }

    var address: String { "http://127.0.0.1:\(Self.port)/mcp" }

    private static func newToken() -> String {
        var bytes = [UInt8](repeating: 0, count: 24)
        _ = SecRandomCopyBytes(kSecRandomDefault, bytes.count, &bytes)
        return "wd_" + bytes.map { String(format: "%02x", $0) }.joined()
    }

    func startIfEnabled(store: CalendarStore) {
        self.store = store
        if isEnabled { start() }
    }

    // MARK: Server

    func start() {
        guard listener == nil else { return }
        do {
            let params = NWParameters.tcp
            params.requiredLocalEndpoint = .hostPort(host: "127.0.0.1", port: NWEndpoint.Port(rawValue: Self.port)!)
            params.allowLocalEndpointReuse = true
            let l = try NWListener(using: params)
            l.newConnectionHandler = { [weak self] conn in
                Task { @MainActor in self?.accept(conn) }
            }
            l.stateUpdateHandler = { [weak self] st in
                Task { @MainActor in
                    switch st {
                    case .ready: self?.isRunning = true; self?.lastError = nil
                    case .failed(let e):
                        self?.isRunning = false
                        self?.lastError = e.localizedDescription
                        self?.listener?.cancel()
                        self?.listener = nil
                    case .cancelled: self?.isRunning = false
                    default: break
                    }
                }
            }
            l.start(queue: .main)
            listener = l
        } catch {
            lastError = error.localizedDescription
        }
    }

    func stop() {
        listener?.cancel()
        listener = nil
        isRunning = false
    }

    private func accept(_ conn: NWConnection) {
        conn.start(queue: .main)
        receive(conn, buffer: Data())
    }

    private func receive(_ conn: NWConnection, buffer: Data) {
        conn.receive(minimumIncompleteLength: 1, maximumLength: 1 << 20) { [weak self] data, _, done, error in
            Task { @MainActor in
                guard let self else { conn.cancel(); return }
                var buf = buffer
                if let data { buf.append(data) }
                if buf.count > 4 << 20 || error != nil { conn.cancel(); return }
                if let req = HTTPRequest(buf) {
                    let response = await self.handle(req)
                    conn.send(content: response, completion: .contentProcessed { _ in conn.cancel() })
                } else if done {
                    conn.cancel()
                } else {
                    self.receive(conn, buffer: buf)
                }
            }
        }
    }

    private func handle(_ req: HTTPRequest) async -> Data {
        // Only this Mac: also refuse other Host names (protects against DNS rebinding from a web page).
        let host = req.headers["host"]?.lowercased() ?? ""
        guard host == "127.0.0.1:\(Self.port)" || host == "localhost:\(Self.port)" else {
            return HTTPRequest.response(403, json: ["error": "forbidden"])
        }
        guard req.path.hasPrefix("/mcp") else { return HTTPRequest.response(404, json: ["error": "not found"]) }
        guard req.method == "POST" else { return HTTPRequest.response(405, json: ["error": "use POST"]) }
        let auth = req.headers["authorization"] ?? ""
        guard auth == "Bearer " + token else { return HTTPRequest.response(401, json: ["error": "wrong key"]) }
        guard let msg = try? JSONSerialization.jsonObject(with: req.body) else {
            return HTTPRequest.response(400, json: rpcError(nil, -32700, "Parse error"))
        }
        lastUse = Date()
        if let batch = msg as? [[String: Any]] {
            var out: [[String: Any]] = []
            for m in batch { if let r = await rpc(m) { out.append(r) } }
            return out.isEmpty ? HTTPRequest.response(202, raw: Data()) : HTTPRequest.response(200, json: out)
        }
        guard let m = msg as? [String: Any] else { return HTTPRequest.response(400, json: rpcError(nil, -32600, "Invalid request")) }
        if let r = await rpc(m) { return HTTPRequest.response(200, json: r) }
        return HTTPRequest.response(202, raw: Data())
    }

    // MARK: MCP (JSON-RPC 2.0)

    private func rpc(_ m: [String: Any]) async -> [String: Any]? {
        let id = m["id"]
        let method = m["method"] as? String ?? ""
        let params = m["params"] as? [String: Any] ?? [:]
        guard id != nil else { return nil }   // notification
        switch method {
        case "initialize":
            let asked = params["protocolVersion"] as? String ?? "2025-06-18"
            return result(id, [
                "protocolVersion": asked,
                "capabilities": ["tools": ["listChanged": false]],
                "serverInfo": ["name": "weekdot", "title": "Weekdot", "version": Bundle.main.shortVersion],
                "instructions": "Weekdot is the user's calendar app on this Mac. Use ISO 8601 dates. Times without a time zone are in the user's local time (\(TimeZone.current.identifier)). Ask before adding or moving events the user did not clearly ask for.",
            ])
        case "ping":
            return result(id, [:])
        case "tools/list":
            return result(id, ["tools": Self.tools])
        case "tools/call":
            let name = params["name"] as? String ?? ""
            let args = params["arguments"] as? [String: Any] ?? [:]
            do {
                let text = try callTool(name, args)
                return result(id, ["content": [["type": "text", "text": text]], "isError": false])
            } catch let e as ToolError {
                return result(id, ["content": [["type": "text", "text": e.message]], "isError": true])
            } catch {
                return result(id, ["content": [["type": "text", "text": error.localizedDescription]], "isError": true])
            }
        default:
            return rpcError(id, -32601, "Method not found: \(method)")
        }
    }

    private func result(_ id: Any?, _ r: [String: Any]) -> [String: Any] {
        ["jsonrpc": "2.0", "id": id ?? NSNull(), "result": r]
    }

    private func rpcError(_ id: Any?, _ code: Int, _ message: String) -> [String: Any] {
        ["jsonrpc": "2.0", "id": id ?? NSNull(), "error": ["code": code, "message": message]]
    }

    struct ToolError: Error { let message: String }

    static let tools: [[String: Any]] = [
        tool("list_calendars", "List the user's calendars in Weekdot with their id, name, account and whether events can be added.",
             [:], []),
        tool("list_events", "List events between two moments (at most 92 days apart). Returns id, title, start, end, calendar, place and more.",
             ["start": str("Start, ISO 8601 date or date-time"), "end": str("End, ISO 8601 date or date-time"),
              "calendar_id": str("Optional: only this calendar")], ["start", "end"]),
        tool("search_events", "Search events by words in the title, place or notes, from 1 year back to 2 years ahead.",
             ["query": str("Words to look for")], ["query"]),
        tool("find_free_time", "Find free periods of at least a given length between two moments, within working hours.",
             ["start": str("Start, ISO 8601"), "end": str("End, ISO 8601"),
              "minutes": ["type": "integer", "description": "Length of the free period in minutes"],
              "day_start": ["type": "integer", "description": "First hour of the day to use (default 8)"],
              "day_end": ["type": "integer", "description": "Last hour of the day to use (default 18)"]], ["start", "end", "minutes"]),
        tool("create_event", "Add an event to a calendar in Weekdot.",
             ["title": str("Title"), "start": str("Start, ISO 8601 date-time (or date for an all-day event)"),
              "end": str("End, ISO 8601 (optional; default length from Weekdot's settings)"),
              "all_day": ["type": "boolean", "description": "All-day event"],
              "location": str("Place (optional)"), "notes": str("Notes (optional)"),
              "calendar_id": str("Calendar id from list_calendars (optional; default calendar otherwise)"),
              "alert_minutes": ["type": "integer", "description": "Alert this many minutes before (optional)"]], ["title", "start"]),
        tool("move_event", "Move an event to another start time; it keeps its length. For a repeating event only this occurrence moves.",
             ["event_id": str("The id from list_events or search_events"), "new_start": str("New start, ISO 8601 date-time")],
             ["event_id", "new_start"]),
    ]

    private static func tool(_ name: String, _ description: String, _ props: [String: Any], _ required: [String]) -> [String: Any] {
        ["name": name, "description": description,
         "inputSchema": ["type": "object", "properties": props, "required": required]]
    }

    private static func str(_ d: String) -> [String: Any] { ["type": "string", "description": d] }

    private func callTool(_ name: String, _ a: [String: Any]) throws -> String {
        guard let store else { throw ToolError(message: "Weekdot is still starting. Try again in a moment.") }
        let settings = store.synced.settings
        let cal = settings.calendar
        switch name {
        case "list_calendars":
            let list = store.allChoices.map { c -> [String: Any] in
                ["id": c.id, "name": c.title, "account": c.sourceTitle, "writable": c.writable, "color": c.colorHex,
                 "default": c.id == store.defaultCalendarID]
            }
            return Self.json(list)
        case "list_events":
            let s = try date(a["start"], name: "start"), e = try date(a["end"], name: "end", endOfDay: true)
            guard e > s else { throw ToolError(message: "end must be after start") }
            guard e.timeIntervalSince(s) <= 92 * 86_400 else { throw ToolError(message: "Ask for at most 92 days at a time.") }
            var items = store.events(from: s, to: e)
            if let c = a["calendar_id"] as? String, !c.isEmpty { items = items.filter { $0.calendarID == c } }
            return Self.json(items.map(eventJSON))
        case "search_events":
            let q = (a["query"] as? String ?? "").trimmingCharacters(in: .whitespaces)
            guard !q.isEmpty else { throw ToolError(message: "query is empty") }
            let now = Date()
            let items = store.events(from: cal.date(byAdding: .year, value: -1, to: now) ?? now,
                                     to: cal.date(byAdding: .year, value: 2, to: now) ?? now)
                .filter { $0.title.localizedCaseInsensitiveContains(q) || ($0.location ?? "").localizedCaseInsensitiveContains(q)
                    || (store.data(for: $0)?.notes ?? "").localizedCaseInsensitiveContains(q) }
                .prefix(100)
            return Self.json(items.map(eventJSON))
        case "find_free_time":
            let s = max(try date(a["start"], name: "start"), Date())
            let e = try date(a["end"], name: "end", endOfDay: true)
            let minutes = max(5, (a["minutes"] as? Int) ?? 30)
            let from = min(23, max(0, (a["day_start"] as? Int) ?? 8)), to = min(24, max(from + 1, (a["day_end"] as? Int) ?? 18))
            guard e > s, e.timeIntervalSince(s) <= 31 * 86_400 else { throw ToolError(message: "Use a period of at most 31 days.") }
            let busy = store.events(from: s, to: e).filter { !$0.isAllDay && !$0.isFree && !$0.isDeclined && !$0.isReminder }
            var free: [[String: Any]] = []
            var day = cal.startOfDay(for: s)
            while day < e && free.count < 50 {
                var cursor = max(s, cal.date(on: day, minutes: from * 60))
                let dayEnd = min(e, cal.date(on: day, minutes: to * 60))
                for b in busy.filter({ $0.end > cursor && $0.start < dayEnd }).sorted(by: { $0.start < $1.start }) {
                    if b.start.timeIntervalSince(cursor) >= Double(minutes * 60) {
                        free.append(["start": iso(cursor), "end": iso(b.start)])
                    }
                    cursor = max(cursor, b.end)
                }
                if dayEnd.timeIntervalSince(cursor) >= Double(minutes * 60) { free.append(["start": iso(cursor), "end": iso(dayEnd)]) }
                day = cal.addingDays(1, to: day)
            }
            return Self.json(free)
        case "create_event":
            let title = (a["title"] as? String ?? "").trimmingCharacters(in: .whitespaces)
            guard !title.isEmpty else { throw ToolError(message: "title is empty") }
            var d = LocalEventData()
            d.title = title
            d.location = a["location"] as? String ?? ""
            d.notes = a["notes"] as? String ?? ""
            let startText = a["start"] as? String ?? ""
            d.isAllDay = (a["all_day"] as? Bool) ?? (startText.count == 10)
            d.start = try date(a["start"], name: "start")
            if d.isAllDay {
                d.start = cal.startOfDay(for: d.start)
                d.end = a["end"] == nil ? d.start : cal.startOfDay(for: try date(a["end"], name: "end"))
            } else {
                d.end = a["end"] == nil ? d.start.addingTimeInterval(TimeInterval(settings.defaultDurationMinutes * 60))
                                        : try date(a["end"], name: "end")
                guard d.end > d.start else { throw ToolError(message: "end must be after start") }
            }
            if let m = a["alert_minutes"] as? Int { d.alarms = [m] }
            else if !d.isAllDay && settings.defaultAlarmMinutes >= 0 { d.alarms = [settings.defaultAlarmMinutes] }
            let calID = (a["calendar_id"] as? String).flatMap { id in store.writableChoices.contains { $0.id == id } ? id : nil }
                ?? store.defaultCalendarID
            let overlaps = d.isAllDay ? [] : store.conflicts(start: d.start, end: d.end)
            guard store.saveEvent(d, calendarID: calID, existing: nil, span: .thisEvent) else {
                throw ToolError(message: store.lastError ?? "The event could not be saved.")
            }
            Task { await NotificationScheduler.reschedule(store: store) }
            var out: [String: Any] = ["saved": true, "title": title, "start": iso(d.start), "end": iso(d.end),
                                      "calendar": store.calendarTitle(calID)]
            if !overlaps.isEmpty { out["overlaps_with"] = overlaps.map(\.displayTitle) }
            return Self.json(out)
        case "move_event":
            let id = a["event_id"] as? String ?? ""
            let newStart = try date(a["new_start"], name: "new_start")
            guard let item = find(id) else { throw ToolError(message: "No event with this id. Use list_events first.") }
            guard store.move(item, toStart: newStart) else { throw ToolError(message: store.lastError ?? "The event could not be moved.") }
            Task { await NotificationScheduler.reschedule(store: store) }
            return Self.json(["moved": true, "title": item.displayTitle, "start": iso(newStart),
                              "end": iso(newStart.addingTimeInterval(item.end.timeIntervalSince(item.start)))])
        default:
            throw ToolError(message: "Unknown tool \(name)")
        }
    }

    private func find(_ id: String) -> EventItem? {
        guard let store, !id.isEmpty else { return nil }
        let cal = store.synced.settings.calendar
        let now = Date()
        // ids end with the start time ("…|1767225600"): look around that day first
        if let ts = id.split(separator: "|").last.flatMap({ Double($0) }) {
            let d = Date(timeIntervalSince1970: ts)
            if let hit = store.events(from: cal.addingDays(-1, to: d), to: cal.addingDays(2, to: d)).first(where: { $0.id == id }) {
                return hit
            }
        }
        return store.events(from: cal.date(byAdding: .year, value: -1, to: now) ?? now,
                            to: cal.date(byAdding: .year, value: 2, to: now) ?? now).first { $0.id == id }
    }

    private func eventJSON(_ e: EventItem) -> [String: Any] {
        var d: [String: Any] = ["id": e.id, "title": e.title, "start": iso(e.start), "end": iso(e.end),
                                "all_day": e.isAllDay, "calendar": e.calendarTitle, "calendar_id": e.calendarID,
                                "repeating": e.isRecurring, "editable": e.canEdit]
        if let l = e.location, !l.isEmpty { d["location"] = l }
        if let em = e.emoji, !em.isEmpty { d["emoji"] = em }
        if e.isFree { d["show_as"] = "free" }
        if e.isDeclined { d["declined"] = true }
        if e.isReminder { d["reminder"] = true; d["completed"] = e.isCompleted }
        if let c = e.conference { d["video_call"] = c.url.absoluteString }
        return d
    }

    private func iso(_ d: Date) -> String {
        let f = ISO8601DateFormatter()
        f.timeZone = store?.synced.settings.calendar.timeZone ?? .current
        f.formatOptions = [.withInternetDateTime]
        return f.string(from: d)
    }

    /// ISO 8601 with or without time zone ("2027-01-04T14:00", "2027-01-04T14:00:00+01:00", "2027-01-04").
    private func date(_ v: Any?, name: String, endOfDay: Bool = false) throws -> Date {
        guard let s = (v as? String)?.trimmingCharacters(in: .whitespaces), !s.isEmpty else {
            throw ToolError(message: "\(name) is missing")
        }
        let iso = ISO8601DateFormatter()
        iso.formatOptions = [.withInternetDateTime]
        if let d = iso.date(from: s) { return d }
        iso.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        if let d = iso.date(from: s) { return d }
        let cal = store?.synced.settings.calendar ?? .current
        let f = DateFormatter()
        f.locale = Locale(identifier: "en_US_POSIX")
        f.timeZone = cal.timeZone
        for format in ["yyyy-MM-dd'T'HH:mm:ss", "yyyy-MM-dd'T'HH:mm", "yyyy-MM-dd HH:mm"] {
            f.dateFormat = format
            if let d = f.date(from: s) { return d }
        }
        f.dateFormat = "yyyy-MM-dd"
        if let d = f.date(from: s) { return endOfDay ? cal.addingDays(1, to: d) : d }
        throw ToolError(message: "\(name) is not an ISO 8601 date: \(s)")
    }

    private static func json(_ v: Any) -> String {
        guard let d = try? JSONSerialization.data(withJSONObject: v, options: [.prettyPrinted, .sortedKeys]) else { return "[]" }
        return String(decoding: d, as: UTF8.self)
    }

    // MARK: Claude Desktop extension (.mcpb)

    /// A Claude Desktop extension that bridges Claude to this server. It holds this Mac's key, so it is made here.
    func extensionFile() throws -> URL {
        let manifest: [String: Any] = [
            "manifest_version": "0.2",
            "name": "weekdot",
            "display_name": "Weekdot",
            "version": Bundle.main.shortVersion,
            "description": "Your Weekdot calendar in Claude: read events, find free time, add and move events.",
            "author": ["name": "LRvdLinden", "url": "https://weekdot.com"],
            "homepage": "https://weekdot.com",
            "server": [
                "type": "node",
                "entry_point": "server/index.js",
                "mcp_config": [
                    "command": "node",
                    "args": ["${__dirname}/server/index.js"],
                    "env": ["WEEKDOT_PORT": String(Self.port), "WEEKDOT_KEY": token],
                ],
            ],
            "tools": Self.tools.map { t -> [String: Any] in ["name": t["name"] ?? "", "description": t["description"] ?? ""] },
            "compatibility": ["platforms": ["darwin"]],
        ]
        let manifestData = try JSONSerialization.data(withJSONObject: manifest, options: [.prettyPrinted, .sortedKeys])
        let zip = StoredZip.make([("manifest.json", manifestData), ("server/index.js", Data(Self.bridgeJS.utf8))])
        let url = FileManager.default.temporaryDirectory.appendingPathComponent("Weekdot.mcpb")
        try zip.write(to: url, options: .atomic)
        return url
    }

    /// Reads MCP messages from Claude (one per line), passes them to Weekdot on this Mac and writes the answers back.
    static let bridgeJS = #"""
    // Weekdot for Claude: passes MCP messages to the Weekdot app on this Mac (127.0.0.1 only).
    const http = require("http");
    const readline = require("readline");
    const PORT = Number(process.env.WEEKDOT_PORT || 51207);
    const KEY = process.env.WEEKDOT_KEY || "";
    const rl = readline.createInterface({ input: process.stdin });
    function reply(obj) { process.stdout.write(JSON.stringify(obj) + "\n"); }
    rl.on("line", (line) => {
      if (!line.trim()) return;
      let msg; try { msg = JSON.parse(line); } catch { return; }
      const body = Buffer.from(line, "utf8");
      const req = http.request({ host: "127.0.0.1", port: PORT, path: "/mcp", method: "POST",
        headers: { "Content-Type": "application/json", "Accept": "application/json, text/event-stream",
                   "Authorization": "Bearer " + KEY, "Content-Length": body.length } }, (res) => {
        const chunks = [];
        res.on("data", (c) => chunks.push(c));
        res.on("end", () => { const t = Buffer.concat(chunks).toString("utf8").trim(); if (t && res.statusCode === 200) process.stdout.write(t + "\n");
          else if (msg && msg.id !== undefined && res.statusCode !== 202) reply({ jsonrpc: "2.0", id: msg.id, error: { code: -32000,
            message: res.statusCode === 401 ? "The Weekdot key changed. Make the Claude extension again in Weekdot › Settings › Claude." : "Weekdot answered " + res.statusCode } }); });
      });
      req.on("error", () => { if (msg && msg.id !== undefined) reply({ jsonrpc: "2.0", id: msg.id, error: { code: -32000,
        message: "Weekdot is not running. Open Weekdot on this Mac and turn on Settings › Claude." } }); });
      req.end(body);
    });
    """#
}

private extension Bundle {
    var shortVersion: String { object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "1.0" }
}

/// The bits of an HTTP/1.1 request this server needs.
struct HTTPRequest {
    let method: String
    let path: String
    let headers: [String: String]
    let body: Data

    /// nil while the request is not complete yet.
    init?(_ data: Data) {
        guard let range = data.range(of: Data("\r\n\r\n".utf8)) else { return nil }
        let head = String(decoding: data[..<range.lowerBound], as: UTF8.self)
        var lines = head.components(separatedBy: "\r\n")
        let first = lines.removeFirst().split(separator: " ")
        guard first.count >= 2 else { return nil }
        method = String(first[0]).uppercased()
        path = String(first[1])
        var h: [String: String] = [:]
        for l in lines {
            guard let i = l.firstIndex(of: ":") else { continue }
            h[l[..<i].trimmingCharacters(in: .whitespaces).lowercased()] = l[l.index(after: i)...].trimmingCharacters(in: .whitespaces)
        }
        headers = h
        let length = Int(h["content-length"] ?? "0") ?? 0
        let bodyStart = range.upperBound
        guard data.count - bodyStart >= length else { return nil }
        body = data.subdata(in: bodyStart..<(bodyStart + length))
    }

    static func response(_ status: Int, json: Any) -> Data {
        response(status, raw: (try? JSONSerialization.data(withJSONObject: json)) ?? Data(), type: "application/json")
    }

    static func response(_ status: Int, raw: Data, type: String = "application/json") -> Data {
        let reason = [200: "OK", 202: "Accepted", 400: "Bad Request", 401: "Unauthorized", 403: "Forbidden",
                      404: "Not Found", 405: "Method Not Allowed"][status] ?? "OK"
        var head = "HTTP/1.1 \(status) \(reason)\r\nContent-Length: \(raw.count)\r\nConnection: close\r\n"
        if !raw.isEmpty { head += "Content-Type: \(type)\r\n" }
        head += "\r\n"
        return Data(head.utf8) + raw
    }
}

/// A zip with stored (uncompressed) files: enough for the small Claude extension.
enum StoredZip {
    static func make(_ files: [(String, Data)]) -> Data {
        var out = Data(), central = Data()
        func u16(_ v: Int) -> Data { withUnsafeBytes(of: UInt16(v).littleEndian) { Data($0) } }
        func u32(_ v: UInt32) -> Data { withUnsafeBytes(of: v.littleEndian) { Data($0) } }
        for (name, data) in files {
            let n = Data(name.utf8)
            let crc = crc32(data)
            let offset = UInt32(out.count)
            let size = UInt32(data.count)
            var local = Data()
            local.append(u32(0x04034b50)); local.append(u16(20)); local.append(u16(0x0800)); local.append(u16(0))
            local.append(u16(0)); local.append(u16(0x21)); local.append(u32(crc)); local.append(u32(size))
            local.append(u32(size)); local.append(u16(n.count)); local.append(u16(0)); local.append(n); local.append(data)
            out.append(local)
            var entry = Data()
            entry.append(u32(0x02014b50)); entry.append(u16(20)); entry.append(u16(20)); entry.append(u16(0x0800))
            entry.append(u16(0)); entry.append(u16(0)); entry.append(u16(0x21)); entry.append(u32(crc))
            entry.append(u32(size)); entry.append(u32(size)); entry.append(u16(n.count)); entry.append(u16(0))
            entry.append(u16(0)); entry.append(u16(0)); entry.append(u16(0)); entry.append(u32(UInt32(0o100644) << 16))
            entry.append(u32(offset)); entry.append(n)
            central.append(entry)
        }
        let cdOffset = UInt32(out.count)
        out.append(central)
        out.append(u32(0x06054b50)); out.append(u16(0)); out.append(u16(0)); out.append(u16(files.count))
        out.append(u16(files.count)); out.append(u32(UInt32(central.count))); out.append(u32(cdOffset)); out.append(u16(0))
        return out
    }

    static func crc32(_ data: Data) -> UInt32 {
        var c: UInt32 = 0xffffffff
        for b in data {
            c ^= UInt32(b)
            for _ in 0..<8 { c = (c >> 1) ^ (0xedb88320 & (0 &- (c & 1))) }
        }
        return ~c
    }
}

/// Settings › Claude (Mac).
struct ClaudeSettingsView: View {
    @ObservedObject private var connector = ClaudeConnector.shared
    @State private var copied: String?
    @State private var exportError: String?

    var body: some View {
        Form {
            Section {
                Toggle("Connect Weekdot to Claude", isOn: Binding(get: { connector.isEnabled }, set: { connector.isEnabled = $0 }))
                if connector.isEnabled {
                    LabeledContent("Status") {
                        if connector.isRunning {
                            Label("Ready", systemImage: "checkmark.circle.fill").foregroundStyle(.green)
                        } else if let e = connector.lastError {
                            Text(e).foregroundStyle(.red)
                        } else {
                            Text("Starting…").foregroundStyle(.secondary)
                        }
                    }
                    if let d = connector.lastUse {
                        LabeledContent("Last Used", value: d.formatted(date: .abbreviated, time: .shortened))
                    }
                }
            } footer: {
                Text("Claude can read your calendars and events, find free time, and add and move events. It cannot delete anything. Weekdot only answers on this Mac and must be open.")
            }
            if connector.isEnabled {
                Section {
                    Button { saveExtension() } label: { Label("Make Claude Desktop Extension…", systemImage: "puzzlepiece.extension") }
                } header: {
                    Text("Claude Desktop")
                } footer: {
                    Text("Open the file Weekdot.mcpb to add Weekdot to Claude Desktop. Make it again after you choose a new key.")
                }
                Section {
                    LabeledContent("Address") {
                        Text(connector.address).textSelection(.enabled).font(.body.monospaced())
                    }
                    LabeledContent("Key") {
                        Text(String(connector.token.prefix(10)) + "…").font(.body.monospaced()).foregroundStyle(.secondary)
                    }
                    HStack {
                        Button("Copy Address") { copy(connector.address) }
                        Button("Copy Key") { copy(connector.token) }
                        Button("Copy Claude Code Command") {
                            copy("claude mcp add --transport http weekdot \(connector.address) --header \"Authorization: Bearer \(connector.token)\"")
                        }
                    }
                    Button("New Key", role: .destructive) { connector.newKey() }
                } header: {
                    Text("Other MCP Apps")
                } footer: {
                    if let copied { Text(copied) } else {
                        Text("For Claude Code and other apps that use MCP over HTTP. Keep the key to yourself.")
                    }
                }
            }
        }
        .formStyle(.grouped)
        .navigationTitle(Text("Claude"))
        .alert("Something went wrong", isPresented: Binding(get: { exportError != nil }, set: { if !$0 { exportError = nil } })) {
            Button("OK") { exportError = nil }
        } message: { Text(exportError ?? "") }
    }

    private func copy(_ s: String) {
        NSPasteboard.general.clearContents()
        NSPasteboard.general.setString(s, forType: .string)
        copied = String(localized: "Copied")
    }

    private func saveExtension() {
        do {
            let file = try connector.extensionFile()
            let panel = NSSavePanel()
            panel.nameFieldStringValue = "Weekdot.mcpb"
            panel.canCreateDirectories = true
            if panel.runModal() == .OK, let dest = panel.url {
                try? FileManager.default.removeItem(at: dest)
                try FileManager.default.copyItem(at: file, to: dest)
                NSWorkspace.shared.activateFileViewerSelecting([dest])
            }
        } catch {
            exportError = error.localizedDescription
        }
    }
}
#endif
