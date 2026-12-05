# Rust engine host (Phase 4 groundwork)

The `rust/engine` crate is a host probe and a launch-plan evaluator. It exists
to make the next phase testable without pretending it is finished.

**It does not execute anything.** There is no Windows loader, no Wine build, no
CPU translator and no display bridge in this crate. Every plan it returns has
`ready: false`.

## What it does

- Reads kernel facts with `uname`, `sysconf(_SC_PAGESIZE)` and `/proc`:
  architecture, kernel release, page size, CPU count, `Seccomp` mode,
  `NoNewPrivs`, ASIMD support, `MemTotal`, and the crate version.
- Evaluates a launch request against those facts and returns a list of reasons
  and ordered steps. Steps report `available` only when the fact is actually
  present: host probe, API layer (never), CPU translation (only if the file is
  already ARM64 and a translator is genuinely unnecessary — the API layer stays
  false), runtime package (installed or not), signatures (verified or not),
  physical-device acceptance test (never recorded in this build).
- Exposes two JNI entry points to Kotlin. Both return JSON or null; neither
  throws.

## Contract

Kotlin: `dev.directrun.core.engine.NativeEngine` in
`android/app/src/main/java/dev/directrun/core/engine/EnginePlan.kt`.

| Kotlin method | Rust symbol |
| --- | --- |
| `NativeEngine.nativeProbe()` | `Java_dev_directrun_core_engine_NativeEngine_nativeProbe` |
| `NativeEngine.nativePlan(json)` | `Java_dev_directrun_core_engine_NativeEngine_nativePlan` |

JSON is camelCase on both sides (`#[serde(rename_all = "camelCase")]`):

```json
{
  "ready": false,
  "engine": "directrun-rust-host",
  "engineVersion": "0.1.0",
  "host": {
    "architecture": "aarch64",
    "kernel": "6.1.0",
    "pageSize": 4096,
    "cpuCores": 8,
    "seccompMode": 2,
    "noNewPrivs": true,
    "hasFpAsimd": true,
    "memTotalKb": 7825312,
    "engineVersion": "0.1.0"
  },
  "reasons": ["..."],
  "steps": [{ "title": "...", "detail": "...", "available": false }]
}
```

If the shared library is missing, `NativeEngine` swallows the load failure and
returns null. Settings shows "Probe unavailable" and the readiness screen keeps
every blocker in place. A missing library never turns into a fabricated pass.

## Build

CI builds it twice:

1. `rust-engine` job — `cargo test` on the Linux host (probe and evaluator
   unit tests, including "never ready without a loader").
2. `android` job — installs the `aarch64-linux-android` target and
   `cargo-ndk 3.5.4`, builds `--release`, and writes
   `android/app/src/main/jniLibs/arm64-v8a/libdirectrun_engine.so` before the
   Gradle build packages it.

```bash
# equivalent local command, requires NDK 27.0.12077973
cd rust/engine
export ANDROID_NDK_HOME="$ANDROID_SDK_ROOT/ndk/27.0.12077973"
cargo ndk -t arm64-v8a -o ../../android/app/src/main/jniLibs build --release
```

No Gradle build is run in this repository's development terminal; GitHub
Actions is authoritative.

## What Phase 4 still needs

1. A reproducible Wine/ARM64 build (or an honest subset) that can be licensed
   and shipped.
2. A CPU translator for x86 and x86-64 files, or an explicit decision to accept
   ARM64-only Windows applications.
3. A display, input and audio bridge for GUI applications.
4. A recorded pass on a physical, unrooted ARM64 device. The evaluator's
   "Device acceptance test" step stays unavailable until such a record exists.
5. Signature verification for runtime packages, so "signed" is a fact rather
   than a declaration.

Only then may `ready` become true, and only for a request the host can actually
serve.
