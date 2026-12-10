import Darwin
import Foundation

actor LocalService {
    static let shared = LocalService()
    private static let label = "com.dylan.localai"

    enum State: Equatable {
        case running, loaded, unloaded, unavailable
    }

    enum ServiceError: Error {
        case activeJobs, unreadableJobs, statusUnavailable, missingAgent, launchFailed
    }

    struct LogEvent: Identifiable, Sendable {
        enum Kind: Sendable {
            case startup, modelsReady, modelFailure, jobFailure, uploadFailure
            case chatFailure, downloadFailure, stunFailure, httpFailure, error

            var isError: Bool { self != .startup && self != .modelsReady }
        }

        let id: Int
        let time: String
        let kind: Kind
    }

    private struct JobState: Decodable {
        let state: String
    }

    private let home: URL
    private let domain: String
    private let run: @Sendable ([String]) throws -> (status: Int32, output: String)

    init(
        home: URL = FileManager.default.homeDirectoryForCurrentUser,
        domain: String = "gui/\(getuid())",
        run: @escaping @Sendable ([String]) throws -> (status: Int32, output: String) = LocalService.launchctl
    ) {
        self.home = home
        self.domain = domain
        self.run = run
    }

    private var target: String { "\(domain)/\(Self.label)" }

    struct SplitServices: Equatable {
        let gateway: State
        let tunnel: State
    }

    func splitServices() -> SplitServices? {
        let gateway = "com.dylan.split-gateway"
        let agent = home.appending(path: "Library/LaunchAgents/\(gateway).plist")
        let gatewayState = state(label: gateway)
        guard gatewayState == .running || gatewayState == .loaded ||
                FileManager.default.fileExists(atPath: agent.path) else { return nil }
        return SplitServices(gateway: gatewayState, tunnel: state(label: "com.dylan.s1-http-tunnel"))
    }

    func state() -> State { state(label: Self.label) }

    private func state(label: String) -> State {
        guard let result = try? run(["print", "\(domain)/\(label)"]) else { return .unavailable }
        if result.status == 0 {
            let stateLine = result.output.split(separator: "\n")
                .lazy.map { $0.trimmingCharacters(in: .whitespaces) }
                .first { $0.hasPrefix("state = ") }
            return stateLine == "state = running" ? .running : .loaded
        }
        return result.output.contains("Could not find service") ? .unloaded : .unavailable
    }

    func recover(allowRestart: Bool, hostBusy: Bool) throws -> Bool {
        let args: [String]
        switch state() {
        case .running:
            guard allowRestart else { return false }
            guard !hostBusy else { throw ServiceError.activeJobs }
            try checkJobs()
            args = ["kickstart", "-k", target]
        case .loaded:
            // Starting a stopped job can resume its queue without interrupting any running process.
            args = ["kickstart", target]
        case .unloaded:
            let plist = home.appending(path: "Library/LaunchAgents/\(Self.label).plist")
            guard FileManager.default.fileExists(atPath: plist.path) else { throw ServiceError.missingAgent }
            args = ["bootstrap", domain, plist.path]
        case .unavailable:
            throw ServiceError.statusUnavailable
        }
        guard let result = try? run(args), result.status == 0 else { throw ServiceError.launchFailed }
        return true
    }

    private func checkJobs() throws {
        let folder = home.appending(path: "dylan-local/jobs")
        do {
            let entries = try FileManager.default.contentsOfDirectory(at: folder, includingPropertiesForKeys: [.isDirectoryKey])
            for entry in entries where try entry.resourceValues(forKeys: [.isDirectoryKey]).isDirectory == true {
                let metadata = entry.appending(path: "job.json")
                let data = try Data(contentsOf: metadata)
                switch try JSONDecoder().decode(JobState.self, from: data).state {
                case "queued", "running": throw ServiceError.activeJobs
                case "done", "error": break
                default: throw ServiceError.unreadableJobs
                }
            }
        } catch let error as ServiceError {
            throw error
        } catch {
            // A job directory without metadata may still be receiving an upload.
            throw ServiceError.unreadableJobs
        }
    }

    func recentEvents() throws -> [LogEvent] {
        let log = home.appending(path: "dylan-local/server.log")
        let file = try FileHandle(forReadingFrom: log)
        defer { try? file.close() }
        let end = try file.seekToEnd()
        let start = end > 128 * 1024 ? end - 128 * 1024 : 0
        try file.seek(toOffset: start)
        let data = try file.read(upToCount: 128 * 1024) ?? Data()
        let lines = String(decoding: data, as: UTF8.self).split(whereSeparator: \.isNewline)
        let complete = start == 0 ? lines[...] : lines.dropFirst()
        return complete.suffix(250).enumerated().compactMap { index, line in
            Self.event(line, index: index)
        }.reversed()
    }

    private static func event(_ line: Substring, index: Int) -> LogEvent? {
        let prefix = line.prefix(8)
        let time = prefix.range(of: #"^[0-9]{2}:[0-9]{2}:[0-9]{2}$"#, options: .regularExpression) != nil
            ? String(prefix) : ""
        let lower = (time.isEmpty ? line : line.dropFirst(8))
            .trimmingCharacters(in: .whitespaces).lowercased()
        let kind: LogEvent.Kind
        if lower.contains("models ready:") { kind = .modelsReady }
        else if lower.contains("listening on :") { kind = .startup }
        else if lower.contains("載入失敗") || (lower.hasPrefix("load ") && lower.contains(" failed")) { kind = .modelFailure }
        else if lower.contains("upload failed") { kind = .uploadFailure }
        else if lower.contains("chat failed") { kind = .chatFailure }
        else if lower.contains("fetch_url send failed") { kind = .downloadFailure }
        else if lower.contains("stun:") && lower.contains("busy") { kind = .stunFailure }
        else if lower.contains("job ") && lower.contains(" error in ") { kind = .jobFailure }
        else if lower.contains("http ") && lower.range(of: #"" [45][0-9]{2}( |$)"#, options: .regularExpression) != nil { kind = .httpFailure }
        else if lower.contains("error") || lower.contains("failed") || lower.contains("失敗") || lower.contains("traceback") { kind = .error }
        else { return nil }

        // Only allowlisted categories and a validated timestamp leave the log reader.
        return LogEvent(id: index, time: time, kind: kind)
    }

    private static func launchctl(_ args: [String]) throws -> (status: Int32, output: String) {
        let process = Process()
        let pipe = Pipe()
        process.executableURL = URL(fileURLWithPath: "/bin/launchctl")
        process.arguments = args
        process.standardOutput = pipe
        process.standardError = pipe
        try process.run()
        let data = pipe.fileHandleForReading.readDataToEndOfFile()
        process.waitUntilExit()
        return (process.terminationStatus, String(decoding: data, as: UTF8.self))
    }
}
