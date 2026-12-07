//! Launch-plan evaluation.
//!
//! The host can prove what is missing. It cannot launch anything, so `ready`
//! is always false. A future loader may flip it only with a real Wine build and
//! a recorded test on a physical, unrooted ARM64 device.

use serde::{Deserialize, Serialize};

use crate::host::{probe, HostProbe};

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct EngineRequest {
    pub file_architecture: String,
    pub file_format: String,
    pub required_abi: String,
    pub device_abi: String,
    pub android_sdk: i32,
    pub installed_engine: Option<String>,
    pub signed_package: bool,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct EngineStep {
    pub title: String,
    pub detail: String,
    pub available: bool,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct EnginePlan {
    pub ready: bool,
    pub engine: String,
    pub engine_version: String,
    pub host: Option<HostProbe>,
    pub reasons: Vec<String>,
    pub steps: Vec<EngineStep>,
}

fn step(title: &str, detail: &str, available: bool) -> EngineStep {
    EngineStep {
        title: title.to_string(),
        detail: detail.to_string(),
        available,
    }
}

/// Evaluates the request against this host. Every path returns `ready: false`:
/// there is no loader in this crate.
pub fn evaluate(request: &EngineRequest) -> EnginePlan {
    let host = probe();
    let mut reasons = Vec::new();

    if request.device_abi != request.required_abi {
        reasons.push(format!(
            "Device ABI {} does not match the required {}.",
            request.device_abi, request.required_abi
        ));
    }
    if request.android_sdk < 26 {
        reasons.push(format!(
            "Android API {} is below the supported minimum of 26.",
            request.android_sdk
        ));
    }
    if request.installed_engine.is_none() {
        reasons.push("No runtime engine package is installed.".to_string());
    }
    if !request.signed_package {
        reasons.push(
            "No installed package has a signature verified against a pinned key."
                .to_string(),
        );
    }

    let arch = request.file_architecture.to_ascii_lowercase();
    if arch.contains("x86-64") || arch.contains("amd64") {
        reasons.push(
            "The file is x86-64. No CPU translator such as Box64 or FEX is integrated."
                .to_string(),
        );
    } else if arch.contains("x86") || arch.contains("i386") || arch.contains("i686") {
        reasons.push(
            "The file is 32-bit x86. No 32-bit CPU path is integrated.".to_string(),
        );
    } else if arch.contains("arm64") || arch.contains("aarch64") {
        reasons.push(
            "ARM64 Windows code needs no translation, but no Win32 API layer exists."
                .to_string(),
        );
    } else {
        reasons.push(format!(
            "File architecture \"{}\" has no execution path in this host.",
            request.file_architecture
        ));
    }

    reasons.push(format!(
        "This host has no loader. The plan evaluator refuses to start {} {}.",
        request.file_format, request.file_architecture
    ));

    let steps = vec![
        step(
            "Host probe",
            "Kernel facts read from uname and /proc.",
            true,
        ),
        step(
            "Windows API layer",
            "Wine or an equivalent Win32 implementation is not built into this host.",
            false,
        ),
        step(
            "CPU translation",
            "No x86 interpreter, Box64 or FEX is integrated.",
            arch.contains("arm64") || arch.contains("aarch64"),
        ),
        step(
            "Runtime engine package",
            "A verified engine package must be installed before a loader can start.",
            request.installed_engine.is_some(),
        ),
        step(
            "Package signatures",
            "Manifest signatures are Ed25519 and are verified against pinned keys.",
            request.signed_package,
        ),
        step(
            "Device acceptance test",
            "No physical, unrooted ARM64 device test has been recorded for this build.",
            false,
        ),
    ];

    EnginePlan {
        // No loader exists. Returning true here would fabricate compatibility.
        ready: false,
        engine: crate::ENGINE_NAME.to_string(),
        engine_version: crate::ENGINE_VERSION.to_string(),
        host: Some(host),
        reasons,
        steps,
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn request(architecture: &str, engine: Option<&str>) -> EngineRequest {
        EngineRequest {
            file_architecture: architecture.to_string(),
            file_format: "PE32+".to_string(),
            required_abi: "arm64-v8a".to_string(),
            device_abi: "arm64-v8a".to_string(),
            android_sdk: 35,
            installed_engine: engine.map(|v| v.to_string()),
            signed_package: true,
        }
    }

    #[test]
    fn never_ready_without_a_loader() {
        let plan = evaluate(&request("ARM64", Some("wine-arm64")));
        assert!(!plan.ready);
        assert!(!plan.reasons.is_empty());
    }

    #[test]
    fn x86_requests_mention_translation() {
        let plan = evaluate(&request("x86-64", None));
        assert!(plan.reasons.iter().any(|r| r.contains("CPU translator")));
        assert!(plan.reasons.iter().any(|r| r.contains("No runtime engine")));
    }

    #[test]
    fn abi_mismatch_is_reported() {
        let mut bad = request("ARM64", None);
        bad.device_abi = "armeabi-v7a".to_string();
        let plan = evaluate(&bad);
        assert!(plan.reasons.iter().any(|r| r.contains("does not match")));
    }

    #[test]
    fn plan_serializes_camel_case_and_keeps_the_api_layer_missing() {
        let plan = evaluate(&request("ARM64", Some("wine-arm64")));
        let json = serde_json::to_string(&plan).unwrap();
        assert!(json.contains("\"engineVersion\""));
        assert!(json.contains("\"ready\":false"));
        let api = plan
            .steps
            .iter()
            .find(|s| s.title == "Windows API layer")
            .unwrap();
        assert!(!api.available, "no API layer exists, so this step must stay missing");
        let cpu = plan
            .steps
            .iter()
            .find(|s| s.title == "CPU translation")
            .unwrap();
        assert!(cpu.available, "ARM64 needs no translator");
    }
}
