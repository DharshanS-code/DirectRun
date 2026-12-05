# `.drp` runtime package format (schema v1)

A `.drp` file is a ZIP archive with a top-level `manifest.json` and exactly the
component files the manifest declares. DirectRun currently imports packages
through the Android Storage Access Framework; there is no downloader.

This document describes what the app enforces in v0.2. It does **not** claim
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
  "signature": {
    "algorithm": "ed25519",
    "keyId": "optional-key-id",
    "value": "base64 or other opaque encoding"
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
| `components` | At most 512 entries; total declared size at most 2 GiB. |
| `components[].path` | Relative, `/`-separated, non-empty segments, no `.`/`..`, no backslash, no colon, no leading `/`, no trailing `/`, not `manifest.json` or `install.json` (case-insensitive). |
| `components[].sizeBytes` | 0 to 1 GiB per component. |
| `components[].sha256` | Exactly 64 hex characters; stored lowercase. |
| `publisher` | Optional, at most 120 printable characters. |
| `notes` | Optional, at most 2000 characters; newlines allowed. |
| `signature` | Optional. `algorithm` 1–32 chars, `value` non-empty up to 4096 chars, `keyId` up to 64 chars. |

Component paths must be unique ignoring case. The manifest itself may be at most
512 KiB.

## Verification and installation sequence

1. Copy the user-selected file into app cache (bounded by the package size limit
   plus 512 MiB of ZIP overhead, and by available storage).
2. Open the ZIP and read `manifest.json` alone. Validate it with the rules above.
3. Check `minAndroidSdk` against the device and `abi` against
   `Build.SUPPORTED_ABIS`.
4. Check free space for the declared expanded size plus a 64 MiB margin.
5. Extract into `files/runtime/packages/.staging-<uuid>`:
   - Skip directory entries.
   - Reject more than 600 file entries.
   - Reject duplicate `manifest.json`.
   - Re-read the embedded manifest and confirm its `id` and `version` match the
     manifest already validated.
   - Reject any member not declared in the manifest.
   - Re-validate each path and canonical containment inside staging.
   - Reject a ZIP entry whose compressed metadata claims a different size.
   - Stream each file, aborting if it exceeds the declared size, and compare
     written size and SHA-256 with the declaration.
   - Reject the package if any declared component was never seen.
6. Write `install.json` with install time and source display name.
7. `renameTo()` the staging directory to `files/runtime/packages/<id>/<version>`.
8. Update the active/previous pointer book in app-private preferences.

Failures delete staging and surface a message. There is no fallback path that
installs partially verified content.

`install.json` is not part of the manifest's declared file list and cannot be
supplied by the package.

## Verification of an installed package

`Verify` re-hashes every declared component, checks sizes, and confirms
`manifest.json` is present. Missing or modified files are reported per path.
This detects accidental corruption and tampering relative to the stored
manifest, but says nothing about who authored the manifest.

## Signatures and trust (design, not implemented)

The v1 schema reserves a signature block so packages can be signed from the
start without a format change. v0.2 does **not** verify signatures and does not
ship a public key. The UI and exports label every package as either unsigned or
signature-declared-but-not-verified.

A future verification design must define:

- Canonical serialization of the manifest with the signature block excluded.
- Key distribution, rotation, and revocation.
- What a signature asserts (publisher identity, not safety).
- Failure behavior: an invalid signature must reject installation, not silently
  downgrade to "unverified".

Until all of that exists and is tested, DirectRun treats SHA-256 as an integrity
check only. Integrity is not authenticity.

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
