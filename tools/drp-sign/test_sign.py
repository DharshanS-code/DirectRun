"""Tests for the DirectRun package signer. Standard library only."""

import base64
import json
import struct
import unittest
from pathlib import Path

import ed25519
import sign

DEV_SEED = bytes.fromhex("f82ba9bef03c9af46da20dca0c9b22645dff5f04335c07c022f03c92f1f4b8f0")
FIXTURE = Path(__file__).resolve().parents[2] / (
    "android/app/src/test/resources/signature-fixtures.json"
)

BASE_MANIFEST = {
    "schema": "directrun.runtime-package/v1",
    "id": "directrun.engine.test",
    "name": "DirectRun test engine",
    "version": "1.2.3",
    "engine": "wine-arm64",
    "architecture": "arm64",
    "abi": "arm64-v8a",
    "minAndroidSdk": 26,
    "publisher": "DirectRun Tests",
    "notes": "Signed fixture\nsecond line",
    "components": [
        {"path": "bin/directrun-engine", "sizeBytes": 12345, "sha256": "ab" * 32},
    ],
    "dependencies": [],
}


class Ed25519Tests(unittest.TestCase):
    # RFC 8032 section 7.1, test vectors 1 and 2.
    VECTORS = [
        (
            "9d61b19deffd5a60ba844af492ec2cc44449c5697b326919703bac031cae7f60",
            "d75a980182b10ab7d54bfed3c964073a0ee172f3daa62325af021a68f707511a",
            "",
            "e5564300c360ac729086e2cc806e828a84877f1eb8e5d974d873e0652249015"
            "55fb8821590a33bacc61e39701cf9b46bd25bf5f0595bbe24655141438e7a100b",
        ),
        (
            "4ccd089b28ff96da9db6c346ec114e0f5b8a319f35aba624da8cf6ed4fb8a6fb",
            "3d4017c3e843895a92b70aa74d1b7ebc9c982ccf2ec4968cc0cd55f12af4660c",
            "72",
            "92a009a9f0d4cab8720e820b5f642540a2b27b5416503f8fb3762223ebdb69d"
            "a085ac1e43e15996e458f3613d0f11d8c387b2eaeb4302aeeb00d291612bb0c00",
        ),
    ]

    def test_rfc8032_vectors(self):
        for seed_hex, public_hex, message_hex, signature_hex in self.VECTORS:
            seed = bytes.fromhex(seed_hex)
            public = bytes.fromhex(public_hex)
            message = bytes.fromhex(message_hex)
            signature = bytes.fromhex(signature_hex)
            self.assertEqual(ed25519.public_key(seed), public)
            self.assertEqual(ed25519.sign(seed, message), signature)
            self.assertTrue(ed25519.verify(public, message, signature))

    def test_rejects_tampering(self):
        seed_hex, public_hex, message_hex, signature_hex = self.VECTORS[0]
        public = bytes.fromhex(public_hex)
        signature = bytes.fromhex(signature_hex)
        self.assertFalse(ed25519.verify(public, b"x", signature))
        broken = bytearray(signature)
        broken[0] ^= 1
        self.assertFalse(ed25519.verify(public, bytes.fromhex(message_hex), bytes(broken)))
        self.assertFalse(ed25519.verify(b"\x00" * 32, b"", signature))


class PayloadTests(unittest.TestCase):
    def test_payload_starts_with_magic(self):
        payload = sign.build_payload(BASE_MANIFEST)
        self.assertTrue(payload.startswith(sign.MAGIC))
        self.assertGreater(len(payload), len(sign.MAGIC) + 4)

    def test_normalization_matches_parser(self):
        padded = json.loads(json.dumps(BASE_MANIFEST))
        padded["id"] = "  directrun.engine.test  "
        padded["name"] = " DirectRun test engine"
        padded["components"][0]["sha256"] = "AB" * 32
        padded["components"][0]["sizeBytes"] = "12345"
        self.assertEqual(
            sign.build_payload(padded),
            sign.build_payload(BASE_MANIFEST),
        )

    def test_empty_optional_is_absent(self):
        absent = dict(BASE_MANIFEST)
        absent.pop("publisher")
        absent.pop("notes")
        empty = dict(BASE_MANIFEST, publisher="   ", notes="")
        self.assertEqual(sign.build_payload(absent), sign.build_payload(empty))

    def test_dependency_optional_flag_is_signed(self):
        required = dict(
            BASE_MANIFEST,
            dependencies=[{"id": "directrun.layer.core", "minVersion": "1.0.0"}],
        )
        optional = dict(
            BASE_MANIFEST,
            dependencies=[
                {"id": "directrun.layer.core", "minVersion": "1.0.0", "optional": True}
            ],
        )
        self.assertNotEqual(sign.build_payload(required), sign.build_payload(optional))

    def test_dependency_count_is_encoded(self):
        payload = sign.build_payload(BASE_MANIFEST)
        self.assertEqual(payload[-4:], struct.pack(">I", 0))  # no dependencies


class SignManifestTests(unittest.TestCase):
    def signed(self):
        return sign.sign_manifest(
            BASE_MANIFEST, DEV_SEED, "directrun-dev-test-2026-12"
        )

    def test_signature_verifies(self):
        signed = self.signed()
        payload = sign.build_payload(BASE_MANIFEST)
        signature = base64.b64decode(signed["signature"]["value"])
        self.assertTrue(
            ed25519.verify(ed25519.public_key(DEV_SEED), payload, signature)
        )
        self.assertEqual(signed["signature"]["algorithm"], "ed25519")
        self.assertEqual(len(signature), 64)

    def test_signature_does_not_change_source_manifest(self):
        self.signed()
        self.assertNotIn("signature", BASE_MANIFEST)

    def test_fixture_matches_signer(self):
        fixture = json.loads(FIXTURE.read_text(encoding="utf-8"))
        manifest = fixture["devSignedManifest"]
        self.assertEqual(
            sign.build_payload(manifest).hex(),
            fixture["payloadHex"],
        )
        signature = base64.b64decode(manifest["signature"]["value"])
        public = base64.b64decode(fixture["devPublicKeyBase64"])
        self.assertTrue(ed25519.verify(public, bytes.fromhex(fixture["payloadHex"]), signature))

    def test_release_fixture_verifies_with_release_key(self):
        fixture = json.loads(FIXTURE.read_text(encoding="utf-8"))
        manifest = fixture["releaseSignedManifest"]
        public = base64.b64decode(fixture["releasePublicKeyBase64"])
        signature = base64.b64decode(manifest["signature"]["value"])
        self.assertTrue(ed25519.verify(public, sign.build_payload(manifest), signature))


if __name__ == "__main__":
    unittest.main()
