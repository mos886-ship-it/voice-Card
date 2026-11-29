import Darwin
import Foundation

struct SystemResources {
    struct Capacity {
        let used: Int64
        let total: Int64
        var available: Int64 { total - used }
        var fraction: Double { Double(used) / Double(total) }
    }

    let bootTime: Date?
    let storage: Capacity?
    let memory: Capacity?

    static func read() -> Self {
        Self(bootTime: readBootTime(), storage: readStorage(), memory: readMemory())
    }

    private static func readBootTime() -> Date? {
        var boot = timeval()
        var size = MemoryLayout<timeval>.size
        guard sysctlbyname("kern.boottime", &boot, &size, nil, 0) == 0,
              boot.tv_sec > 0 else { return nil }
        return Date(timeIntervalSince1970: Double(boot.tv_sec) + Double(boot.tv_usec) / 1_000_000)
    }

    private static func readStorage() -> Capacity? {
        let home = FileManager.default.homeDirectoryForCurrentUser
        guard let values = try? home.resourceValues(forKeys: [
            .volumeTotalCapacityKey, .volumeAvailableCapacityKey
        ]), let total = values.volumeTotalCapacity, total > 0,
           let available = values.volumeAvailableCapacity else { return nil }
        return Capacity(used: Int64(total - min(total, max(0, available))), total: Int64(total))
    }

    private static func readMemory() -> Capacity? {
        var statistics = vm_statistics64_data_t()
        var count = mach_msg_type_number_t(
            MemoryLayout<vm_statistics64_data_t>.stride / MemoryLayout<integer_t>.stride
        )
        let host = mach_host_self()
        defer { mach_port_deallocate(mach_task_self_, host) }
        let status = withUnsafeMutablePointer(to: &statistics) { pointer in
            pointer.withMemoryRebound(to: integer_t.self, capacity: Int(count)) {
                host_statistics64(host, HOST_VM_INFO64, $0, &count)
            }
        }
        let total = Int64(ProcessInfo.processInfo.physicalMemory)
        var pageSize: vm_size_t = 0
        guard status == KERN_SUCCESS, total > 0,
              host_page_size(host, &pageSize) == KERN_SUCCESS, pageSize > 0 else { return nil }

        // Approximate occupied RAM, excluding purgeable and file-backed pages.
        let appPages = max(0, Int64(statistics.internal_page_count) - Int64(statistics.purgeable_count))
        let usedPages = appPages + Int64(statistics.wire_count) + Int64(statistics.compressor_page_count)
        return Capacity(used: min(total, usedPages * Int64(pageSize)), total: total)
    }
}
