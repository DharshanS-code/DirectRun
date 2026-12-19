# `.drp` runtime package format (schema v1)

A `.drp` file is a ZIP archive with a top-level `manifest.json` and exactly the
component files the manifest declares. DirectRun imports packages through the
Android Storage Access Framework or downloads them over HTTPS. Every installed
package must carry an Ed25519 signature that verifies against a pinned key.

This document describes what the app enforces in v0.3. It does **not** claim
that installing a package makes Windows software run.

## Manifest schema

```json
{
  "schema": "directrun.runtime-package/v1",
  "id": "example.runtime",
  "name": "Example runtime",
  "version": "1.2.3",
  "engine": "wine",
  "architecture": "arm64",
  "abi": "arm64-v8a",
  "minAndroidSdk": 26,
  "components": [
    {
      "path": "bin/wine",
      "sizeBytes": 1048576,
      "sha256": "64 lowercase or uppercase hex characters"
    }
  ],
  "publisher": "Optional, self-declared",
  "notes": "Optional free text",
  "dependencies": [
    {
      "id": "example.layer.core",
      "minVersion": "1.0.0",
      "optional": false
    }
  ],
  "signature": {
    "algorithm": "ed25519",
    "keyId": "directrun-release-2026-12",
    "value": "standard Base64 of a 64-byte signature"
  }
}
```

### Field rules

| Field | Rule |
| --- | --- |
| `schema` | Must equal `directrun.runtime-package/v1`. Unknown schemas are rejected. |
| `id` | 1–64 chars, lowercase letters/digits/dot/dash/underscore, must start with a letter or digit. |
| `name` | 1–80 printable characters. |
| `version` | 1–64 chars, starts alphanumeric, then alphanumerics plus `. _ + -`. |
| `engine` | 1–32 chars, lowercase alphanumerics plus `+ . _ -`. |
| `architecture` | One of `x86`, `x86_64`, `arm64`, `arm64ec`, `multi`. |
| `abi` | This build accepts only `arm64-v8a`. |
| `minAndroidSdk` | Integer 26–100. Installation also checks the running API level. |
| `components` | At most 2048 entries; total declared size at most 2 GiB. |
| `components[].path` | Relative, `/`-separated, non-empty segments, no `.`/`..`, no backslash, no colon, no leading `/`, no trailing `/`, not `manifest.json` or `install.json` (case-insensitive). |
| `components[].sizeBytes` | 0 to 1 GiB per component. |
| `components[].sha256` | Exactly 64 hex characters; stored lowercase. |
| `publisher` | Optional, at most 120 printable characters. |
| `notes` | Optional, at most 2000 characters; newlines allowed. |
| `dependencies` | At most 32 entries; no self-dependency, no duplicate `id`. |
| `dependencies[].id` | Same rules as package `id`; must name an installed package. |
| `dependencies[].minVersion` | Optional; same character rules as `version`. Required dependencies must be installed at a version at least this high. |
| `dependencies[].optional` | Defaults to `false`. A missing optional dependency produces a warning, not a failure. |
| `signature` | **Required for installation.** `algorithm` must be `ed25519`, `value` must be standard Base64 of exactly 64 bytes, `keyId` must name a pinned anchor. |

Component paths must be unique ignoring case. The manifest itself may be at most
2 MiB. These limits accommodate a staged Wine 11.0 runtime (882 files,
~1.04 GiB) while keeping bounded parsing.

## Verification and installation sequence

1. Copy the user-selected file into app cache (bounded by the package size limit
   plus 512 MiB of ZIP overhead, and by available storage). Downloads go to the
   same cache with a sibling `.part` file.
2. Open the ZIP and read `manifest.json` alone. Validate it with the rules above.
3. Verify the manifest signature against the pinned anchors (see
   `docs/signature-scheme.md`). An unsigned, unknown-key, malformed or invalid
   signature stops installation here.
4. Check `minAndroidSdk` against the device and `abi` against
   `Build.SUPPORTED_ABIS`.
5. Resolve `dependencies` against installed packages. A missing required
   dependency, or one below `minVersion`, stops installation.
6. Check free space for the declared expanded size plus a 64 MiB margin.
7. Extract into `files/runtime/packages/.staging-<uuid>`:
   - Skip directory entries.
   - Reject more than 4096 file entries.
   - Reject duplicate `manifest.json`.
   - Re-read the embedded manifest and require it to equal the signature-verified
     manifest exactly.
   - Reject any member not declared in the manifest.
   - Re-validate each path and canonical containment inside staging.
   - Reject a ZIP entry whose compressed metadata claims a different size.
   - Stream each file, aborting if it exceeds the declared size, and compare
     written size and SHA-256 with the declaration.
   - Reject the package if any declared component was never seen.
8. Write `install.json` with install time and source display name.
9. `renameTo()` the staging directory to `files/runtime/packages/<id>/<version>`.
10. Update the active/previous pointer book in app-private preferences.

Failures delete staging and surface a message. There is no fallback path that
installs partially verified content.

`install.json` is not part of the manifest's declared file list and cannot be
supplied by the package.

## Verification of an installed package

`Verify` re-hashes every declared component, checks sizes, confirms
`manifest.json` is present and unchanged since listing, and re-verifies its
signature against the pinned anchors. Missing or modified files, a changed
manifest, or a signature that no longer verifies are reported.

## Signatures and trust

Signatures are implemented. `RuntimePackageStore` verifies the manifest before
extraction and installs nothing unless the signature verifies under a pinned
key. The canonical payload, anchor policy and failure states are defined in
`docs/signature-scheme.md`; the offline signer lives in `tools/drp-sign/`.

SHA-256 remains an integrity check inside the authenticated manifest. Integrity
is not authenticity: only the pinned signature establishes who authored it.

## Building a package from a staged runtime

`tools/drp-pack/pack.py` builds a reproducible signed `.drp` from a directory of
staged runtime files. It records every regular file in sorted order, hashes it
with SHA-256, rejects symlinks, unsafe paths, reserved names and the same
component/size limits the app enforces, and writes fixed ZIP timestamps. It
reuses the `tools/drp-sign` Ed25519 signer and can also write the signed
manifest for review.

```bash
python3 tools/drp-pack/pack.py \
  --root /path/to/staged-runtime \
  --out /tmp/runtime.drp \
  --id directrun.wine.arm64 \
  --name "DirectRun Wine ARM64" \
  --version 11.0.0 \
  --engine wine \
  --seed-file /path/to/private.seed \
  --key-id directrun-release-2026-12
```

Use `--unsigned` only for local fixtures that are not meant to install. Run its
tests with `cd tools/drp-pack && python3 -m unittest -v`. Packaging a runtime
still does not execute it.

## Downloading packages

- Downloads must use HTTPS. Redirects are followed only if the final URL is
  still HTTPS, and URLs containing user information are rejected.
- A sibling `<name>.part` file enables an HTTP `Range` resume. A `206` response
  is appended after `Content-Range` validation; a `200` restarts from zero.
- Cancellation leaves the `.part` file so a later attempt can resume.
- At most 2 GiB + 512 MiB is accepted, checked from `Content-Length` and from
  the number of bytes actually streamed.
- An optional expected SHA-256 is checked while streaming; a mismatch deletes
  the part file.

The cache path is `cache/package-downloads/`, named by a hash of the URL.
Clearing the cache discards partial downloads.

## Rollback and removal

- Installing a second version of the same `id` makes it active and records the
  previously active version as `previous`.
- `Activate` swaps active and previous pointers if the previous version still
  exists on disk. It does not start anything.
- `Remove` deletes the package directory after a canonical-containment check,
  repairs pointers, and removes an empty id directory.
- `Clear cache` never touches installed packages; package import temporaries live
  in `cache/package-imports/`.

## Why not auto-execute anything

The format intentionally has no install scripts, post-install hooks, or
"run after import" flag. A package is data. Nothing in this milestone loads a
shared library, starts a process, or creates a Windows environment.
