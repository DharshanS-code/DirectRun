#!/usr/bin/env python3
"""Disable Wine's Linux preloader when configuring for Android/Bionic.

Wine enables wine-preloader for every linux* host. The preloader is a static,
fixed-address helper that is re-executed with execv(); Android apps cannot rely
on execve() from app-private storage, and the Android path loads ntdll.so in the
process instead. This patch makes the configure check skip linux-android*.
"""

import sys
from pathlib import Path

OLD = "case $host_os in\n  linux*)\n"
NEW = "case $host_os in\n  linux-android*)\n    ;;\n  linux*)\n"


def main(argv):
    if len(argv) < 2:
        raise SystemExit(f"usage: {argv[0]} <configure.ac> [configure ...]")
    for name in argv[1:]:
        path = Path(name)
        text = path.read_text()
        if NEW in text:
            continue
        count = text.count(OLD)
        if count != 1:
            raise SystemExit(
                f"expected one linux* preloader block in {name}, found {count}"
            )
        path.write_text(text.replace(OLD, NEW, 1))
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
