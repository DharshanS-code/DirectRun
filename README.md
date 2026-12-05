# DirectRun

DirectRun is an Android application intended to run compatible Windows
applications locally on ARM64 Android devices, without root, cloud execution, or
a full Windows virtual machine.

**Current milestone: v0.1 — Android executable analyzer and pipeline
foundation.** This is not a Windows runtime. DirectRun does not execute imported
files. Wine, CPU translation, graphics translation, and application windows are
later milestones (see `DirectRun_TODO_and_Implementation_Plan_v0.1.txt`).

## What v0.1 does

- Normal Android app (Kotlin, Jetpack Compose), minSdk 26, ARM64 only.
- Imports an `.exe` through the Storage Access Framework. No broad storage
  permission, no root, no network dependency at runtime.
- Native C++ PE parser behind JNI:
  - DOS/PE signature validation.
  - COFF and optional header parsing with strict bounds checks.
  - PE32 / PE32+ detection.
  - x86, x86-64, and ARM64 architecture detection.
  - Subsystem, image base, section metadata.
  - Static import directory: DLL names, named imports, ordinal imports.
  - Graceful failure on malformed or truncated files.
- UI shows the analysis result, sections, imports, and warnings. Compatibility is
  always reported as **Not tested**; no invented percentages.
- Device capability report from documented Android APIs: ABI, CPU, RAM, OpenGL
  ES version, Vulkan feature flags, storage, thermal status.
- Native unit tests plus a deterministic mutation/fuzz test.

## Repository layout

```
android/               Gradle project (Gradle 8.9, AGP 8.7.3, Kotlin 2.0.21)
  app/src/main/java/dev/directrun/
    core/pe/           JNI wrapper and result models
    core/device/       Documented-API device report
    ui/                Compose screens
native/
  pe_parser/           Portable C++17 PE parser + host tests
  jni/                 Android JNI boundary (JSON response)
  CMakeLists.txt       Android shared library and host test targets
.github/workflows/     CI: native tests + debug APK build
docs/                  Engineering notes
```

The PE parser core has no Android dependencies, so it is tested on a normal
Linux host with sanitizers in CI.

## Building and testing

GitHub Actions is the authoritative build environment. Every push and pull
request runs:

1. `native-tests` — configures `native/` with CMake, builds the parser tests with
   AddressSanitizer + UBSan, and runs CTest.
2. `android` — installs Android SDK 35, build-tools 35.0.0, NDK
   27.0.12077973, CMake 3.22.1, Gradle 8.9, builds `:app:assembleDebug`, and
   uploads `app-debug.apk` as an artifact.

Local host parser test (no Android SDK or Gradle required):

```bash
cmake -S native -B native-build -DCMAKE_BUILD_TYPE=Debug -DDIRECTRUN_SANITIZE=ON
cmake --build native-build --parallel
ctest --test-dir native-build --output-on-failure
```

Local Android build (or Android Studio): JDK 17, Android SDK 35, NDK
`27.0.12077973`, CMake `3.22.1`, Gradle 8.9. No Gradle wrapper is committed, so
use an installed Gradle 8.9 (`cd android && gradle :app:assembleDebug`). The CI
workflow pins the same versions.

## Security properties of v0.1

- Imported files are untrusted input. The parser only reads bytes; it never maps
  or executes them.
- All offsets and lengths are bounds-checked against the real file size and
  capped (96 sections, bounded import tables and name lengths).
- The file is opened read-only through a content-resolver descriptor.
- No permissions, no cloud calls, no executable downloads.
- The analyzer is not a sandbox and does not make a malicious file safe; it only
  reports metadata.

## Known limitations

- Static imports only: `LoadLibrary` / `GetProcAddress` dependencies are
  invisible.
- Cancelling an analysis hides the result; the native read finishes in the
  background because JNI calls are not interrupted mid-read.
- Recent analyses are in-memory only and are lost when the process dies.
- Package manager, signed manifests, hash verification, exportable diagnostics,
  and Wine/CPU translation are not implemented yet.
- ARM64 only (`arm64-v8a`); 32-bit x86 execution is a separate later milestone.

## Next milestone

Per the plan's Phase 3: versioned package manifest schema, signature and hash
verification, private-storage package installation, rollback/cleanup, and tests
for corrupt/interrupted packages. Do not start Wine integration until the
analyzer and Android foundation are green in CI.

## Licenses

See `LICENSES.md`. The PE parser and test fixtures are original code; test PE
images are generated at runtime, so no third-party executables are stored here.
