# DirectRun progress report — 2026-12-19

**Status: Phase 4 is in progress; the first Wine cross-build spike passed and the runtime package foundation is in place, but no Windows program has run on Android yet.** DirectRun can still inspect Windows executables and install signed `.drp` runtime packages on ARM64 Android (API 26+). The launch gate remains closed until a real Windows ARM64 console program runs under DirectRun's app UID on a physical, unrooted ARM64 device.

## What changed this session

| Area | Delivered |
| --- | --- |
| Wine Bionic ARM64 spike (branch-only) | On `spike/wine-bionic-arm64`, patched Wine 11.0 (`db11d0fe6a169c457e23d007e20404643d067aa8`) cross-builds with NDK `27.0.12077973` for API 26. Run `50492111316` linked `loader/wine`, `server/wineserver`, `dlls/ntdll/ntdll.so`, Windows ARM64 `ntdll.dll` and a minimal console PE. All 27 staged ELF files have 16 KiB (`0x4000`) `LOAD` alignment and only Bionic/system or Wine-local `DT_NEEDED` entries. |
| Runtime package builder | Added `tools/drp-pack/pack.py` and 25 tests. It builds a reproducible signed `.drp` from a staged directory, reuses `tools/drp-sign`, records sorted SHA-256 components, rejects symlinks, non-regular files, unsafe/reserved paths, case-insensitive duplicates and oversized input, and writes fixed ZIP timestamps. |
| Package limits | Raised manifest, component and archive limits to 2 MiB / 2048 components / 4096 archive entries in the Kotlin parser/verifier, the builder and the format docs. This covers the spike's staged Wine inventory (882 files, 1,116,237,713 bytes, ~1.04 GiB) while keeping parsing bounded. |
| Windows ARM64 fixture | Added `tools/fixtures/windows-arm64/hello-console.c` and `check-pe.py`. CI compiles it with pinned llvm-mingw `20230614`, verifies PE32+ ARM64 console headers, and uploads `hello-console.exe` as `directrun-windows-arm64-console-fixture` for deliberate device tests. |
| CI and docs | Added `packer-tests` and `windows-fixture` jobs to `.github/workflows/ci.yml`; documented the builder and refreshed stale README package limitations. Preserved the [2026-12-08 progress report](progress-report-2026-12-08.md) as an archived snapshot. |

## Spike evidence (branch-only, not merged into `main`)

The Wine experiment lives on `spike/wine-bionic-arm64` with its own workflow, `.github/workflows/wine-bionic-spike.yml`, and must **not** be merged into `main`. The final build run was `50492111316` at commit `1bf29fa`; the docs commit `f37e0d7` and its normal app CI run `50493539884` also passed.

Key findings from the downloaded `wine-bionic-arm64-evidence` artifact:

- Wine's `winegcc` hard-codes `-Wl,-z,max-page-size=0x1000`; the spike patches it to `0x4000` and also passes 16 KiB `LDFLAGS`. Verified on the loader, server, Unix `ntdll.so` and all 27 staged ELF files.
- Wine's Linux preloader is static, fixed-address, 4 KiB aligned and re-executed with `execv()`. Android apps cannot rely on `execve()` from app-private storage, so `tools/wine-spike/disable-preloader.py` skips it for `linux-android*`; the intended in-process path uses `loader/wine` with `WINELOADERNOEXEC=1`.
- `make install-lib` staged 882 regular files / 1,116,237,713 bytes: 754 Windows PE files under `lib/wine/aarch64-windows`, 26 Unix `.so` modules plus `loader/wine` under `lib/wine/aarch64-unix`, `wineserver` under `bin`, 87 files under `share/wine` and 14 man pages. The only `DT_NEEDED` names are `libc.so`, `libdl.so`, `libm.so`, `ntdll.so` and `win32u.so`.
- The spike uploads only text evidence (logs, ELF/PE header reports, stage inventory), never Wine binaries. Wine is LGPL-2.1-or-later; review notices and corresponding-source obligations at the pinned revision before redistribution. The vendored `posix_spawn` shim is BSD-2-Clause.

## Verification

- `cd tools/drp-pack && python3 -m unittest -v` → **25 tests OK** (local Termux), including an 882-file staged-shape package and default-limit checks.
- `cd tools/drp-sign && python3 -m unittest -v` → **11 tests OK** (local).
- `python3 -m py_compile tools/drp-pack/pack.py tools/drp-pack/test_pack.py tools/fixtures/windows-arm64/check-pe.py` → **OK**.
- Manual host parser build/run with ASan/UBSan:
  `clang++ -std=c++17 -Wall -Wextra -Wpedantic -I native/pe_parser/include native/pe_parser/src/pe_parser.cpp native/pe_parser/tests/pe_parser_tests.cpp -fsanitize=address,undefined -fno-omit-frame-pointer -o /tmp/opencode/pe_parser_tests && /tmp/opencode/pe_parser_tests` → **`OK: 315 checks passed`**.
- GitHub Actions PR run `50494008567` and branch push run `50493985500` for commit `df37b6b` passed all six jobs: native parser, Rust engine, signer, packer, Windows ARM64 console fixture and Android JVM tests + debug APK.
- The fixture artifact was downloaded and independently checked: 87,040-byte ARM64 PE32+ console executable, subsystem 3.
- Local Gradle/JDK/Rust builds were not run because this phone environment has no local JDK, Gradle or Cargo; GitHub Actions is authoritative. CMake host configure also fails in Termux due the proot sysroot, so the native host test was compiled manually as above.

## Open gates and next action

No Android or Windows binary from the Wine build has been executed. On `targetSdk >= 29`, Android's `untrusted_app` SELinux policy allows `dlopen`/execute-in-place on app data but denies `execve` on `app_data_file`; only `apk_data_file` files in `nativeLibraryDir` are both dlopen- and exec-able. DirectRun targets SDK 35, so the next session must choose and implement a real launch path without silently lowering `targetSdk`: either package executables as APK native libraries (`extractNativeLibs`/`useLegacyPackaging`) or load Wine in-process (`dlopen("ntdll.so")` + `__wine_main` with `WINELOADERNOEXEC=1`).

The next session should package a trimmed Wine runtime with `tools/drp-pack`, implement a controlled launch/session experiment in DirectRun, and run `hello-console.exe` on a **physical, unrooted ARM64 Android device** under DirectRun's app UID. Record the device/Android version/ABI, runtime version, launch result, logs, exit status, startup time, RAM/CPU/thermal observations, file access and cleanup. A green link is not execution evidence; keep the launch gate closed until that test passes.

See [the next-session prompt](next-session/DirectRun_Next_Phase_Prompt.txt) for the detailed handoff.
