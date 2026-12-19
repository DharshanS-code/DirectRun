# Phase 4: Wine on Android ARM64 — CI spike

**Status (2026-12-19): DirectRun’s branch-only Wine 11.0 cross-build spike passed on GitHub Actions (run `50492111316`).**
It links the Android/Bionic ARM64 loader, server and Unix `ntdll`, the Windows
ARM64 PE `ntdll.dll`, and a minimal Windows ARM64 console PE. It also stages a
full `install-lib` inventory for dependency and size evidence. **No Android or
Windows binary has been executed**, so the Phase 4 device gate remains closed.

## Evidence and choice

| Path | Evidence | What it does not establish |
| --- | --- | --- |
| Upstream Wine 11.0 | [`configure.ac`](https://github.com/wine-mirror/wine/blob/db11d0fe6a169c457e23d007e20404643d067aa8/configure.ac) has a Bionic/Android host branch, a separate Windows PE compiler probe, and requires host-built tools for cross-compilation. | The unpatched sources link against DirectRun's NDK and API floor. |
| Termux `wine-stable` 11.0-2 | [Pinned recipe and patches](https://github.com/termux/termux-packages/tree/9ee296fa44cf9a57c0390f04e93e57e3a516a442/x11-packages/wine-stable) and a [passing ARM64 job](https://github.com/termux/termux-packages/actions/runs/22209382673/job/64240111518). | This build uses the Termux prefix and libraries; it is not a drop-in runtime for a normal Android app. |
| Youri Winedroid | [Pinned build script](https://github.com/project-youri/youri-winedroid/blob/83416ea78f7b1ced6c1f1859e2610c383329aa90/android/build-wine.sh) and a [passing ARM64 job](https://github.com/project-youri/youri-winedroid/actions/runs/48080621741/job/147527375366). | This Proton-based port defaults to API 30 with NDK r28c, not DirectRun's API 26 and NDK r27. |

Start with upstream Wine. It isolates what, if anything, Android's NDK and
Bionic require before borrowing patches from a larger runtime. XaW64-Wine's
README describes a Bionic Termux launcher, but it did not establish a pinned
Wine source build. Do not use a prebuilt bundle to pass this gate.

## Runs and evidence

`.github/workflows/wine-bionic-spike.yml` is a branch-only experiment on an
Ubuntu 24.04 x86-64 runner. It fetches Wine 11.0 at commit
`db11d0fe6a169c457e23d007e20404643d067aa8`. It builds the Linux tools first and
then uses NDK `27.0.12077973` Clang for `aarch64-linux-android26`, with pinned
llvm-mingw `20230614` for Windows ARM64 PE. No Gradle, app checkout, or device is
needed.

- Run `50488976957` (first green link) proved the four core targets link with
  NDK 27/API 26. Its ELF `LOAD` segments were still 4 KiB aligned.
- Run `50492111316` (final spike run) added the 16 KiB page-size fix, disabled
  Wine's Linux preloader for `linux-android*`, compiled the Windows console
  fixture, and staged `make install-lib`.

**Pass evidence from run `50492111316`:**

- `loader/wine` and `server/wineserver`: AArch64 ELF64 PIEs for Android,
  `/system/bin/linker64` interpreter, `libc.so`/`libdl.so`, no glibc markers.
- `dlls/ntdll/ntdll.so`: AArch64 ELF64 Android shared object with `libc.so` and
  `libdl.so`, no interpreter or glibc markers.
- All three core ELF files record API 26 in `.note.android.ident` and have
  `LOAD` alignment `0x4000` (16 KiB). `winegcc` hard-coded
  `-Wl,-z,max-page-size=0x1000`; the workflow patches it to `0x4000`, and the
  cross-configure `LDFLAGS` also request 16 KiB.
- `dlls/ntdll/aarch64-windows/ntdll.dll`: ARM64 Windows PE32+ DLL.
- `tools/wine-spike/hello-console.c` compiled by llvm-mingw to an ARM64 PE32+
  console executable (subsystem 3); `check-pe.py` verified the headers.
- Wine's Linux preloader is a static fixed-address helper re-executed with
  `execv()`. Android apps cannot rely on `execve()` from app storage, so
  `tools/wine-spike/disable-preloader.py` makes configure skip it for
  `linux-android*`. The in-process path uses `loader/wine` with
  `WINELOADERNOEXEC=1`.
- `make install-lib` staged **882 regular files, 1,116,237,713 bytes
  (~1.04 GiB)**: 754 Windows PE files under `lib/wine/aarch64-windows`, 26 Unix
  `.so` modules plus `loader/wine` under `lib/wine/aarch64-unix`, `wineserver`
  under `bin`, 87 files under `share/wine` (NLS, winmd, `wine.inf`), and 14 man
  pages. All 27 staged ELF files are AArch64 ELF64 with `0x4000` `LOAD`
  alignment. The only `DT_NEEDED` entries are `libc.so`, `libdl.so`, `libm.so`,
  `ntdll.so`, and `win32u.so`.
- The staged file count exceeds DirectRun v0.3's package limits (512 components,
  600 archive entries). A full runtime package will need higher limits (or a
  deliberately trimmed staging set) and a separate decision about which Wine
  components ship.

Build output, configure logs, stage inventory, and binary header reports are
text evidence; the spike workflow does not publish Wine binaries. Wine's
[upstream license](https://github.com/wine-mirror/wine/blob/db11d0fe6a169c457e23d007e20404643d067aa8/LICENSE)
is LGPL-2.1-or-later. Review notices and corresponding-source obligations at
that exact revision before redistributing anything. The vendored
`tools/wine-spike/compat` `posix_spawn` shim is BSD-2-Clause (see its
`LICENSE`).

## Next action

This branch remains an experiment and must **not** be merged into `main`. The
next session should:

1. Build a runtime package from a trimmed staging layout (exclude man pages;
   decide whether NLS/winmd/wine.inf are required) and verify installation
   through DirectRun's app code.
2. Test `hello-console.exe` on a **physical, unrooted ARM64 Android device**
   under DirectRun's app UID. On `targetSdk >= 29`, SELinux denies `execve` on
   `app_data_file`; either package executables in the APK's `nativeLibraryDir`
   (`extractNativeLibs`/`useLegacyPackaging`) or use an in-process loader
   (`dlopen("ntdll.so")` + `__wine_main` with `WINELOADERNOEXEC=1`). Do not
   silently lower `targetSdk` as a workaround.
3. Record actual launch result, logs, exit status, startup time, RAM/CPU/thermal
   observations, file access and process cleanup. A green link is not execution
   evidence.

Keep the launch gate closed until a separate minimal Windows ARM64 console
program runs under the real app UID on a physical unrooted ARM64 device. No x86
translation, GUI, full runtime integration, or compatibility claim is part of
this spike.
