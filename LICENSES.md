# Licenses and notices

DirectRun source code in this repository is original work unless stated
otherwise.

Third-party components currently used at build/runtime:

- AndroidX libraries (Jetpack Compose, Compose Material 3, Material Icons
  Extended, Activity, Lifecycle, Core) — Apache License 2.0, Copyright The
  Android Open Source Project.
- Kotlin standard library and kotlinx.coroutines — Apache License 2.0,
  Copyright JetBrains s.r.o.
- Gson 2.11.0 (JSON parsing and local persistence) — Apache License 2.0,
  Copyright Google LLC.
- Wix Madefor Display and Wix Madefor Text (bundled in
  `android/app/src/main/res/font/`) — SIL Open Font License 1.1, Copyright
  Wix.com Ltd. Full text: `licenses/wix-madefor-OFL.txt`. The Display file is a
  static instance of the variable font at weight 500.
- Rust crates in `rust/engine`: `jni` (MIT/Apache-2.0), `serde` and
  `serde_json` (MIT/Apache-2.0), `libc` (MIT/Apache-2.0). Exact versions are
  resolved by Cargo at build time from `rust/engine/Cargo.toml`.
- Android NDK and platform headers — used under the Android SDK license terms.

No Wine, Box64, FEX, Hangover, XaW64-Wine, DXVK, or VKD3D code is included in
this milestone. Their licenses and integration requirements must be reviewed
before any runtime component is added.

Test fixtures: the PE images used by `native/pe_parser/tests` are constructed in
memory by the test code. JVM tests generate their ZIP archives and manifests at
runtime in temporary directories. No third-party executable binaries are
distributed in this repository.
