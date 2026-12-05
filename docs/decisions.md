# v0.1 design decisions and limits

## Analyzer before runtime

The first milestone ships an analyzer and package-manager foundation, not a
Windows runtime. This produces a real, testable APK, validates the Kotlin/NDK
pipeline, and avoids claiming compatibility before any Wine execution test
exists on a physical unrooted ARM64 device.

## Portable parser core

`native/pe_parser` is plain C++17 with no Android dependencies. Android uses it
through `native/jni`, and CI builds the same sources as a host test binary with
AddressSanitizer and UBSan. Fuzz-style tests mutate a generated PE in memory; no
third-party executables are committed.

## JSON at the JNI boundary

The native analyzer returns a JSON string, parsed with Android's built-in
`org.json`. This keeps the boundary small and avoids hand-written JNI object
construction for a read-only report. All strings and numbers are produced from
validated, bounded data.

## Untrusted input rules

- Every read is bounds-checked against the real file size.
- Section and import counts, name lengths, and total symbols are capped.
- The analyzer never maps or executes the file and never trusts PE-declared
  offsets without validation.
- Static import analysis is explicitly presented as incomplete: dynamic
  `LoadLibrary`/`GetProcAddress` dependencies are not discovered.

## Build authority

GitHub Actions builds the APK and runs native tests. Termux/sandbox builds are
not the source of truth. The workflow pins Gradle 8.9, AGP 8.7.3, Kotlin 2.0.21,
SDK 35, NDK 27.0.12077973, and CMake 3.22.1. No Gradle wrapper is committed;
CI installs the pinned Gradle version.

## Deferred to later milestones

- Signed package manifests, hash verification, download/resume, atomic install,
  rollback, and cleanup (Phase 3).
- Exportable diagnostic reports.
- Recent-analysis persistence.
- True cancellation of an in-flight native parse.
- Wine, CPU translation, graphics, audio, input, and application windows.
