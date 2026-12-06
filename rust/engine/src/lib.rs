//! DirectRun engine host.
//!
//! This crate reports host facts, evaluates a launch plan and inspects PE image
//! layout. It maps nothing, contains no Wine layer and no CPU translator, so
//! every plan it produces refuses execution.

pub mod host;
pub mod loader;
pub mod plan;

mod jni_bridge;

pub use host::{probe, HostProbe};
pub use loader::{inspect_bytes, inspect_fd, LoadReport};
pub use plan::{evaluate, EnginePlan, EngineRequest, EngineStep};

pub const ENGINE_NAME: &str = "directrun-rust-host";
pub const ENGINE_VERSION: &str = env!("CARGO_PKG_VERSION");
