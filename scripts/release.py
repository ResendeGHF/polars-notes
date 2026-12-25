#!/usr/bin/env python3
"""Create a Polars release tag/refresh and push it to trigger GitHub Actions.

The Release workflow (.github/workflows/release.yml) builds and publishes the
signed APK on GitHub Releases in two ways:

  * New release: push a tag v<versionName> matching app/build.gradle.kts.
    The workflow builds the APK and creates the GitHub Release from that tag.
  * Minor refresh: push a commit to main that increases versionCode while
    keeping versionName unchanged. The workflow uploads a replacement APK to
    the existing v<versionName> release without moving the tag.

Prepare and commit your changes first (with a signed commit), update
CHANGELOG.md, then run this script.

Examples:
  python3 scripts/release.py --help
  python3 scripts/release.py auto --dry-run
  python3 scripts/release.py new
  python3 scripts/release.py refresh
  python3 scripts/release.py refresh --dispatch
  python3 scripts/release.py new --remote origin --branch main --yes
"""

from __future__ import annotations

import argparse
import re
import shlex
import shutil
import subprocess
import sys
from pathlib import Path

VERSION_CODE_RE = re.compile(r"^\s*versionCode\s*=\s*(\d+)\s*$", re.MULTILINE)
VERSION_NAME_RE = re.compile(r'^\s*versionName\s*=\s*"([^"]+)"', re.MULTILINE)
README_FORK_RE = re.compile(r"^- \*\*Fork version:\*\* `([^`]+)` \(`versionCode` (\d+)\)", re.MULTILINE)
CHANGELOG_HEAD_RE = re.compile(r"^##\s+", re.MULTILINE)


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(
        prog="release.py",
        description=(
            "Tag and push a new Polars release, or trigger a versionCode-only "
            "refresh, so GitHub Actions builds and publishes the signed APK."
        ),
        formatter_class=argparse.RawDescriptionHelpFormatter,
        epilog=(
            "Examples:\n"
            "  python3 scripts/release.py --help\n"
            "  python3 scripts/release.py auto --dry-run\n"
            "  python3 scripts/release.py new\n"
            "  python3 scripts/release.py refresh\n"
            "  python3 scripts/release.py refresh --dispatch\n\n"
            "Prepare the release first:\n"
            "  1. Update CHANGELOG.md for a new versionName.\n"
            "  2. Run scripts/bump_version.py (major|minor|patch|code) if needed.\n"
            "  3. Commit with a signed commit (git commit -S).\n"
            "  4. Run this script to tag/push or push the versionCode refresh.\n"
        ),
    )
    parser.add_argument(
        "mode",
        nargs="?",
        default="auto",
        choices=("auto", "new", "refresh"),
        help=(
            "new creates and pushes v<versionName>; refresh triggers a versionCode-only "
            "refresh of the existing release; auto chooses based on the remote tag (default: auto)"
        ),
    )
    parser.add_argument(
        "--remote",
        default="origin",
        help="git remote to push to (default: origin)",
    )
    parser.add_argument(
        "--branch",
        default="main",
        help="branch that GitHub builds refreshes from (default: main)",
    )
    parser.add_argument(
        "--dispatch",
        action="store_true",
        help=(
            "refresh only: if the branch push is already up to date, trigger "
            "release.yml with GitHub CLI (gh workflow run)"
        ),
    )
    parser.add_argument(
        "--dry-run",
        action="store_true",
        help="validate and show commands without creating tags or pushing",
    )
    parser.add_argument(
        "--yes",
        action="store_true",
        help="do not ask for confirmation before pushing",
    )
    parser.add_argument(
        "--skip-checks",
        action="store_true",
        help="skip CHANGELOG and README version consistency checks",
    )
    parser.add_argument(
        "--root",
        type=Path,
        default=Path(__file__).resolve().parent.parent,
        help="repository root directory (default: parent of this script)",
    )
    return parser.parse_args()


def quote(cmd: list[str]) -> str:
    return " ".join(shlex.quote(part) for part in cmd)


def run_git(root: Path, args: list[str], *, check: bool = True) -> subprocess.CompletedProcess[str]:
    result = subprocess.run(
        ["git", *args],
        cwd=root,
        text=True,
        capture_output=True,
    )
    if check and result.returncode != 0:
        detail = (result.stderr or result.stdout).strip()
        raise RuntimeError(f"git {' '.join(args)} failed: {detail}")
    return result


def run_visible(root: Path, cmd: list[str], *, check: bool = True) -> subprocess.CompletedProcess[str]:
    print(f"+ {quote(cmd)}", flush=True)
    result = subprocess.run(cmd, cwd=root, text=True, capture_output=True)
    if result.stdout:
        print(result.stdout, end="" if result.stdout.endswith("\n") else "\n")
    if result.stderr:
        print(result.stderr, end="" if result.stderr.endswith("\n") else "\n", file=sys.stderr)
    if check and result.returncode != 0:
        raise RuntimeError(f"command failed ({result.returncode}): {quote(cmd)}")
    return result


def read_version(root: Path) -> tuple[str, int]:
    gradle = (root / "app" / "build.gradle.kts").read_text(encoding="utf-8")
    names = VERSION_NAME_RE.findall(gradle)
    codes = VERSION_CODE_RE.findall(gradle)
    if len(names) != 1 or len(codes) != 1:
        raise RuntimeError("could not find exactly one versionName/versionCode in app/build.gradle.kts")
    version, code = names[0].strip(), int(codes[0])
    if not re.fullmatch(r"\d+(?:\.\d+)*", version):
        raise RuntimeError(f"versionName {version!r} is not dotted numeric")
    return version, code


def read_gradle_at(root: Path, rev: str) -> tuple[str | None, int | None]:
    result = run_git(root, ["show", f"{rev}:app/build.gradle.kts"], check=False)
    if result.returncode != 0:
        return None, None
    names = VERSION_NAME_RE.findall(result.stdout)
    codes = VERSION_CODE_RE.findall(result.stdout)
    return (names[0].strip() if names else None, int(codes[0]) if codes else None)


def check_changelog(root: Path, version: str) -> None:
    path = root / "CHANGELOG.md"
    if not path.is_file():
        raise RuntimeError("CHANGELOG.md is missing; add a release entry before releasing")
    text = path.read_text(encoding="utf-8")
    heading = re.compile(rf"(?m)^##\s+{re.escape(version)}(?:\s|$|—|-)")
    if not heading.search(text):
        raise RuntimeError(
            f"CHANGELOG.md has no '## {version}' entry; add release notes or pass --skip-checks"
        )


def check_readme(root: Path, version: str, code: int) -> None:
    path = root / "README.md"
    if not path.is_file():
        return
    result = README_FORK_RE.search(path.read_text(encoding="utf-8"))
    if result is None:
        print("warning: README.md has no 'Fork version' line to verify", file=sys.stderr)
        return
    readme_version, readme_code = result.group(1), int(result.group(2))
    if readme_version != version or readme_code != code:
        raise RuntimeError(
            "README.md current version does not match app/build.gradle.kts: "
            f"README has {readme_version} ({readme_code}), build has {version} ({code}); "
            "run scripts/bump_version.py or pass --skip-checks"
        )


def check_clean(root: Path) -> None:
    status = run_git(root, ["status", "--porcelain"]).stdout.strip()
    if status:
        raise RuntimeError(
            "working tree is not clean; commit the version/changelog changes with a signed "
            "commit before releasing:\n" + status
        )


def remote_tag_exists(root: Path, remote: str, tag: str) -> bool:
    result = run_git(root, ["ls-remote", "--tags", remote, f"refs/tags/{tag}"])
    return bool(result.stdout.strip())


def local_tag_commit(root: Path, tag: str) -> str | None:
    result = run_git(root, ["rev-parse", "-q", "--verify", f"refs/tags/{tag}"], check=False)
    if result.returncode != 0:
        return None
    return run_git(root, ["rev-list", "-n", "1", tag]).stdout.strip()


def remote_repo(root: Path, remote: str) -> str | None:
    url = run_git(root, ["remote", "get-url", remote]).stdout.strip()
    match = re.search(r"github\.com[:/]([^/]+)/([^/]+?)(?:\.git)?$", url)
    if not match:
        return None
    return f"{match.group(1)}/{match.group(2)}"


def confirm(prompt: str, assume_yes: bool) -> bool:
    if assume_yes:
        return True
    try:
        answer = input(f"{prompt} [y/N] ").strip().lower()
    except EOFError:
        return False
    return answer in ("y", "yes")


def actions_url(repo: str | None) -> str | None:
    return f"https://github.com/{repo}/actions/workflows/release.yml" if repo else None


def main() -> int:
    args = parse_args()
    root: Path = args.root.resolve()
    if not (root / "app" / "build.gradle.kts").is_file():
        print(f"error: {root} does not look like the Polars repository", file=sys.stderr)
        return 1

    try:
        version, code = read_version(root)
        tag = f"v{version}"
        head = run_git(root, ["rev-parse", "HEAD"]).stdout.strip()
        branch_now = run_git(root, ["branch", "--show-current"]).stdout.strip()
        check_clean(root)
        if not args.skip_checks:
            check_readme(root, version, code)

        # Validate the remote and determine auto mode before making changes.
        run_git(root, ["remote", "get-url", args.remote])
        has_remote_tag = remote_tag_exists(root, args.remote, tag)
        mode = args.mode
        if mode == "auto":
            mode = "refresh" if has_remote_tag else "new"
            print(f"auto-detected mode: {mode} (remote tag {tag} {'exists' if has_remote_tag else 'is new'})")

        if mode == "new":
            if args.dispatch:
                raise RuntimeError("--dispatch is only valid for refresh mode")
            if has_remote_tag:
                raise RuntimeError(
                    f"remote tag {tag} already exists; use 'refresh' for a versionCode-only "
                    "refresh or bump versionName for a new release"
                )
            if not args.skip_checks:
                check_changelog(root, version)
            previous_commit = local_tag_commit(root, tag)
            if previous_commit is not None and previous_commit != head:
                raise RuntimeError(
                    f"local tag {tag} points to {previous_commit[:12]}, not HEAD {head[:12]}; "
                    "never move a release tag"
                )
        else:  # refresh
            if not has_remote_tag:
                raise RuntimeError(
                    f"remote tag {tag} does not exist; a versionCode refresh needs an existing "
                    "release. Use 'new' to create a new release"
                )
            prev_name, prev_code = read_gradle_at(root, "HEAD^")
            if prev_name is None or prev_code is None:
                raise RuntimeError("cannot read app/build.gradle.kts from HEAD^ to validate refresh")
            if prev_name != version:
                raise RuntimeError(
                    f"HEAD changes versionName from {prev_name} to {version}; use new mode and push "
                    f"tag {tag} instead of a refresh"
                )
            if prev_code is None or code <= prev_code:
                raise RuntimeError(
                    f"HEAD keeps versionCode at {code} (HEAD^ had {prev_code}); a refresh requires "
                    "the HEAD commit to increase versionCode while keeping versionName unchanged"
                )
            if args.dispatch and shutil.which("gh") is None:
                raise RuntimeError("--dispatch requires GitHub CLI (gh) on PATH")
    except RuntimeError as exc:
        print(f"error: {exc}", file=sys.stderr)
        return 1

    repo = remote_repo(root, args.remote)
    print(f"Repository: {root}")
    print(f"Current branch: {branch_now or '(detached HEAD)'} -> push to {args.remote}/{args.branch}")
    print(f"Version: {version} ({code})  tag: {tag}")
    print(f"Mode: {mode}")

    if mode == "new":
        actions = [
            ["git", "push", args.remote, f"HEAD:refs/heads/{args.branch}"],
        ]
        if local_tag_commit(root, tag) is None:
            actions.append(["git", "-c", "tag.gpgsign=false", "tag", tag, "HEAD"])
        actions.append(["git", "push", args.remote, f"refs/tags/{tag}"])
    else:
        actions = [
            ["git", "push", args.remote, f"HEAD:refs/heads/{args.branch}"],
        ]

    if args.dry_run:
        print("Dry run: planned actions:")
        for action in actions:
            print("  + " + quote(action))
        if mode == "refresh":
            print("  (if the branch is already up to date, use --dispatch to run release.yml via gh)")
        url = actions_url(repo)
        if url:
            print(f"Workflow: {url}")
        return 0

    if not confirm("Create/push release changes now?", args.yes):
        print("Cancelled; nothing was pushed.")
        return 1

    try:
        branch_push_result: subprocess.CompletedProcess[str] | None = None
        for action in actions:
            cmd = list(action)
            if cmd[:2] == ["git", "push"] and len(cmd) >= 4 and cmd[3].startswith("HEAD:refs/heads/"):
                branch_push_result = run_visible(root, cmd)
            else:
                run_visible(root, cmd)
        if mode == "refresh" and branch_push_result is not None:
            combined = (branch_push_result.stdout + branch_push_result.stderr).lower()
            up_to_date = "everything up-to-date" in combined
            if up_to_date:
                if args.dispatch:
                    if repo is None:
                        raise RuntimeError("cannot determine GitHub repository from remote URL for gh workflow run")
                    run_visible(
                        root,
                        [
                            "gh",
                            "workflow",
                            "run",
                            "release.yml",
                            "--repo",
                            repo,
                            "--ref",
                            args.branch,
                            "-f",
                            f"tag={tag}",
                        ],
                    )
                else:
                    print(
                        "The branch push was already up to date, so no push-triggered refresh "
                        "workflow was queued. Re-run with --dispatch to start release.yml via gh.",
                        file=sys.stderr,
                    )
                    return 1
    except RuntimeError as exc:
        print(f"error: {exc}", file=sys.stderr)
        return 1

    url = actions_url(repo)
    print("Done. GitHub Actions will build and publish the signed APK.")
    if url:
        print(f"Watch: {url}")
    print("Check with: gh run list --workflow release.yml --limit 5")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
