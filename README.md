# DirectRun

DirectRun is an Android application intended to run compatible Windows
applications locally on ARM64 Android devices, without root, cloud execution, or
a full Windows virtual machine.

**Current milestone: v0.3 — executable analyzer, signed runtime packages, and
run-readiness preflight.** This is still not a Windows runtime. DirectRun does
not execute imported files and never reports an execution result that did not
happen. Wine, CPU translation, graphics translation, and application windows
remain later milestones (see `DirectRun_TODO_and_Implementation_Plan_v0.1.txt`).

## What v0.3 does

- Normal Android app (Kotlin, Jetpack Compose), minSdk 26, ARM64 only.
- Imports an `.exe` through the Storage Access Framework. No broad storage
  permission, no root. Network access is limited to explicit HTTPS package
  downloads.
- Native C++ PE parser behind JNI:
  - DOS/PE signature validation, strict bounds checks.
  - PE32 / PE32+ detection.
  - x86, x86-64, and ARM64 architecture detection.
  - Subsystem, image base, section metadata.
  - Static import directory: DLL names and named imports.
  - Graceful failure on malformed or truncated files.
- Persistent inspection library (up to 30 reports) with search, filters, delete,
  clear-history, and JSON export. Only parsed metadata is stored; the selected
  executable is never copied into history.
- Versioned `.drp` runtime packages (`directrun.runtime-package/v1`):
  - ZIP with `manifest.json` and exactly the declared component files.
  - Schema, id/version, ABI, API-level and size validation.
  - Path-traversal, absolute-path, reserved-name and duplicate rejection.
  - SHA-256 and exact-size verification per component.
  - Staging directory plus atomic rename into app-private storage.
  - Active/previous pointers, rollback, integrity re-check, and cleanup.
  - Ed25519 signatures verified against public keys pinned in the build.
    Installation requires a signature that verifies; "declared but unverified"
    is never treated as trust.
  - Declared dependencies with optional minimum versions, resolved against
    installed packages before install.
  - HTTPS-only download with `.part` resume, cancellation, and a size cap.
    See `docs/signature-scheme.md` and `tools/drp-sign/`.
- **Run EXE** entry point that opens a conservative readiness preflight. It
  lists real blockers (no Wine API layer, no CPU translator, no display or
  console bridge) and keeps the Start button disabled. The screen explicitly
  states that no process was created. See `docs/runtime-package-format.md` and
  `docs/decisions.md`.
- **Phase 4 groundwork — Rust engine host** (`rust/engine`, built to
  `libdirectrun_engine.so`): reads kernel facts through JNI, evaluates a launch
  plan that always refuses, inspects PE layout from the open descriptor
  (headers, sections, base relocations, imports), and dry-runs image
  construction in bounded read/write anonymous memory. The dry run copies the
  headers and sections, applies DIR64 relocations, records import DLLs and the
  entry bytes, then unmaps the image. The loader and mapper reports are stored
  with each analysis and shown on the readiness screen; `layoutAccepted` and
  `built` are structure results only. No mapping is executable, no import is
  resolved, and nothing executes. See `docs/engine-layer.md`.
- Device capability report from documented Android APIs: ABI, CPU, RAM, OpenGL
  ES version, Vulkan feature flags, storage, thermal status.
- Diagnostics JSON export that excludes file names and package bytes.
- Native unit tests (ASan/UBSan and mutation tests) plus JVM unit tests for the
  JSON parser, manifest validator, and package verifier.

## UI

Four tabs (Home, Library, Runtime, Settings) plus full-screen overlays for
inspection, analysis detail, run readiness, and the device report. The analysis
detail screen has Overview, Sections, Imports, and Notes tabs. Components are in
`ui/Components.kt`; colours, type and shape tokens are in `ui/Theme.kt`.

The UI uses the **Dusk** theme: dark slate paper, smoked-glass panels with a lit
top edge, bundled Wix Madefor type, tabular figures, ruled ledger rows and
sentence-case status words. The design record, including the Hallmark floor and
its native-Android waivers, is in `docs/design-dusk.md`.

The Run EXE button is intentionally visible. Leaving it out would hide the
product's central limitation; showing a disabled fake launcher would be worse.
It opens the readiness checklist instead.

## Repository layout

```
android/               Gradle project (Gradle 8.9, AGP 8.7.3, Kotlin 2.0.21)
  app/src/main/java/dev/directrun/
    core/pe/           JNI wrapper and result models
    core/crypto/       Ed25519 verification (RFC 8032)
    core/engine/       Rust host JNI wrapper, probe, plan and loader models
    core/analysis/     Persisted inspection reports
    core/device/       Documented-API device report
    core/readiness/    Conservative run preflight
    core/runtime/      .drp manifest, signature verifier, dependencies,
                       package store and HTTPS downloader
    core/diagnostics/  Diagnostics and analysis JSON export
    core/util/         Formatting helpers
    ui/                Compose screens and shared components
  app/src/test/        JVM unit tests (no Android device required)
native/
  pe_parser/           Portable C++17 PE parser + host tests
  jni/                 Android JNI boundary (JSON response)
  CMakeLists.txt       Android shared library and host test targets
rust/engine/           Host probe, launch-plan evaluator, PE inspector and dry-run mapper (cdylib + JNI)
tools/drp-sign/        Offline Ed25519 manifest signer and its tests
tools/drp-pack/        Staged-directory `.drp` package builder and tests
tools/fixtures/windows-arm64/
                       Minimal console fixture compiled for Windows ARM64 in CI
.github/workflows/     CI: native tests, Rust engine tests, signer/packer tests, fixture, JVM tests, APK build
docs/                  Engineering notes, design record, package format
```

The PE parser core has no Android dependencies, so it is tested on a normal
Linux host with sanitizers in CI. The JVM test sources avoid Android stubs; the
manifest parser, archive verifier, and JSON response parser are plain Kotlin.

## Building and testing

GitHub Actions is the authoritative build environment. Every push and pull
request runs:

1. `native-tests` — configures `native/` with CMake, builds the parser tests with
   AddressSanitizer + UBSan, and runs CTest.
2. `rust-engine` — `cargo test` for the host probe, plan evaluator, PE loader
   inspector and dry-run mapper on Linux.
3. `signer-tests` — runs the `tools/drp-sign` unit tests, including the RFC 8032
   vectors and the committed cross-language signature fixture.
4. `packer-tests` — runs the `tools/drp-pack` builder tests, covering manifest
   generation, reproducible signed archives, staging safety and limit checks.
5. `windows-fixture` — compiles `tools/fixtures/windows-arm64/hello-console.c`
   with pinned llvm-mingw 20230614, checks the PE32+ ARM64 console headers, and
   uploads `hello-console.exe` for deliberate device testing.
6. `android` — installs Android SDK 35, build-tools 35.0.0, NDK
   27.0.12077973, CMake 3.22.1, Gradle 8.9, cross-builds the Rust engine with
   `cargo-ndk` for `arm64-v8a`, runs `:app:testDebugUnitTest`, builds
   `:app:assembleDebug`, and uploads `app-debug.apk` as an artifact. Unit-test
   reports are uploaded on failure.

Local host parser test (no Android SDK or Gradle required):

```bash
cmake -S native -B native-build -DCMAKE_BUILD_TYPE=Debug -DDIRECTRUN_SANITIZE=ON
cmake --build native-build --parallel
ctest --test-dir native-build --output-on-failure
```

Local Android build (or Android Studio): JDK 17, Android SDK 35, NDK
`27.0.12077973`, CMake `3.22.1`, Gradle 8.9. No Gradle wrapper is committed, so
use an installed Gradle 8.9
(`cd android && gradle :app:testDebugUnitTest :app:assembleDebug`). The CI
workflow pins the same versions.

## Security properties of v0.3

- Imported executables and packages are untrusted input. The PE parser only
  reads bytes. The dry-run mapper copies a bounded image into anonymous
  read/write memory, applies base relocations, reads the entry bytes and
  unmaps it; it never sets `PROT_EXEC`, resolves an import, creates a thread or
  transfers control.
- All PE offsets and lengths are bounds-checked and capped (96 sections, bounded
  import tables and name lengths).
- Package import is ZIP-only. The manifest is read first, the archive may
  contain no undeclared files, and every path is confined to the staging
  directory.
- Component files are streamed into place and checked against both declared
  size and SHA-256. A failed check aborts installation and removes staging.
- A package installs only when its Ed25519 signature verifies against a public
  key pinned in the build. A signature block by itself is never trusted, and
  release builds reject packages signed only with the published development key.
- Downloaded packages must come over HTTPS (redirects are re-checked), and an
  interrupted download resumes from a `.part` file rather than silently
  restarting or accepting a truncated file.
- Installed packages live under app-private `files/`, never on shared storage.
- The only permission is `INTERNET`, used for explicit package downloads. There
  is no background network activity.
- The analyzer and package manager are not sandboxes and do not make a malicious
  file safe; they report metadata, integrity, and authenticity of the manifest.

## Known limitations

- No Windows execution engine, CPU translator, graphics layer, audio, or input
  bridge. Run is blocked by design.
- The PE loader inspector reads at most 64 MiB and validates structure. The
  dry run maps at most 128 MiB of non-executable anonymous memory, applies
  relocations and discards it; it resolves no import and executes no
  instruction.
- Static imports only: `LoadLibrary` / `GetProcAddress` dependencies are
  invisible.
- Cancelling an analysis hides the result; the native read finishes in the
  background because JNI calls are not interrupted mid-read.
- Package signatures are verified against pinned keys before installation.
  Integrity alone is not authenticity.
- Packages can be imported locally (SAF) or downloaded over HTTPS with `.part`
  resume and cancellation.
- ARM64 only (`arm64-v8a`); 32-bit x86 execution is a separate later milestone.

## Next milestone

Phase 4 is in progress. A branch-only Wine 11.0 Bionic ARM64 cross-build spike
linked the Android loader, server, Unix `ntdll`, Windows ARM64 `ntdll.dll` and
a minimal console fixture, and a staged `.drp` builder plus the fixture are now
in the main CI. No Windows program has been executed yet. The next gate is a
controlled launch of the console fixture on a physical, unrooted ARM64 device,
followed by a minimal GUI test and, for x86/x64 inputs, a CPU translator. Only
after that passes may the readiness evaluator return an unblocked launch. Until
then, Run stays a diagnostic checklist.

## Licenses

See `LICENSES.md`. The PE parser and test fixtures are original code; test PE
images are generated at runtime, so no third-party executables are stored here.
