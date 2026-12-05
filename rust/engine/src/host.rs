//! Kernel facts read with uname, sysconf and /proc. These are reported as
//! facts, never as a compatibility promise.

use serde::Serialize;
use std::fs;

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct HostProbe {
    pub architecture: String,
    pub kernel: String,
    pub page_size: i32,
    pub cpu_cores: usize,
    pub seccomp_mode: i32,
    pub no_new_privs: bool,
    pub has_fp_asimd: bool,
    pub mem_total_kb: u64,
    pub engine_version: String,
}

pub fn probe() -> HostProbe {
    let (architecture, kernel) = uname_fields();
    HostProbe {
        architecture,
        kernel,
        page_size: page_size(),
        cpu_cores: std::thread::available_parallelism()
            .map(|n| n.get())
            .unwrap_or(0),
        seccomp_mode: status_value("Seccomp:").unwrap_or(0),
        no_new_privs: status_value("NoNewPrivs:").unwrap_or(0) == 1,
        has_fp_asimd: cpu_has_asimd(),
        mem_total_kb: mem_total_kb(),
        engine_version: crate::ENGINE_VERSION.to_string(),
    }
}

#[cfg(unix)]
fn uname_fields() -> (String, String) {
    // SAFETY: uname writes into a zeroed, correctly sized utsname for this platform.
    let mut info: libc::utsname = unsafe { std::mem::zeroed() };
    if unsafe { libc::uname(&mut info) } != 0 {
        return ("unknown".to_string(), "unknown".to_string());
    }
    (
        c_array(&info.machine),
        c_array(&info.release),
    )
}

#[cfg(not(unix))]
fn uname_fields() -> (String, String) {
    (std::env::consts::ARCH.to_string(), "unknown".to_string())
}

#[cfg(unix)]
fn c_array(raw: &[libc::c_char]) -> String {
    let bytes: Vec<u8> = raw
        .iter()
        .take_while(|c| **c != 0)
        .map(|c| *c as u8)
        .collect();
    String::from_utf8_lossy(&bytes).into_owned()
}

#[cfg(unix)]
fn page_size() -> i32 {
    // SAFETY: sysconf has no memory-safety preconditions.
    unsafe { libc::sysconf(libc::_SC_PAGESIZE) as i32 }
}

#[cfg(not(unix))]
fn page_size() -> i32 {
    0
}

fn status_value(key: &str) -> Option<i32> {
    let status = fs::read_to_string("/proc/self/status").ok()?;
    status.lines().find_map(|line| {
        let (name, value) = line.split_once(':')?;
        if name == key {
            value.trim().parse().ok()
        } else {
            None
        }
    })
}

fn cpu_has_asimd() -> bool {
    fs::read_to_string("/proc/cpuinfo")
        .map(|info| {
            info.lines().any(|line| {
                line.to_ascii_lowercase().contains("features") && line.contains("asimd")
            })
        })
        .unwrap_or(false)
}

fn mem_total_kb() -> u64 {
    fs::read_to_string("/proc/meminfo")
        .ok()
        .and_then(|info| {
            info.lines().find_map(|line| {
                let rest = line.strip_prefix("MemTotal:")?;
                rest.split_whitespace().next()?.parse().ok()
            })
        })
        .unwrap_or(0)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn probe_reports_real_values() {
        let probe = probe();
        assert!(!probe.architecture.is_empty());
        assert!(!probe.kernel.is_empty());
        assert!(probe.page_size > 0);
        assert_eq!(probe.engine_version, crate::ENGINE_VERSION);
    }

    #[test]
    fn probe_serializes_camel_case() {
        let json = serde_json::to_string(&probe()).unwrap();
        assert!(json.contains("\"pageSize\""));
        assert!(json.contains("\"engineVersion\""));
    }
}
