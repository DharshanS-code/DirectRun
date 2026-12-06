//! DirectRun engine host.
//!
//! This crate reports host facts, evaluates a launch plan, inspects PE image
//! layout and constructs a bounded, non-executable image in memory to prove the
//! loader path. It contains no Wine layer and no CPU translator, so every plan
//! it produces refuses execution.

pub mod host;
pub mod loader;
pub mod mapper;
pub mod plan;

#[cfg(test)]
mod test_support;

mod jni_bridge;

pub use host::{probe, HostProbe};
pub use loader::{inspect_bytes, inspect_fd, LoadReport};
pub use mapper::{dry_run_bytes, dry_run_fd, ImageReport};
pub use plan::{evaluate, EnginePlan, EngineRequest, EngineStep};

pub const ENGINE_NAME: &str = "directrun-rust-host";
pub const ENGINE_VERSION: &str = env!("CARGO_PKG_VERSION");
