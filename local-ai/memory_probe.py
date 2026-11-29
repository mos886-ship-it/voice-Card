"""唯讀本機記憶體採樣；不可用欄位回 None，不讀取程序內容。"""
import ctypes
from pathlib import Path
import platform
import re
import subprocess
import time


def command(*args):
    result = subprocess.run(args, capture_output=True, text=True, timeout=3, check=True)
    return result.stdout.strip()


def parse_vm_stat(text):
    page_size = int(re.search(r"page size of (\d+) bytes", text).group(1))
    counters = {key.strip(): int(value) for key, value in re.findall(r"^([^:\n]+):\s*(\d+)\.?", text, re.M)}
    compressed = counters["Pages occupied by compressor"] * page_size
    # 與 macOS 管理 App SystemResources.swift 相同，排除檔案快取和可清除頁。
    used = (max(0, counters["Anonymous pages"] - counters["Pages purgeable"])
            + counters["Pages wired down"] + counters["Pages occupied by compressor"]) * page_size
    return used, compressed


def parse_swap(text):
    match = re.search(r"used\s*=\s*([\d.]+)([KMGT])", text)
    if not match:
        return None
    return int(float(match[1]) * 1024 ** ("KMGT".index(match[2]) + 1))


def parse_footprint(text):
    match = re.search(r"^\s*phys_footprint:\s*([\d.,]+)\s*(bytes|[KMGT]?B)?", text, re.M | re.I)
    if not match:
        return None
    unit = (match[2] or "B").upper()
    factor = {"B": 1, "BYTES": 1, "KB": 1024, "MB": 1024**2, "GB": 1024**3, "TB": 1024**4}[unit]
    return int(float(match[1].replace(",", "")) * factor)


def mac_memory(pid):
    total = int(command("/usr/sbin/sysctl", "-n", "hw.memsize"))
    used, compressed = parse_vm_stat(command("/usr/bin/vm_stat"))
    rss = int(command("/bin/ps", "-o", "rss=", "-p", str(pid))) * 1024
    swap = parse_swap(command("/usr/sbin/sysctl", "-n", "vm.swapusage"))
    try:
        footprint = parse_footprint(command("/usr/bin/footprint", "--noCategories", "-f", "bytes", "-p", str(pid)))
    except (OSError, subprocess.SubprocessError):
        footprint = None
    try:
        level = command("/usr/sbin/sysctl", "-n", "kern.memorystatus_vm_pressure_level")
        pressure = {"1": "normal", "2": "warning", "4": "critical"}.get(level)
    except (OSError, subprocess.SubprocessError):
        pressure = None
    return dict(process_rss_bytes=rss, process_footprint_bytes=footprint,
                system_total_bytes=total, system_used_bytes=min(total, used),
                system_available_bytes=max(0, total - used), compressed_bytes=compressed,
                swap_used_bytes=swap, pressure=pressure, method="macOS approximate occupied physical RAM excluding file cache")


def linux_memory(pid):
    def values(path):
        return {key: int(value) * 1024 for key, value in re.findall(
            r"^(\w+):\s*(\d+)\s*kB", Path(path).read_text(), re.M)}
    system = values("/proc/meminfo")
    process = values(f"/proc/{pid}/status")
    total, available = system["MemTotal"], system["MemAvailable"]
    return dict(process_rss_bytes=process["VmRSS"], system_total_bytes=total,
                system_used_bytes=total - available, system_available_bytes=available,
                compressed_bytes=None, swap_used_bytes=system["SwapTotal"] - system["SwapFree"],
                pressure=None, method="Linux MemAvailable and VmRSS")


def windows_memory(pid):
    class Status(ctypes.Structure):
        _fields_ = [("length", ctypes.c_uint32), ("load", ctypes.c_uint32)] + [
            (name, ctypes.c_uint64) for name in ("total", "available", "commit_limit", "commit_available",
                                               "virtual_total", "virtual_available", "extended")]

    class Counters(ctypes.Structure):
        _fields_ = [("size", ctypes.c_uint32), ("faults", ctypes.c_uint32)] + [
            (name, ctypes.c_size_t) for name in ("peak_rss", "rss", "peak_paged", "paged",
                                               "peak_nonpaged", "nonpaged", "commit", "peak_commit", "private")]

    kernel = ctypes.WinDLL("kernel32", use_last_error=True)
    psapi = ctypes.WinDLL("psapi", use_last_error=True)
    kernel.GlobalMemoryStatusEx.argtypes = [ctypes.POINTER(Status)]
    kernel.GlobalMemoryStatusEx.restype = ctypes.c_int
    kernel.OpenProcess.argtypes = [ctypes.c_uint32, ctypes.c_int, ctypes.c_uint32]
    kernel.OpenProcess.restype = ctypes.c_void_p
    kernel.CloseHandle.argtypes = [ctypes.c_void_p]
    kernel.CloseHandle.restype = ctypes.c_int
    psapi.GetProcessMemoryInfo.argtypes = [ctypes.c_void_p, ctypes.POINTER(Counters), ctypes.c_uint32]
    psapi.GetProcessMemoryInfo.restype = ctypes.c_int
    status = Status()
    status.length = ctypes.sizeof(status)
    if not kernel.GlobalMemoryStatusEx(ctypes.byref(status)):
        raise OSError(ctypes.get_last_error())
    handle = kernel.OpenProcess(0x0400 | 0x0010, False, pid)
    if not handle:
        raise OSError(ctypes.get_last_error())
    counters = Counters()
    counters.size = ctypes.sizeof(counters)
    try:
        if not psapi.GetProcessMemoryInfo(handle, ctypes.byref(counters), counters.size):
            raise OSError(ctypes.get_last_error())
    finally:
        kernel.CloseHandle(handle)
    # Windows commit 並非已寫入磁碟的 Swap，不以 commit 冒充 Swap。
    return dict(process_rss_bytes=counters.rss, system_total_bytes=status.total,
                system_used_bytes=status.total - status.available, system_available_bytes=status.available,
                compressed_bytes=None, swap_used_bytes=None, pressure=None,
                method="Windows physical available RAM and process working set")


def snapshot(pid):
    try:
        reader = {"Darwin": mac_memory, "Linux": linux_memory, "Windows": windows_memory}[platform.system()]
        return dict(time_unix=time.time(), **reader(pid))
    except Exception as error:
        return dict(time_unix=time.time(), error=type(error).__name__)


def summarize(samples):
    good = [s for s in samples if "error" not in s]
    result = dict(samples=len(samples), errors=len(samples) - len(good))
    for source, target, aggregate in (
        ("process_rss_bytes", "peak_process_rss_bytes", max),
        ("process_footprint_bytes", "peak_process_footprint_bytes", max),
        ("system_used_bytes", "peak_system_used_bytes", max),
        ("system_available_bytes", "min_system_available_bytes", min),
        ("compressed_bytes", "peak_compressed_bytes", max)):
        values = [s[source] for s in good if s.get(source) is not None]
        result[target] = aggregate(values) if values else None
    fractions = [s["system_available_bytes"] / s["system_total_bytes"] for s in good
                 if s.get("system_total_bytes") and s.get("system_available_bytes") is not None]
    result["min_available_fraction"] = min(fractions) if fractions else None
    swaps = [s["swap_used_bytes"] for s in good if s.get("swap_used_bytes") is not None]
    result["swap_growth_bytes"] = max(0, max(swaps) - swaps[0]) if swaps else None
    result["pressure_warning"] = any(s.get("pressure") in ("warning", "critical") for s in good)
    result["pressure_critical"] = any(s.get("pressure") == "critical" for s in good)
    result["pressure_observed"] = any(s.get("pressure") is not None for s in good)
    return result
