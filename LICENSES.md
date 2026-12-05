# Licenses and notices

DirectRun source code in this repository is original work unless stated
otherwise.

Third-party components currently used at build/runtime:

- AndroidX libraries (Jetpack Compose, Activity, Lifecycle, Core) — Apache
  License 2.0, Copyright The Android Open Source Project.
- Kotlin standard library and kotlinx.coroutines — Apache License 2.0,
  Copyright JetBrains s.r.o.
- Android NDK and platform headers — used under the Android SDK license terms.

No Wine, Box64, FEX, Hangover, XaW64-Wine, DXVK, or VKD3D code is included in
this milestone. Their licenses and integration requirements must be reviewed
before any runtime component is added.

Test fixtures: the PE images used by `native/pe_parser/tests` are constructed in
memory by the test code. No third-party executable binaries are distributed in
this repository.
