//! DirectRun engine host.
//!
//! This crate reports host facts and evaluates a launch plan. It contains no
//! Windows loader, no Wine layer and no CPU translator, so every plan it
//! produces refuses execution.

pub mod host;
pub mod plan;

mod jni_bridge;

pub use host::{probe, HostProbe};
pub use plan::{evaluate, EnginePlan, EngineRequest, EngineStep};

pub const ENGINE_NAME: &str = "directrun-rust-host";
pub const ENGINE_VERSION: &str = env!("CARGO_PKG_VERSION");
