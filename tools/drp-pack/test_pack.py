"""Tests for the DirectRun runtime package builder. Standard library only."""

import base64
import hashlib
import json
import tempfile
import unittest
import zipfile
from pathlib import Path

import pack
import ed25519

DEV_SEED_HEX = "f82ba9bef03c9af46da20dca0c9b22645dff5f04335c07c022f03c92f1f4b8f0"
DEV_KEY_ID = "directrun-dev-test-2026-12"


class PackTestCase(unittest.TestCase):
    def setUp(self):
        self._temp = tempfile.TemporaryDirectory()
        self.addCleanup(self._temp.cleanup)
        self.temp = Path(self._temp.name)
        self.root = self.temp / "stage"
        self.root.mkdir()
        (self.root / "bin").mkdir()
        (self.root / "bin" / "wine").write_bytes(b"\x7fELF wine stub\n")
        (self.root / "lib").mkdir()
        (self.root / "lib" / "ntdll.so").write_bytes(b"ntdll bytes\x00\x01\x02")
        self.out = self.temp / "out" / "wine.drp"
        self.seed_file = self.temp / "dev.seed"
        self.seed_file.write_text(DEV_SEED_HEX + "\n", encoding="ascii")

    def pack_signed(self, **kwargs):
        options = dict(
            package_id="directrun.wine.arm64",
            name="DirectRun Wine ARM64",
            version="11.0.0",
            engine="wine",
            publisher="DirectRun Tests",
            notes="Test package\nsecond line",
            seed_file=self.seed_file,
            key_id=DEV_KEY_ID,
        )
        options.update(kwargs)
        out = options.pop("out", self.out)
        return pack.pack(self.root, out, **options)


class PackageTests(PackTestCase):
    def test_signed_package_layout_and_hashes(self):
        manifest = self.pack_signed()
        self.assertEqual(manifest["schema"], "directrun.runtime-package/v1")
        self.assertEqual(
            [component["path"] for component in manifest["components"]],
            ["bin/wine", "lib/ntdll.so"],
        )
        for component in manifest["components"]:
            data = (self.root / component["path"]).read_bytes()
            self.assertEqual(component["sizeBytes"], len(data))
            self.assertEqual(
                component["sha256"], hashlib.sha256(data).hexdigest()
            )

        with zipfile.ZipFile(self.out) as archive:
            names = archive.namelist()
            self.assertEqual(names, ["manifest.json", "bin/wine", "lib/ntdll.so"])
            embedded = archive.read("manifest.json")
            parsed = json.loads(embedded.decode("utf-8"))
            self.assertEqual(parsed, manifest)
            self.assertEqual(archive.read("bin/wine"), (self.root / "bin/wine").read_bytes())
            self.assertEqual(
                archive.read("lib/ntdll.so"), (self.root / "lib/ntdll.so").read_bytes()
            )
            for info in archive.infolist():
                self.assertEqual(info.date_time, (1980, 1, 1, 0, 0, 0))
                self.assertEqual(info.compress_type, zipfile.ZIP_DEFLATED)

        signature = base64.b64decode(manifest["signature"]["value"])
        seed = bytes.fromhex(DEV_SEED_HEX)
        payload = pack.drp_sign.build_payload(manifest)
        self.assertTrue(ed25519.verify(ed25519.public_key(seed), payload, signature))
        self.assertEqual(manifest["signature"]["keyId"], DEV_KEY_ID)

    def test_package_is_reproducible(self):
        self.pack_signed()
        first = self.out.read_bytes()
        second_out = self.temp / "out" / "second.drp"
        pack.pack(
            self.root,
            second_out,
            package_id="directrun.wine.arm64",
            name="DirectRun Wine ARM64",
            version="11.0.0",
            engine="wine",
            publisher="DirectRun Tests",
            notes="Test package\nsecond line",
            seed_file=self.seed_file,
            key_id=DEV_KEY_ID,
        )
        self.assertEqual(first, second_out.read_bytes())

    def test_manifest_out_matches_embedded_manifest(self):
        manifest_out = self.temp / "manifest.signed.json"
        manifest = self.pack_signed(manifest_out=manifest_out)
        self.assertEqual(
            manifest_out.read_bytes(),
            zipfile.ZipFile(self.out).read("manifest.json"),
        )
        self.assertEqual(json.loads(manifest_out.read_text()), manifest)

    def test_unsigned_requires_explicit_flag(self):
        with self.assertRaisesRegex(pack.PackError, "seed-file"):
            pack.pack(
                self.root,
                self.out,
                package_id="directrun.wine.arm64",
                name="Wine",
                version="11.0.0",
            )
        manifest = pack.pack(
            self.root,
            self.out,
            package_id="directrun.wine.arm64",
            name="Wine",
            version="11.0.0",
            unsigned=True,
        )
        self.assertNotIn("signature", manifest)

    def test_unsigned_rejects_signing_options(self):
        with self.assertRaisesRegex(pack.PackError, "cannot be combined"):
            pack.pack(
                self.root,
                self.out,
                package_id="directrun.wine.arm64",
                name="Wine",
                version="11.0.0",
                unsigned=True,
                seed_file=self.seed_file,
                key_id=DEV_KEY_ID,
            )

    def test_dependencies_are_encoded_and_validated(self):
        manifest = self.pack_signed(
            dependencies=[
                {"id": "directrun.layer.core", "minVersion": "1.0.0"},
                {"id": "directrun.layer.extra", "optional": True},
            ]
        )
        self.assertEqual(
            manifest["dependencies"],
            [
                {"id": "directrun.layer.core", "minVersion": "1.0.0"},
                {"id": "directrun.layer.extra", "optional": True},
            ],
        )
        with self.assertRaisesRegex(pack.PackError, "itself"):
            self.pack_signed(
                dependencies=[{"id": "directrun.wine.arm64"}]
            )
        with self.assertRaisesRegex(pack.PackError, "Duplicate"):
            self.pack_signed(
                dependencies=[{"id": "directrun.layer.core"}, {"id": "directrun.layer.core"}]
            )

    def test_dependency_spec_parser(self):
        self.assertEqual(pack.parse_dependency("core"), {"id": "core"})
        self.assertEqual(
            pack.parse_dependency("core@1.2.3"),
            {"id": "core", "minVersion": "1.2.3"},
        )
        self.assertEqual(
            pack.parse_dependency("core@1.2.3?"),
            {"id": "core", "minVersion": "1.2.3", "optional": True},
        )
        self.assertEqual(
            pack.parse_dependency("core?"),
            {"id": "core", "optional": True},
        )

    def test_output_inside_staging_root_is_rejected(self):
        with self.assertRaisesRegex(pack.PackError, "outside the staging root"):
            self.pack_signed(out=self.root / "package.drp")

    def test_metadata_validation(self):
        bad_cases = [
            ({"package_id": "Bad_ID"}, "Package id"),
            ({"name": "  "}, "Package name"),
            ({"version": "bad version"}, "version"),
            ({"engine": "Wine!"}, "Engine"),
            ({"architecture": "riscv64"}, "Architecture"),
            ({"abi": "x86_64"}, "arm64-v8a"),
            ({"min_android_sdk": 25}, "minAndroidSdk"),
            ({"min_android_sdk": 101}, "minAndroidSdk"),
            ({"publisher": "bad\npublisher"}, "Publisher"),
            ({"notes": "bad\x00notes"}, "Notes"),
        ]
        for kwargs, message in bad_cases:
            with self.subTest(kwargs=kwargs):
                with self.assertRaisesRegex(pack.PackError, message):
                    self.pack_signed(**kwargs)

    def test_optional_metadata_is_omitted_when_empty(self):
        manifest = pack.pack(
            self.root,
            self.out,
            package_id="directrun.wine.arm64",
            name="Wine",
            version="11.0.0",
            publisher="  ",
            notes="",
            unsigned=True,
        )
        self.assertNotIn("publisher", manifest)
        self.assertNotIn("notes", manifest)
        self.assertNotIn("dependencies", manifest)


class StagingSafetyTests(PackTestCase):
    def test_symlink_file_is_rejected(self):
        (self.root / "bin" / "link").symlink_to(self.root / "bin" / "wine")
        with self.assertRaisesRegex(pack.PackError, "symlink"):
            self.pack_signed()

    def test_symlink_directory_is_rejected(self):
        (self.root / "linked").symlink_to(self.root / "bin")
        with self.assertRaisesRegex(pack.PackError, "symlink"):
            self.pack_signed()

    def test_reserved_names_are_rejected(self):
        for name in ("manifest.json", "install.json"):
            with self.subTest(name=name):
                path = self.root / name
                path.write_bytes(b"{}")
                try:
                    with self.assertRaisesRegex(pack.PackError, "reserved"):
                        self.pack_signed()
                finally:
                    path.unlink()

    def test_colon_in_path_is_rejected(self):
        (self.root / "bin" / "bad:name").write_bytes(b"x")
        with self.assertRaisesRegex(pack.PackError, "colon"):
            self.pack_signed()

    def test_case_insensitive_duplicate_path_is_rejected(self):
        (self.root / "BIN").mkdir()
        (self.root / "BIN" / "wine").write_bytes(b"other")
        with self.assertRaisesRegex(pack.PackError, "Duplicate component path"):
            self.pack_signed()

    def test_component_limit_is_enforced(self):
        limits = pack.Limits(max_components=1)
        with self.assertRaisesRegex(pack.PackError, "at most 1 components"):
            self.pack_signed(limits=limits)

    def test_component_size_limit_is_enforced(self):
        limits = pack.Limits(max_component_bytes=4)
        with self.assertRaisesRegex(pack.PackError, "larger than the 4-byte limit"):
            self.pack_signed(limits=limits)

    def test_total_size_limit_is_enforced(self):
        limits = pack.Limits(max_total_bytes=10)
        with self.assertRaisesRegex(pack.PackError, "more than 10 bytes"):
            self.pack_signed(limits=limits)

    def test_missing_root_is_rejected(self):
        with self.assertRaisesRegex(pack.PackError, "does not exist"):
            pack.pack(
                self.temp / "missing",
                self.out,
                package_id="directrun.wine.arm64",
                name="Wine",
                version="11.0.0",
                unsigned=True,
            )

    def test_cli_round_trip(self):
        manifest_out = self.temp / "cli-manifest.json"
        code = pack.main(
            [
                "--root",
                str(self.root),
                "--out",
                str(self.out),
                "--id",
                "directrun.wine.arm64",
                "--name",
                "DirectRun Wine ARM64",
                "--version",
                "11.0.0",
                "--engine",
                "wine",
                "--dependency",
                "directrun.layer.core@1.0.0",
                "--seed-file",
                str(self.seed_file),
                "--key-id",
                DEV_KEY_ID,
                "--manifest-out",
                str(manifest_out),
            ]
        )
        self.assertEqual(code, 0)
        manifest = json.loads(manifest_out.read_text())
        self.assertEqual(manifest["dependencies"], [{"id": "directrun.layer.core", "minVersion": "1.0.0"}])
        self.assertTrue(self.out.is_file())

    def test_cli_reports_error(self):
        code = pack.main(
            [
                "--root",
                str(self.root),
                "--out",
                str(self.out),
                "--id",
                "Bad_ID",
                "--name",
                "Wine",
                "--version",
                "11.0.0",
                "--unsigned",
            ]
        )
        self.assertEqual(code, 1)
        self.assertFalse(self.out.exists())


class ManifestSizeTests(PackTestCase):
    def test_default_limits_cover_staged_wine_runtime(self):
        self.assertGreaterEqual(pack.DEFAULT_LIMITS.max_components, 882)
        self.assertGreaterEqual(pack.DEFAULT_LIMITS.max_archive_entries, 883)
        self.assertGreaterEqual(pack.DEFAULT_LIMITS.max_manifest_bytes, 2 * 1024 * 1024)

    def test_staged_wine_shape_packs_within_default_limits(self):
        stage = self.temp / "wine-shape"
        for index in range(882):
            directory = stage / "lib" / "wine" / f"d{index // 100:02d}"
            directory.mkdir(parents=True, exist_ok=True)
            (directory / f"f{index:04d}.dll").write_bytes(bytes([index % 251]))
        out = self.temp / "out" / "wine-shape.drp"
        manifest = pack.pack(
            stage,
            out,
            package_id="directrun.wine.arm64",
            name="Wine ARM64",
            version="11.0.0",
            unsigned=True,
        )
        self.assertEqual(len(manifest["components"]), 882)
        self.assertLessEqual(len(pack.manifest_bytes(manifest)), 2 * 1024 * 1024)
        with zipfile.ZipFile(out) as archive:
            self.assertEqual(len(archive.infolist()), 883)

    def test_manifest_size_limit_is_enforced(self):
        limits = pack.Limits(max_manifest_bytes=64)
        with self.assertRaisesRegex(pack.PackError, "2 MiB"):
            self.pack_signed(limits=limits)

    def test_archive_entry_limit_is_enforced(self):
        limits = pack.Limits(max_archive_entries=2)
        with self.assertRaisesRegex(pack.PackError, "too many files"):
            self.pack_signed(limits=limits)


if __name__ == "__main__":
    unittest.main()
