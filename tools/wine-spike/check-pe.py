#!/usr/bin/env python3
"""Check that a Windows test executable is ARM64 PE32+ console code."""

import struct
import sys


def main(argv):
    if len(argv) != 2:
        raise SystemExit(f"usage: {argv[0]} <pe-file>")
    with open(argv[1], "rb") as handle:
        data = handle.read()
    if len(data) < 0x40 or data[:2] != b"MZ":
        raise SystemExit("missing DOS header")
    pe = struct.unpack_from("<I", data, 0x3C)[0]
    if pe + 24 + 70 > len(data) or data[pe:pe + 4] != b"PE\0\0":
        raise SystemExit("missing PE signature")
    machine = struct.unpack_from("<H", data, pe + 4)[0]
    optional = pe + 24
    magic = struct.unpack_from("<H", data, optional)[0]
    subsystem = struct.unpack_from("<H", data, optional + 68)[0]
    if machine != 0xAA64:
        raise SystemExit(f"expected ARM64 machine, got 0x{machine:04x}")
    if magic != 0x20B:
        raise SystemExit(f"expected PE32+ magic, got 0x{magic:x}")
    if subsystem != 3:
        raise SystemExit(f"expected console subsystem 3, got {subsystem}")
    print(f"{argv[1]}: ARM64 PE32+ console subsystem {subsystem}")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
