# v0.3 design decisions and limits

## Analyzer and package manager before runtime

The milestone ships a working analyzer, a versioned package format, and a
readiness preflight, not a Windows runtime. This produces a real, testable APK
and avoids claiming compatibility before any Wine execution test exists on a
physical unrooted ARM64 device.

## Portable parser core

`native/pe_parser` is plain C++17 with no Android dependencies. Android uses it
through `native/jni`, and CI builds the same sources as a host test binary with
AddressSanitizer and UBSan. Fuzz-style tests mutate a generated PE in memory; no
third-party executables are committed.

## JSON at the JNI boundary

The native analyzer returns a JSON string. Kotlin parses it into domain objects
and a small JVM test suite exercises the parser without loading the native
library or the Android framework. This keeps the boundary small and avoids
handwritten JNI object construction.

Milestone note: the Android-side JSON parser uses Gson rather than
`org.json`, because `org.json` methods are stubs in local JVM unit tests. Gson
also serializes the persisted history and package pointer book.

## Untrusted input rules

- Every PE read is bounds-checked against the real file size.
- Section and import counts, name lengths, and total symbols are capped.
- The Kotlin analyzer never maps or executes the file and never trusts
  PE-declared offsets without validation. The Rust dry-run mapper is a separate,
  bounded pass: it copies an accepted ARM64 image into anonymous read/write
  memory, applies relocations, reads the entry bytes and unmaps it. It never
  marks the mapping executable, resolves an import or transfers control.
- Static import analysis is explicitly presented as incomplete: dynamic
  `LoadLibrary`/`GetProcAddress` dependencies are not discovered.

## Runtime packages

Format: `directrun.runtime-package/v1`, a ZIP whose `manifest.json` declares
exactly the component files and their SHA-256 digests. See
`runtime-package-format.md`.

Deliberate rules:

- **Declared files only.** A ZIP with an undeclared member is rejected rather
  than ignored, so a package cannot smuggle extra payload into the install
  directory.
- **Path validation twice.** The manifest validator rejects absolute paths,
  `..`, empty segments, backslashes, colons, reserved names, and duplicates
  ignoring case. Extraction re-checks canonical containment.
- **Atomic install.** Files are extracted into `.staging-<uuid>` and the
  directory is renamed into place only after every component passes size and
  digest checks. Failure deletes staging.
- **App-private storage only.** Packages live under `files/runtime/packages/`.
  Removal re-checks canonical containment before deleting.
- **Trust is pinned, never declared.** Installation requires an Ed25519
  signature that verifies against a public key compiled into the build. A
  package that merely contains a signature block is rejected unless its `keyId`
  names an anchor and the bytes verify. Debug builds add one published test key;
  release builds never include it. See `signature-scheme.md`.
- **Binary canonical payload.** Signed bytes are a length-prefixed encoding, not
  canonicalized JSON, so the Kotlin verifier and Python signer cannot disagree
  about escaping or key order. A committed fixture is checked by both test
  suites.
- **Dependencies are explicit.** A package may declare up to 32 dependencies
  with an optional minimum version. Required dependencies must already be
  installed; optional ones only warn. Resolution uses a deterministic total
  order over version strings, not full SemVer.
- **Downloads are HTTPS-only and resumable.** The downloader uses a `.part` file
  and HTTP `Range`, validates `Content-Range`, and caps the result at 2 GiB plus
  512 MiB of ZIP overhead. Cancellation keeps the part file.
- **No execution.** Activating a package changes active/previous pointers. It
  does not load a library, start a process, or configure Wine.

## Readiness is conservative by construction

`RunReadinessEvaluator` always adds the blocker "No Windows execution engine is
integrated in this build" and returns `canLaunch = false`. CPU and subsystem
checks can pass, but the absence of a Windows API layer is enough to block. The
UI exposes a disabled Start button and states that no process was created.

Returning a "ready" result without a real engine would be a fabricated
compatibility claim, which the project forbids. Compatibility labels are limited
to "Not tested" (ARM64) and "Known limitation" (x86/x64 and unknown machines).

## Build authority

GitHub Actions builds the APK and runs native and JVM tests. Termux/sandbox
builds are not the source of truth. The workflow pins Gradle 8.9, AGP 8.7.3,
Kotlin 2.0.21, SDK 35, NDK 27.0.12077973, and CMake 3.22.1. No Gradle wrapper is
committed; CI installs the pinned Gradle version.

## Deferred to later milestones

- Wine integration and device-tested execution (Phase 4).
- CPU translation for x86 and x86-64.
- Key rotation and revocation for the release anchor.
- True cancellation of an in-flight native parse.
- Graphics, audio, input, and application windows.
