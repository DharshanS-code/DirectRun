# Phase 4: Wine on Android ARM64 — CI spike

**Status (2026-12-08): Patched Wine cross-builds for Android ARM64 in other projects’ CI. DirectRun’s spike has not run.**
Full runtime work remains blocked. This experiment checks that the build
produces Android/Bionic ARM64 ELF and Windows ARM64 PE, not Linux/glibc ARM64
ELF. It does not run the resulting binaries.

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

## First run

`.github/workflows/wine-bionic-spike.yml` is a branch-only experiment on an
Ubuntu 24.04 x86-64 runner. It fetches Wine 11.0 at commit
`db11d0fe6a169c457e23d007e20404643d067aa8`. It builds the Linux tools first and
then uses NDK `27.0.12077973` Clang for `aarch64-linux-android26`, with host LLVM
18 Clang/LLD for Windows ARM64 PE. No Gradle, app checkout, or device is needed.

**Pass:** all four targets link, and CI verifies these headers:

- `loader/wine` and `server/wineserver`: AArch64 ELF64 PIEs for Android,
  `/system/bin/linker64` interpreter, `libc.so`, no glibc dependency markers.
- `dlls/ntdll/ntdll.so`: AArch64 ELF64 Android shared object with `libc.so`, no
  interpreter or glibc dependency markers.
- All three ELF files: `.note.android.ident` records API 26. This checks the
  link target, not whether the binaries can run on an API 26 device.
- `dlls/ntdll/aarch64-windows/ntdll.dll`: ARM64 Windows PE32+ DLL.

Build output, configure logs, and binary header reports are text evidence; the
spike workflow does not publish Wine binaries. Wine's [upstream license](https://github.com/wine-mirror/wine/blob/db11d0fe6a169c457e23d007e20404643d067aa8/LICENSE)
is LGPL-2.1-or-later. Review notices and corresponding-source obligations at
that exact revision before redistributing anything.

## Next action

With approval to commit and push to the public repository, create and push
only the spike branch. Do not merge the experiment into `main`. That push also
starts [normal app CI](../.github/workflows/ci.yml), which can upload a debug APK
if it succeeds. The Wine spike itself uploads only text evidence.

```bash
git switch -c spike/wine-bionic-arm64
git add .github/workflows/wine-bionic-spike.yml docs/wine-bionic-spike.md
git commit -m 'ci: probe Wine on Android Bionic arm64' \
  -m 'Co-Authored-By: Claude Code <noreply@anthropic.com>'
git push -u origin spike/wine-bionic-arm64
gh run list --branch spike/wine-bionic-arm64 --commit "$(git rev-parse HEAD)"
```

Select the **Wine Bionic ARM64 spike** run and use `gh run watch <run-id>
--exit-status`. Record the run ID and result. Inspect the
`wine-bionic-arm64-evidence` artifact. If it fails, separate runner setup and
PE-toolchain failures from actual Android compilation or linking failures.
For a Bionic failure, compare the first failing command with the pinned Termux
and Winedroid recipes before choosing a patch; do not silently raise `minSdk`.

A green run here would prove only the linked subset. It would not prove
`wine-preloader`, a complete Wine install, Android linker namespace or page-size
compatibility, or app sandbox behavior. Keep the launch gate closed until a
separate minimal Windows ARM64 console program runs under the real app UID on a
physical unrooted ARM64 device. No x86 translation, GUI, `.drp` packaging, or
full runtime integration is part of this spike.
