# DirectRun progress report — 2026-12-08

> Archived snapshot from 2026-12-08, preserved for history. The branch-only spike
> has since run; see the [2026-12-19 progress report](progress-report-2026-12-19.md).
> Spike links below point to the branch-only `spike/wine-bionic-arm64` branch.

**Status: v0.3.0 passed CI; the Phase 4 Wine build has not run.** DirectRun can inspect Windows executables and manage signed runtime packages on ARM64 Android (API 26+). It cannot run Windows programs yet. The goal is local execution without root, cloud execution, or a full Windows VM.

## What’s implemented

| Milestone | Delivered |
| --- | --- |
| v0.1 — Executable analyzer | The Kotlin/Compose app imports an `.exe` through Android’s file picker. A native C++ parser identifies x86, x86-64, or ARM64 and reports PE headers, sections, and static imports. |
| v0.2 — Library and package foundation | Saved inspection reports and JSON export without keeping a copy of the executable. Versioned `.drp` packages with SHA-256 checks, atomic installation into app-private storage, and rollback. |
| v0.3 — Package trust and delivery | Ed25519 signatures verified against pinned keys before installation, dependency checks against installed packages, and user-initiated HTTPS downloads with resume and cancellation. A valid signature establishes authenticity, not safety. |
| Phase 4 groundwork — Rust host | Device probing, PE layout inspection, and an ARM64 dry run that copies and relocates the image in non-executable memory, then discards it. It resolves no imports and executes nothing. **Run EXE** still opens a readiness checklist; the launch plan returns `ready: false`. |

See the [feature overview](../README.md), [signature scheme](signature-scheme.md), and [engine design](engine-layer.md).

## Verification and open gates

- **v0.3 CI:** The recorded GitHub Actions run `47905552894` passed on 2026-12-07 at commit `eba5893`: native parser tests, Rust engine tests, package signer tests, and Android JVM tests plus a debug APK build. Physical-device acceptance for the package manager is not recorded.
- **Wine feasibility:** Termux and Youri Winedroid have passing ARM64 builds of patched Wine. Neither proves that unpatched Wine 11.0 links with DirectRun’s NDK `27.0.12077973` and API 26. The [local spike](https://github.com/DharshanS-code/DirectRun/blob/spike/wine-bionic-arm64/docs/wine-bionic-spike.md) tests that narrower question by linking the loader, server, and both the Android ELF and Windows ARM64 PE versions of `ntdll`.
- **Spike validation:** The [workflow](https://github.com/DharshanS-code/DirectRun/blob/spike/wine-bionic-arm64/.github/workflows/wine-bionic-spike.yml) is reviewed but uncommitted. Its YAML and Bash syntax checks passed; all 16 synthetic ABI-report cases behaved as expected, and two existing Android ELFs marked API 21 and 24 were correctly rejected by the API 26 check. No Wine build or Windows execution was performed.

## Next action

Once authorized to commit and push, [run the isolated spike](https://github.com/DharshanS-code/DirectRun/blob/spike/wine-bionic-arm64/docs/wine-bionic-spike.md#next-action) on `spike/wine-bionic-arm64` without merging it into `main`. Record the CI run ID and inspect `wine-bionic-arm64-evidence`: capture the ABI results on success or the first failing command on failure. The branch push also triggers normal app CI; a green APK build is not a Wine result.

Keep full runtime work blocked until the spike passes. Then test a minimal Windows ARM64 console program under DirectRun’s app permissions on a **physical, unrooted ARM64 Android device**. A successful link is not execution evidence. x86 and x86-64 translation, app windows, graphics, audio, and input are separate [roadmap milestones](../DirectRun_TODO_and_Implementation_Plan_v0.1.txt).
