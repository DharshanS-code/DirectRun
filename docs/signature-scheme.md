# Runtime package signatures (v1)

DirectRun verifies `.drp` package signatures against **pinned public keys**
compiled into the app. A manifest that merely contains a `signature` block is
not trusted; trust exists only when the block verifies under a key that ships
with this build (and, in debug builds, under the explicit development key).

This document is the normative description of the signed bytes and the trust
rules. The Kotlin verifier (`core/runtime/RuntimeSignatureVerifier.kt`) and the
offline signer (`tools/drp-sign/sign.py`) must produce identical bytes.

## Algorithm

- Ed25519 (RFC 8032), deterministic, detached signature.
- Signature `value` is standard Base64 (RFC 4648 alphabet `A-Za-z0-9+/`, `=`
  padding). It must decode to exactly 64 bytes.
- Public keys are standard Base64 of the raw 32-byte Ed25519 public key.
- `keyId` selects a pinned anchor. A signature whose `keyId` names no anchor is
  rejected; there is no trust-on-first-use path.

## What a signature asserts

A valid signature asserts that the holder of the matching private key produced
this exact manifest. It asserts **publisher identity only**. It does not assert
that the package is safe, that its components are free of defects, or that the
runtime will work.

## Canonical signing payload

The signature covers every manifest field except the `signature` block itself.
Before encoding, both signer and verifier normalize the manifest exactly as the
manifest validator does:

- Trim whitespace from `schema`, `id`, `name`, `version`, `engine`,
  `architecture`, `abi`, `publisher`, `notes`, every component `path` and
  `sha256`, and a dependency `id`/`minVersion`.
- Treat `publisher` and `notes` as absent when empty after trimming.
- Lowercase every `sha256`.
- Keep components and dependencies in their declared array order.

The payload is the following byte sequence. All integers are unsigned and
big-endian. A **string** is a 4-byte length followed by that many UTF-8 bytes.
An **optional string** is one byte (`0` absent, `1` present) followed by a
string when present.

```
magic            ASCII "directrun.runtime-package/v1\nsignature-payload\n"
schema           string
id               string
name             string
version          string
engine           string
architecture     string
abi              string
minAndroidSdk    4 bytes
publisher        optional string
notes            optional string
component_count  4 bytes
repeat component_count times, in declared order:
  path           string
  sizeBytes      8 bytes
  sha256         string
dependency_count 4 bytes
repeat dependency_count times, in declared order:
  id             string
  minVersion     optional string
  optional       1 byte (0 or 1)
```

The signature is `Ed25519.sign(private_key, payload)`.

There is no JSON canonicalization step: the payload is a length-prefixed binary
encoding, so escaping, key order and duplicate-key rules cannot differ between
implementations.

## Trust anchors

The release anchor is pinned in `DirectRunTrustAnchors.release`:

| keyId | Purpose | Private key |
| --- | --- | --- |
| `directrun-release-2026-12` | Packages accepted by release builds | Held offline by the project owner; never committed |

Debug builds additionally trust `directrun-dev-test-2026-12`, whose seed is
published in `tools/drp-sign/dev-seed.hex`. It exists so a developer can build
and install a test package on a device. It is **not** in the release anchor
list, and a test in this repository asserts that release builds reject it.

## Enforcement

- `RuntimePackageStore.install` verifies the signature **before** extracting
  anything. Only `Verified` packages install. There is no "unverified" fallback.
- Failure cases are distinct and reported: missing signature, unsupported
  algorithm, malformed Base64/length, unknown key, invalid signature.
- Installed-package `Verify` re-checks the stored manifest's signature as well
  as component sizes and hashes.
- The readiness screen and diagnostics report the verification result and the
  `keyId` that signed the package.

## Signing a package

The signer takes a manifest file, not a `.drp` archive. Build the manifest,
sign it, and place the signed manifest in the archive with the declared
component files.

```bash
# Sign a manifest with the offline release key.
python3 tools/drp-sign/sign.py \
    --manifest manifest.json \
    --seed-file ~/.directrun/keys/directrun-release-2026-12.seed \
    --key-id directrun-release-2026-12 \
    --out manifest.signed.json
```

The release seed must stay offline and must never enter the repository. Debug
APKs accept packages signed with the published development seed:

```bash
python3 tools/drp-sign/sign.py \
    --manifest manifest.json \
    --seed-file tools/drp-sign/dev-seed.hex \
    --key-id directrun-dev-test-2026-12 \
    --out manifest.dev-signed.json
```

`tools/drp-sign/test_sign.py` runs the RFC 8032 vectors and checks that the
committed fixture (`android/app/src/test/resources/signature-fixtures.json`)
matches the signer. The Android unit test verifies that same fixture with the
Kotlin implementation, so a divergence between the two implementations fails
CI.

## Format version

This is the schema-v1 rule. A future revision that changes the payload must use
a new `schema` value, a new magic string, and a new anchor `keyId`; old
anchors and old payloads are never reused with different semantics.
