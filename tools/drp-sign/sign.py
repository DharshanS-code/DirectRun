#!/usr/bin/env python3
"""Sign a DirectRun runtime package manifest with Ed25519.

Usage:
    python3 sign.py --manifest manifest.json \
        --seed-file ~/.directrun/keys/directrun-release-2026-12.seed \
        --key-id directrun-release-2026-12 --out manifest.signed.json

The signed bytes are the length-prefixed encoding described in
docs/signature-scheme.md. JSON key order and whitespace never affect the
signature; only the manifest field values do.
"""

import argparse
import base64
import json
import struct
import sys
from pathlib import Path

import ed25519

MAGIC = b"directrun.runtime-package/v1\nsignature-payload\n"
ALGORITHM = "ed25519"


def _string(value):
    encoded = str(value).strip().encode("utf-8")
    return struct.pack(">I", len(encoded)) + encoded


def _optional(value):
    normalized = value.strip() if isinstance(value, str) else value
    if not normalized:
        return b"\x00"
    return b"\x01" + _string(normalized)


def build_payload(manifest):
    """Return the exact bytes an ed25519 signature covers."""
    out = bytearray(MAGIC)
    out += _string(manifest["schema"])
    out += _string(manifest["id"])
    out += _string(manifest["name"])
    out += _string(manifest["version"])
    out += _string(manifest["engine"])
    out += _string(manifest["architecture"])
    out += _string(manifest["abi"])
    out += struct.pack(">i", int(manifest["minAndroidSdk"]))
    out += _optional(manifest.get("publisher"))
    out += _optional(manifest.get("notes"))

    components = manifest.get("components") or []
    out += struct.pack(">I", len(components))
    for component in components:
        out += _string(component["path"])
        out += struct.pack(">q", int(component["sizeBytes"]))
        out += _string(str(component["sha256"]).strip().lower())

    dependencies = manifest.get("dependencies") or []
    out += struct.pack(">I", len(dependencies))
    for dependency in dependencies:
        out += _string(dependency["id"])
        out += _optional(dependency.get("minVersion"))
        out += b"\x01" if dependency.get("optional") else b"\x00"
    return bytes(out)


def sign_manifest(manifest, seed, key_id, algorithm=ALGORITHM):
    if algorithm != ALGORITHM:
        raise ValueError("only ed25519 is supported")
    payload = build_payload(manifest)
    signature = ed25519.sign(seed, payload)
    signed = dict(manifest)
    signed["signature"] = {
        "algorithm": ALGORITHM,
        "keyId": key_id,
        "value": base64.b64encode(signature).decode("ascii"),
    }
    return signed


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--manifest", required=True, type=Path)
    parser.add_argument("--seed-file", required=True, type=Path)
    parser.add_argument("--key-id", required=True)
    parser.add_argument("--out", required=True, type=Path)
    args = parser.parse_args(argv)

    manifest = json.loads(args.manifest.read_text(encoding="utf-8"))
    raw_seed = args.seed_file.read_text(encoding="ascii").strip()
    try:
        seed = bytes.fromhex(raw_seed)
    except ValueError:
        raise SystemExit("seed file must contain hexadecimal bytes")
    if len(seed) != 32:
        raise SystemExit("seed file must contain exactly 32 bytes")

    signed = sign_manifest(manifest, seed, args.key_id)
    args.out.write_text(
        json.dumps(signed, indent=2, sort_keys=True) + "\n",
        encoding="utf-8",
    )
    public = base64.b64encode(ed25519.public_key(seed)).decode("ascii")
    print(f"signed {manifest['id']} {manifest['version']} with {args.key_id}")
    print(f"public key: {public}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
