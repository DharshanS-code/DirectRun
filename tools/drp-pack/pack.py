#!/usr/bin/env python3
"""Build a DirectRun `.drp` runtime package from a staged directory.

The archive contains `manifest.json` plus exactly the regular files under
`--root`, in sorted order, with fixed ZIP timestamps for reproducible output.
Component paths, sizes, and SHA-256 digests are recorded in the manifest. Pass
`--seed-file` and `--key-id` to sign it with the existing DirectRun Ed25519
signer; pass `--unsigned` only for local test packages that will not install.

Example:
    python3 pack.py --root /tmp/wine-stage --out wine.drp \\
        --id directrun.wine.arm64 --name "DirectRun Wine ARM64" \\
        --version 11.0.0 --engine wine \\
        --seed-file ~/.directrun/keys/directrun-release-2026-12.seed \\
        --key-id directrun-release-2026-12
"""

import argparse
import hashlib
import json
import os
import re
import stat
import sys
import tempfile
import zipfile
from dataclasses import dataclass
from pathlib import Path

SIGNER_DIR = Path(__file__).resolve().parent.parent / "drp-sign"
if str(SIGNER_DIR) not in sys.path:
    sys.path.insert(0, str(SIGNER_DIR))

import sign as drp_sign  # noqa: E402

SCHEMA = "directrun.runtime-package/v1"
ID_PATTERN = re.compile(r"^[a-z0-9][a-z0-9._-]{0,63}$")
VERSION_PATTERN = re.compile(r"^[A-Za-z0-9][A-Za-z0-9._+-]{0,63}$")
ENGINE_PATTERN = re.compile(r"^[a-z0-9][a-z0-9+._-]{0,31}$")
ARCHITECTURES = frozenset({"x86", "x86_64", "arm64", "arm64ec", "multi"})
ABIS = frozenset({"arm64-v8a"})
RESERVED_NAMES = frozenset({"manifest.json", "install.json"})
CHUNK_SIZE = 64 * 1024


@dataclass(frozen=True)
class Limits:
    """Keep these aligned with RuntimeManifestParser and RuntimePackageArchive."""

    max_components: int = 2048
    max_archive_entries: int = 4096
    max_manifest_bytes: int = 2 * 1024 * 1024
    max_component_bytes: int = 1 << 30
    max_total_bytes: int = 2 << 30
    max_dependencies: int = 32


DEFAULT_LIMITS = Limits()


class PackError(ValueError):
    """Raised when input cannot be represented as a valid `.drp` package."""


def _is_iso_control(char):
    code = ord(char)
    return code <= 0x1F or 0x7F <= code <= 0x9F


def validate_component_path(path):
    """Mirror RuntimeManifestParser.validateComponentPath."""
    if not path:
        return "component path is empty."
    if len(path) > 512:
        return "component path is longer than 512 characters."
    if any(_is_iso_control(char) for char in path):
        return "component path contains control characters."
    if "\\" in path:
        return "component path contains a backslash."
    if path.startswith("/"):
        return "component path is absolute."
    if ":" in path:
        return "component path contains a colon."
    if path.endswith("/"):
        return "component path ends with a slash."
    segments = path.split("/")
    if any(segment in ("", ".", "..") for segment in segments):
        return "component path contains an empty, '.' or '..' segment."
    if path.lower() in RESERVED_NAMES:
        return "component path uses a reserved file name."
    return None


def parse_dependency(spec):
    """Parse `id`, `id@minVersion`, or either with a trailing `?` (optional)."""
    text = spec.strip()
    optional = text.endswith("?")
    if optional:
        text = text[:-1]
    if "@" in text:
        dep_id, min_version = text.split("@", 1)
        min_version = min_version.strip() or None
    else:
        dep_id, min_version = text, None
    dependency = {"id": dep_id.strip()}
    if min_version is not None:
        dependency["minVersion"] = min_version
    if optional:
        dependency["optional"] = True
    return dependency


def _normalize_metadata(
    package_id,
    name,
    version,
    engine,
    architecture,
    abi,
    min_android_sdk,
    publisher,
    notes,
    dependencies,
    limits,
):
    if not isinstance(package_id, str) or not ID_PATTERN.match(package_id):
        raise PackError(
            "Package id must be 1-64 lowercase letters, digits, dots, dashes or underscores."
        )
    if not isinstance(name, str):
        raise PackError("Package name is required.")
    name = name.strip()
    if not name or len(name) > 80 or any(_is_iso_control(char) for char in name):
        raise PackError("Package name must be 1-80 printable characters.")
    if not isinstance(version, str) or not VERSION_PATTERN.match(version):
        raise PackError("Package version is invalid.")
    if not isinstance(engine, str) or not ENGINE_PATTERN.match(engine):
        raise PackError("Engine name is invalid.")
    if architecture not in ARCHITECTURES:
        raise PackError(
            "Architecture must be one of: " + ", ".join(sorted(ARCHITECTURES)) + "."
        )
    if abi not in ABIS:
        raise PackError("This build accepts only the arm64-v8a ABI.")
    if not isinstance(min_android_sdk, int) or isinstance(min_android_sdk, bool):
        raise PackError("minAndroidSdk must be an integer.")
    if min_android_sdk < 26 or min_android_sdk > 100:
        raise PackError("minAndroidSdk must be between 26 and 100.")

    publisher_value = publisher.strip() if isinstance(publisher, str) else None
    if publisher_value == "":
        publisher_value = None
    if publisher_value is not None and (
        len(publisher_value) > 120
        or any(_is_iso_control(char) for char in publisher_value)
    ):
        raise PackError("Publisher must be at most 120 printable characters.")

    notes_value = notes.strip() if isinstance(notes, str) else None
    if notes_value == "":
        notes_value = None
    if notes_value is not None and (
        len(notes_value) > 2000
        or any(_is_iso_control(char) and char != "\n" for char in notes_value)
    ):
        raise PackError("Notes must be at most 2000 printable characters.")

    dependency_list = list(dependencies or [])
    if len(dependency_list) > limits.max_dependencies:
        raise PackError(
            f"A package may declare at most {limits.max_dependencies} dependencies."
        )
    seen_dependencies = set()
    normalized_dependencies = []
    for dependency in dependency_list:
        if not isinstance(dependency, dict):
            raise PackError("Dependencies must be objects.")
        dep_id = dependency.get("id")
        if not isinstance(dep_id, str) or not ID_PATTERN.match(dep_id):
            raise PackError("Dependency has an invalid package id.")
        if dep_id == package_id:
            raise PackError("A package cannot depend on itself.")
        if dep_id in seen_dependencies:
            raise PackError(f"Duplicate dependency: {dep_id}")
        seen_dependencies.add(dep_id)
        min_version = dependency.get("minVersion")
        if min_version is not None:
            if not isinstance(min_version, str) or not VERSION_PATTERN.match(min_version):
                raise PackError(f"Dependency {dep_id} has an invalid minimum version.")
        optional = bool(dependency.get("optional", False))
        entry = {"id": dep_id}
        if min_version is not None:
            entry["minVersion"] = min_version
        if optional:
            entry["optional"] = True
        normalized_dependencies.append(entry)

    return {
        "package_id": package_id,
        "name": name,
        "version": version,
        "engine": engine,
        "architecture": architecture,
        "abi": abi,
        "min_android_sdk": min_android_sdk,
        "publisher": publisher_value,
        "notes": notes_value,
        "dependencies": normalized_dependencies,
    }


def _sha256_file(path):
    digest = hashlib.sha256()
    with open(path, "rb") as handle:
        while True:
            chunk = handle.read(CHUNK_SIZE)
            if not chunk:
                break
            digest.update(chunk)
    return digest.hexdigest()


def collect_components(root, limits=DEFAULT_LIMITS):
    """Return sorted component records for every regular file under root."""
    root = Path(root)
    if not root.exists():
        raise PackError(f"Staging root does not exist: {root}")
    if root.is_symlink() or not root.is_dir():
        raise PackError("Staging root must be a real directory, not a symlink or file.")

    components = []
    seen = set()
    total_bytes = 0
    for dirpath, dirnames, filenames in os.walk(root, followlinks=False):
        dirnames.sort()
        filenames.sort()
        base = Path(dirpath)
        for dirname in dirnames:
            candidate = base / dirname
            if candidate.is_symlink():
                relative = candidate.relative_to(root).as_posix()
                raise PackError(f"Staging directory contains a symlink: {relative}")
        for filename in filenames:
            path = base / filename
            relative = path.relative_to(root).as_posix()
            try:
                mode = path.lstat().st_mode
            except OSError as error:
                raise PackError(f"Could not inspect {relative}: {error}") from error
            if stat.S_ISLNK(mode):
                raise PackError(f"Staging directory contains a symlink: {relative}")
            if not stat.S_ISREG(mode):
                raise PackError(f"Staging directory contains a non-regular file: {relative}")
            path_error = validate_component_path(relative)
            if path_error is not None:
                raise PackError(f"Unsafe component path {relative!r}: {path_error}")
            key = relative.lower()
            if key in seen:
                raise PackError(f"Duplicate component path: {relative}")
            seen.add(key)
            size = path.stat().st_size
            if size > limits.max_component_bytes:
                raise PackError(
                    f"Component {relative} is larger than the "
                    f"{limits.max_component_bytes}-byte limit."
                )
            total_bytes += size
            if total_bytes > limits.max_total_bytes:
                raise PackError(
                    f"Package expands to more than {limits.max_total_bytes} bytes."
                )
            components.append(
                {
                    "path": relative,
                    "sizeBytes": size,
                    "sha256": _sha256_file(path),
                }
            )
            if len(components) > limits.max_components:
                raise PackError(
                    f"A package may contain at most {limits.max_components} components."
                )
    components.sort(key=lambda item: item["path"])
    return components


def build_manifest(
    root,
    *,
    package_id,
    name,
    version,
    engine="wine",
    architecture="arm64",
    abi="arm64-v8a",
    min_android_sdk=26,
    publisher=None,
    notes=None,
    dependencies=(),
    limits=DEFAULT_LIMITS,
):
    metadata = _normalize_metadata(
        package_id,
        name,
        version,
        engine,
        architecture,
        abi,
        min_android_sdk,
        publisher,
        notes,
        dependencies,
        limits,
    )
    components = collect_components(root, limits=limits)
    manifest = {
        "schema": SCHEMA,
        "id": metadata["package_id"],
        "name": metadata["name"],
        "version": metadata["version"],
        "engine": metadata["engine"],
        "architecture": metadata["architecture"],
        "abi": metadata["abi"],
        "minAndroidSdk": metadata["min_android_sdk"],
        "components": components,
    }
    if metadata["publisher"] is not None:
        manifest["publisher"] = metadata["publisher"]
    if metadata["notes"] is not None:
        manifest["notes"] = metadata["notes"]
    if metadata["dependencies"]:
        manifest["dependencies"] = metadata["dependencies"]
    return manifest


def _zip_info(name):
    info = zipfile.ZipInfo(name, date_time=(1980, 1, 1, 0, 0, 0))
    info.compress_type = zipfile.ZIP_DEFLATED
    info.create_system = 3
    info.external_attr = (0o100644 & 0xFFFF) << 16
    return info


def manifest_bytes(manifest, limits=DEFAULT_LIMITS):
    encoded = (json.dumps(manifest, indent=2, sort_keys=True) + "\n").encode("utf-8")
    if len(encoded) > limits.max_manifest_bytes:
        raise PackError("Manifest is larger than the 2 MiB limit.")
    return encoded


def write_package(root, manifest, out, limits=DEFAULT_LIMITS):
    """Write a reproducible `.drp` archive atomically and return its bytes."""
    root = Path(root).resolve()
    out = Path(out)
    out_parent = out.parent if out.parent != Path("") else Path(".")
    out_parent.mkdir(parents=True, exist_ok=True)
    out_resolved = out_parent.resolve() / out.name
    if out_resolved == root or root in out_resolved.parents:
        raise PackError("Output package must be outside the staging root.")

    components = manifest.get("components") or []
    if len(components) > limits.max_components:
        raise PackError(
            f"A package may contain at most {limits.max_components} components."
        )
    if len(components) + 1 > limits.max_archive_entries:
        raise PackError("Package contains too many files.")
    embedded = manifest_bytes(manifest, limits=limits)
    declared = {component["path"] for component in components}

    handle, temp_name = tempfile.mkstemp(
        dir=out_parent, prefix=out.name + ".", suffix=".tmp"
    )
    os.close(handle)
    temp_path = Path(temp_name)
    try:
        with zipfile.ZipFile(
            temp_path, "w", compression=zipfile.ZIP_DEFLATED, compresslevel=9
        ) as archive:
            archive.writestr(_zip_info("manifest.json"), embedded)
            for component in sorted(components, key=lambda item: item["path"]):
                relative = component["path"]
                path_error = validate_component_path(relative)
                if path_error is not None:
                    raise PackError(f"Unsafe component path {relative!r}: {path_error}")
                if relative not in declared:
                    raise PackError(f"Component {relative} is not declared.")
                source_path = root / relative
                if source_path.is_symlink() or not source_path.is_file():
                    raise PackError(f"Component {relative} is not a regular file.")
                info = _zip_info(relative)
                with open(source_path, "rb") as source, archive.open(info, "w") as target:
                    while True:
                        chunk = source.read(CHUNK_SIZE)
                        if not chunk:
                            break
                        target.write(chunk)
        os.replace(temp_path, out_resolved)
    except BaseException:
        try:
            temp_path.unlink()
        except FileNotFoundError:
            pass
        raise
    return embedded


def _read_seed(seed_file):
    try:
        raw_seed = Path(seed_file).read_text(encoding="ascii").strip()
        seed = bytes.fromhex(raw_seed)
    except (OSError, ValueError) as error:
        raise PackError(f"Could not read seed file: {error}") from error
    if len(seed) != 32:
        raise PackError("Seed file must contain exactly 32 bytes of hexadecimal.")
    return seed


def pack(
    root,
    out,
    *,
    package_id,
    name,
    version,
    engine="wine",
    architecture="arm64",
    abi="arm64-v8a",
    min_android_sdk=26,
    publisher=None,
    notes=None,
    dependencies=(),
    seed_file=None,
    key_id=None,
    unsigned=False,
    manifest_out=None,
    limits=DEFAULT_LIMITS,
):
    if unsigned:
        if seed_file is not None or key_id is not None:
            raise PackError("--unsigned cannot be combined with --seed-file or --key-id.")
    else:
        if seed_file is None or key_id is None:
            raise PackError(
                "Pass both --seed-file and --key-id, or --unsigned for a local test package."
            )
    manifest = build_manifest(
        root,
        package_id=package_id,
        name=name,
        version=version,
        engine=engine,
        architecture=architecture,
        abi=abi,
        min_android_sdk=min_android_sdk,
        publisher=publisher,
        notes=notes,
        dependencies=dependencies,
        limits=limits,
    )
    if not unsigned:
        seed = _read_seed(seed_file)
        manifest = drp_sign.sign_manifest(manifest, seed, key_id)
    embedded = write_package(root, manifest, out, limits=limits)
    if manifest_out is not None:
        manifest_out = Path(manifest_out)
        manifest_out.parent.mkdir(parents=True, exist_ok=True)
        manifest_out.write_bytes(embedded)
    return manifest


def main(argv=None):
    parser = argparse.ArgumentParser(
        description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter
    )
    parser.add_argument("--root", required=True, type=Path)
    parser.add_argument("--out", required=True, type=Path)
    parser.add_argument("--id", required=True, dest="package_id")
    parser.add_argument("--name", required=True)
    parser.add_argument("--version", required=True)
    parser.add_argument("--engine", default="wine")
    parser.add_argument("--architecture", default="arm64")
    parser.add_argument("--abi", default="arm64-v8a")
    parser.add_argument("--min-android-sdk", type=int, default=26)
    parser.add_argument("--publisher")
    parser.add_argument("--notes")
    parser.add_argument(
        "--dependency",
        action="append",
        default=[],
        metavar="ID[@MIN][?]",
        help="Repeatable; trailing ? marks the dependency optional.",
    )
    parser.add_argument("--seed-file", type=Path)
    parser.add_argument("--key-id")
    parser.add_argument("--unsigned", action="store_true")
    parser.add_argument("--manifest-out", type=Path)
    args = parser.parse_args(argv)

    try:
        dependencies = [parse_dependency(spec) for spec in args.dependency]
        manifest = pack(
            args.root,
            args.out,
            package_id=args.package_id,
            name=args.name,
            version=args.version,
            engine=args.engine,
            architecture=args.architecture,
            abi=args.abi,
            min_android_sdk=args.min_android_sdk,
            publisher=args.publisher,
            notes=args.notes,
            dependencies=dependencies,
            seed_file=args.seed_file,
            key_id=args.key_id,
            unsigned=args.unsigned,
            manifest_out=args.manifest_out,
        )
    except PackError as error:
        print(f"error: {error}", file=sys.stderr)
        return 1

    total = sum(component["sizeBytes"] for component in manifest["components"])
    print(
        f"packed {manifest['id']} {manifest['version']}: "
        f"{len(manifest['components'])} files, {total} bytes -> {args.out}"
    )
    if "signature" in manifest:
        print(f"signed with {manifest['signature']['keyId']}")
    else:
        print("unsigned (local test package only)")
    return 0


if __name__ == "__main__":
    sys.exit(main())
