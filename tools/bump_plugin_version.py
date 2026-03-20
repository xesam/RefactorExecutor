#!/usr/bin/env python3
"""Bump or set pluginVersion in refactor-bridge-plugin/gradle.properties."""

from __future__ import annotations

import argparse
import re
import sys
from pathlib import Path

VERSION_PATTERN = re.compile(r"^(\d+)\.(\d+)\.(\d+)$")


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(description="Update pluginVersion in gradle.properties.")
    parser.add_argument(
        "--file",
        default="refactor-bridge-plugin/gradle.properties",
        help="Path to gradle.properties.",
    )
    parser.add_argument(
        "--part",
        choices=["major", "minor", "patch"],
        default="patch",
        help="Version part to bump when --set is not provided.",
    )
    parser.add_argument("--set", dest="set_version", help="Set pluginVersion to this value.")
    parser.add_argument(
        "--print-current",
        action="store_true",
        help="Print current pluginVersion and exit without changing files.",
    )
    parser.add_argument(
        "--next-only",
        action="store_true",
        help="Print the next version value (or --set value) without changing files.",
    )
    parser.add_argument(
        "--quiet",
        action="store_true",
        help="Print only the resulting version value.",
    )
    return parser.parse_args()


def read_lines(path: Path) -> list[str]:
    try:
        return path.read_text(encoding="utf-8").splitlines(keepends=True)
    except FileNotFoundError:
        print(f"File not found: {path}", file=sys.stderr)
        raise SystemExit(2)


def find_version_line(lines: list[str]) -> tuple[int, str]:
    for index, line in enumerate(lines):
        if line.lstrip().startswith("pluginVersion"):
            parts = line.split("=", 1)
            if len(parts) != 2:
                break
            return index, parts[1].strip()
    print("pluginVersion entry not found in gradle.properties", file=sys.stderr)
    raise SystemExit(2)


def bump(version: str, part: str) -> str:
    match = VERSION_PATTERN.match(version)
    if not match:
        print(
            f"Current version '{version}' is not strict semver x.y.z; please use --set.",
            file=sys.stderr,
        )
        raise SystemExit(2)
    major, minor, patch = map(int, match.groups())
    if part == "major":
        major += 1
        minor = 0
        patch = 0
    elif part == "minor":
        minor += 1
        patch = 0
    else:
        patch += 1
    return f"{major}.{minor}.{patch}"


def ensure_valid_set_version(version: str) -> None:
    if not VERSION_PATTERN.match(version):
        print("Only strict semver x.y.z is supported for --set.", file=sys.stderr)
        raise SystemExit(2)


def main() -> int:
    args = parse_args()
    path = Path(args.file)
    lines = read_lines(path)
    index, current = find_version_line(lines)

    if args.print_current:
        print(current)
        return 0

    next_version = args.set_version if args.set_version else bump(current, args.part)
    ensure_valid_set_version(next_version)
    if args.next_only:
        print(next_version)
        return 0

    if not lines[index].endswith("\n"):
        trailing = ""
    else:
        trailing = "\n"
    lines[index] = f"pluginVersion = {next_version}{trailing}"
    path.write_text("".join(lines), encoding="utf-8")

    if args.quiet:
        print(next_version)
    else:
        print(f"pluginVersion: {current} -> {next_version}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
