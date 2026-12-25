#!/usr/bin/env python3
"""Bump the Android versionName and/or versionCode for Polars.

Usage:
  python3 scripts/bump_version.py major [--dry-run]
  python3 scripts/bump_version.py minor [--dry-run]
  python3 scripts/bump_version.py patch [--dry-run]
  python3 scripts/bump_version.py code [--dry-run]

Modes:
  major   Increment versionName's major component, reset minor/patch to zero,
          and increment versionCode. Example: 1.0.03 (108) -> 2.0.00 (109).
  minor   Increment versionName's minor component, reset patch to zero,
          and increment versionCode. Example: 1.0.03 (108) -> 1.1.00 (109).
  patch   Increment versionName's patch component and versionCode.
          Example: 1.0.03 (108) -> 1.0.04 (109).
  code    Increment only Android's versionCode, keeping versionName unchanged
          for a minor APK refresh. Example: 1.0.03 (108) -> 1.0.03 (109).

The canonical values are read from app/build.gradle.kts. The script also updates
the current-version references in README.md when they are present. It does not
edit CHANGELOG.md or create git tags; review the diff and update the changelog
before committing.
"""

from __future__ import annotations

import argparse
import re
import sys
from pathlib import Path

VERSION_CODE_RE = re.compile(r"(^\s*versionCode\s*=\s*)(\d+)(\s*$)", re.MULTILINE)
VERSION_NAME_RE = re.compile(r'(^\s*versionName\s*=\s*")([^"]+)(")', re.MULTILINE)
README_FORK_RE = re.compile(
    r"(?m)^(- \*\*Fork version:\*\* `)([^`]+)(` \(`versionCode` )(\d+)(\))"
)
README_IN_APP_RE = re.compile(r"(?m)(The in-app version is `)([^`]+)(`)")


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(
        prog="bump_version.py",
        description="Bump Polars versionName (major/minor/patch) or Android versionCode.",
        formatter_class=argparse.RawDescriptionHelpFormatter,
        epilog=(
            "Examples:\n"
            "  python3 scripts/bump_version.py major\n"
            "  python3 scripts/bump_version.py minor --dry-run\n"
            "  python3 scripts/bump_version.py patch\n"
            "  python3 scripts/bump_version.py code\n"
        ),
    )
    parser.add_argument(
        "mode",
        choices=("major", "minor", "patch", "code"),
        help=(
            "major/minor/patch bump versionName and increment versionCode; "
            "'code' increments only Android versionCode"
        ),
    )
    parser.add_argument(
        "--dry-run",
        action="store_true",
        help="show the planned version changes without writing any files",
    )
    parser.add_argument(
        "--root",
        type=Path,
        default=Path(__file__).resolve().parent.parent,
        help="repository root directory (default: parent of this script)",
    )
    return parser.parse_args()


def split_version(version: str) -> list[tuple[int, int]]:
    """Return numeric components together with the width they were written with."""
    if not re.fullmatch(r"\d+(?:\.\d+)*", version):
        raise ValueError(f"unsupported versionName {version!r}; expected dotted digits")
    parts = version.split(".")
    while len(parts) < 3:
        parts.append("0" * (len(parts[-1]) if len(parts) > 1 else 1))
    return [(int(part), len(part)) for part in parts]


def format_version(parts: list[tuple[int, int]]) -> str:
    return ".".join(str(value).zfill(width) for value, width in parts)


def bump_version_name(version: str, mode: str) -> str:
    parts = split_version(version)
    # Keep exactly three semantic-style components when the input had more/fewer.
    parts = parts[:3]
    while len(parts) < 3:
        width = parts[-1][1] if parts else 1
        parts.append((0, width))
    major, minor, patch = parts
    if mode == "major":
        return format_version([(major[0] + 1, major[1]), (0, minor[1]), (0, patch[1])])
    if mode == "minor":
        return format_version([(major[0], major[1]), (minor[0] + 1, minor[1]), (0, patch[1])])
    if mode == "patch":
        return format_version([(major[0], major[1]), (minor[0], minor[1]), (patch[0] + 1, patch[1])])
    raise ValueError(f"not a versionName mode: {mode}")


def single_match(pattern: re.Pattern[str], text: str, what: str, path: Path) -> re.Match[str]:
    matches = list(pattern.finditer(text))
    if len(matches) != 1:
        raise ValueError(f"expected exactly one {what} in {path}, found {len(matches)}")
    return matches[0]


def replace_optional(pattern: re.Pattern[str], text: str, repl) -> tuple[str, bool]:
    updated, count = pattern.subn(repl, text)
    return updated, count > 0


def main() -> int:
    args = parse_args()
    root: Path = args.root
    gradle_path = root / "app" / "build.gradle.kts"
    readme_path = root / "README.md"

    if not gradle_path.is_file():
        print(f"error: {gradle_path} not found (use --root to point at the repository)", file=sys.stderr)
        return 1

    gradle = gradle_path.read_text(encoding="utf-8")
    try:
        code_match = single_match(VERSION_CODE_RE, gradle, "versionCode assignment", gradle_path)
        name_match = single_match(VERSION_NAME_RE, gradle, "versionName assignment", gradle_path)
        old_code = int(code_match.group(2))
        old_name = name_match.group(2)
        new_name = old_name if args.mode == "code" else bump_version_name(old_name, args.mode)
        new_code = old_code + 1
    except ValueError as exc:
        print(f"error: {exc}", file=sys.stderr)
        return 1

    new_gradle = gradle
    new_gradle = VERSION_CODE_RE.sub(
        lambda m: f"{m.group(1)}{new_code}{m.group(3)}", new_gradle, count=1
    )
    new_gradle = VERSION_NAME_RE.sub(
        lambda m: f"{m.group(1)}{new_name}{m.group(3)}", new_gradle, count=1
    )

    readme = readme_path.read_text(encoding="utf-8") if readme_path.is_file() else None
    new_readme = readme
    readme_changed = False
    if readme is not None:
        new_readme, changed_fork = replace_optional(
            README_FORK_RE,
            readme,
            lambda m: f"{m.group(1)}{new_name}{m.group(3)}{new_code}{m.group(5)}",
        )
        new_readme, changed_in_app = replace_optional(
            README_IN_APP_RE,
            new_readme,
            lambda m: f"{m.group(1)}{new_name}{m.group(3)}",
        )
        # Older README wording may refer to the in-app version without this exact phrase.
        readme_changed = changed_fork or changed_in_app

    label = {
        "major": "major version bump",
        "minor": "minor version bump",
        "patch": "patch version bump",
        "code": "versionCode-only bump",
    }[args.mode]
    print(f"{label}:")
    print(f"  versionName: {old_name} -> {new_name}")
    print(f"  versionCode: {old_code} -> {new_code}")

    if args.dry_run:
        print("Dry run: no files were modified.")
        return 0

    gradle_path.write_text(new_gradle, encoding="utf-8")
    print(f"Updated {gradle_path.relative_to(root)}")
    if readme is not None and new_readme != readme:
        readme_path.write_text(new_readme, encoding="utf-8")
        print(f"Updated {readme_path.relative_to(root)}")
    elif readme is not None and readme_changed is False:
        print(f"Note: {readme_path.relative_to(root)} has no recognized current-version lines to update.")
    print("Remember to update CHANGELOG.md and create/refresh the matching Git tag when releasing.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
