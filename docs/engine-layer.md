# Rust engine host (Phase 4 groundwork)

The `rust/engine` crate is a host probe, a launch-plan evaluator, a PE image
inspector and a dry-run image mapper. It exists to make the next phase testable
without pretending it is finished.

**It does not execute anything.** The inspector parses a PE image and validates
its layout; the mapper copies the image into bounded read/write anonymous
memory, applies base relocations, reads the entry bytes and unmaps it. The
mapping is never made executable and no import is resolved. There is no Wine
build, no CPU translator and no display bridge in this crate. Every plan it
returns has `ready: false`.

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
- Inspects a PE image from an open, read-only file descriptor: DOS/COFF/optional
  headers for PE32 and PE32+, the section table, the base relocation blocks and
  the import descriptors. The report is described below.
- Maps a dry-run image from the same descriptor: headers and section raw data
  into anonymous read/write memory, DIR64 relocations with the mapping delta,
  import DLL names and function counts, and the first entry-point words. The
  mapping is unmapped before the report is returned.
- Exposes four JNI entry points to Kotlin. All return JSON or null; none throws.

## Contract

Kotlin: `dev.directrun.core.engine.NativeEngine` in
`android/app/src/main/java/dev/directrun/core/engine/EnginePlan.kt`.

| Kotlin method | Rust symbol |
| --- | --- |
| `NativeEngine.nativeProbe()` | `Java_dev_directrun_core_engine_NativeEngine_nativeProbe` |
| `NativeEngine.nativePlan(json)` | `Java_dev_directrun_core_engine_NativeEngine_nativePlan` |
| `NativeEngine.nativeLoad(fd)` | `Java_dev_directrun_core_engine_NativeEngine_nativeLoad` |
| `NativeEngine.nativeDryRun(fd)` | `Java_dev_directrun_core_engine_NativeEngine_nativeDryRun` |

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

## PE image loader groundwork

`loader.rs` reads at most 64 MiB from an open descriptor with `fstat` + `pread`
(the descriptor offset is untouched), then parses with checked little-endian
reads only. It refuses more than 96 sections and images above 256 MiB, and it
validates every section's raw range and file alignment, the image size, the
entry RVA, each relocation block, the relocation types (ARM64 accepts only
`ABSOLUTE` and `DIR64`) and each import descriptor's DLL name. A malformed file
returns `parsed: false` with an error instead of panicking.

```json
{
  "parsed": true,
  "error": null,
  "machine": "ARM64",
  "format": "PE32+",
  "imageBase": 5368709120,
  "entryPoint": 4096,
  "imageSize": 8192,
  "sectionCount": 1,
  "relocationCount": 1,
  "importedDllCount": 1,
  "layoutAccepted": true,
  "reasons": []
}
```

`layoutAccepted` is true only for an ARM64 image whose structure passed every
check, including a present base relocation directory. It is a structure result,
never a compatibility claim. x86-64, x86 and unknown machines
get `layoutAccepted: false` and a reason naming the missing CPU path; every
other layout defect adds its own reason. The report is stored with the analysis
and shown on the readiness screen, where the "PE image layout" check and loader
card state that the layout pass alone executes nothing.

## In-memory image dry run

`mapper.rs` runs only when the loader accepted an ARM64 layout. It reserves one
anonymous mapping with `mmap(PROT_READ | PROT_WRITE, MAP_PRIVATE | MAP_ANONYMOUS)`
and never adds `PROT_EXEC`. It copies the headers and each section's raw data,
leaves the untouched pages zero-filled, applies every `DIR64` base relocation
with `delta = mapping_address - preferred_image_base`, walks each import
descriptor's thunk array for a bounded function count and DLL name list, and
reads up to four 32-bit words at the entry RVA. It then `munmap`s the mapping
before returning. The report carries `discarded: true` only after that release.

Bounds: 128 MiB mapped image, 4096 imported functions per descriptor walk, 32
reported DLL names, 16 entry bytes. The loader's 256 MiB / 96-section / 64 MiB
read caps still apply first. A malformed block, an out-of-image relocation
target, an unsupported relocation type or an unreadable import name fails the
build instead of producing a partial image.

```json
{
  "built": true,
  "error": null,
  "machine": "ARM64",
  "preferredBase": 5368709120,
  "baseAddress": 140234567890000,
  "relocationDelta": 139719288137040,
  "imageSize": 8192,
  "headersCopied": 512,
  "sectionsCopied": 1,
  "bytesCopied": 512,
  "zeroFilledBytes": 7168,
  "relocationsApplied": 1,
  "importDllCount": 1,
  "importFunctionCount": 0,
  "importDlls": ["KERNEL32.dll"],
  "importsTruncated": false,
  "entryPoint": 4096,
  "entryBytes": 16,
  "entryWords": [0, 0, 0, 0],
  "discarded": true,
  "reasons": []
}
```

This proves the mapping, copy and relocation arithmetic on the device. It does
**not** prove that the code runs: imports are still unresolved, no Windows API
exists, no thread is created, and nothing is decoded or executed. x86-64 and
x86 files return `built: false` with a reason naming the missing CPU path.

## Build

CI builds it twice:

1. `rust-engine` job — `cargo test` on the Linux host (probe and evaluator
   unit tests, plus loader and mapper tests over generated PE fixtures: an
   ARM64 PE32+ image, a PE32 image, an x86-64 image, a truncated file, an
   out-of-range section, an unsupported relocation type, a relocated u64 read
   back from the buffer, thunk counting, a refused oversized image, and a
   deterministic malformed-input sweep that asserts no panic).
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

The loader and dry-run mapper close none of these gates; they inspect, copy and
discard an image but never resolve an import or transfer control.

1. A reproducible Wine/ARM64 build (or an honest subset) that can be licensed
   and shipped.
2. A CPU translator for x86 and x86-64 files, or an explicit decision to accept
   ARM64-only Windows applications.
3. A display, input and audio bridge for GUI applications.
4. A recorded pass on a physical, unrooted ARM64 device. The evaluator's
   "Device acceptance test" step stays unavailable until such a record exists.

Signature verification for runtime packages is no longer a gate: `v0.3` verifies
Ed25519 manifest signatures against pinned keys before install, so "signed" is a
fact rather than a declaration. It does not make a package safe, only
attributable.

Only then may `ready` become true, and only for a request the host can actually
serve.
