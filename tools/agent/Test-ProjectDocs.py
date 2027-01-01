#!/usr/bin/env python3
"""Validate all project Markdown before a task is declared complete."""

from __future__ import annotations

import re
import sys
from collections import Counter
from pathlib import Path
from urllib.parse import unquote


ROOT = Path(__file__).resolve().parents[2]
EXCLUDED_PARTS = {
    ".git",
    ".gradle",
    ".kotlin",
    ".idea",
    ".dsh-tmp",
    "build",
    "node_modules",
    "out",
}

MANAGED = {
    "AGENTS.md": ROOT / "AGENTS.md",
    "architecture": ROOT / "md" / "shizako项目架构详细.md",
    "experience": ROOT / "md" / "多agent公用文档，用于沟通.md",
    "release_draft": ROOT / "md" / "shizako更新日志.md",
}

# Local-only SOP: present on the maintainer machine, intentionally gitignored and
# absent from repository clones. Checked when present; never required.
LOCAL_OPTIONAL = {
    "fdroid_sop": ROOT / "md" / "F版发布流程.md",
}

AGENTS_MARKERS = (
    "AWAITING_HUMAN_REVIEW",
    "Android Virtual Device / AVD",
    "local proxy / VPN",
    "STATUS: ACCUMULATING",
)

ARCHITECTURE_FORBIDDEN = (
    "当前状态（",
    "认领表",
    "交接记录",
    "每次完成都",
)

LINK_RE = re.compile(
    r"!?\[[^\]]*\]\(\s*(<[^>]+>|[^)\s]+)(?:\s+[\"'][^\"']*[\"'])?\s*\)"
)
HEADING_RE = re.compile(r"^(#{1,6})\s+(.+?)\s*$", re.MULTILINE)
URL_SCHEME_RE = re.compile(r"^[A-Za-z][A-Za-z0-9+.-]*:")


def rel(path: Path) -> str:
    return path.relative_to(ROOT).as_posix()


def discover_markdown() -> list[Path]:
    result = []
    for path in ROOT.rglob("*.md"):
        relative = path.relative_to(ROOT)
        if any(part in EXCLUDED_PARTS for part in relative.parts):
            continue
        result.append(path)
    return sorted(result, key=lambda item: rel(item).lower())


def check_links(path: Path, text: str, errors: list[str]) -> None:
    for match in LINK_RE.finditer(text):
        raw = match.group(1).strip()
        target = raw[1:-1].strip() if raw.startswith("<") and raw.endswith(">") else raw
        if not target or target.startswith("#"):
            continue
        if URL_SCHEME_RE.match(target) or target.startswith("//"):
            continue

        path_part = unquote(target.split("#", 1)[0].split("?", 1)[0])
        if not path_part:
            continue

        candidate = Path(path_part)
        if not candidate.is_absolute():
            candidate = path.parent / candidate
        try:
            candidate = candidate.resolve()
        except OSError:
            pass

        if not candidate.exists():
            errors.append(f"{rel(path)}: broken local link -> {target}")


def check_managed_docs(texts: dict[Path, str], errors: list[str]) -> None:
    md_dir = ROOT / "md"
    local_optional_names = {path.name for path in LOCAL_OPTIONAL.values()}
    actual_md = sorted(
        (path.name for path in md_dir.glob("*.md") if path.name not in local_optional_names),
        key=str.lower,
    )
    expected_md = sorted(
        (
            MANAGED["architecture"].name,
            MANAGED["experience"].name,
            MANAGED["release_draft"].name,
        ),
        key=str.lower,
    )
    if actual_md != expected_md:
        errors.append(
            "tracked md/ must contain exactly: " + ", ".join(expected_md)
            + " (plus optional local-only files " + ", ".join(sorted(local_optional_names)) + ")"
            + "; actual tracked: " + (", ".join(actual_md) or "(empty)")
        )

    for key, path in MANAGED.items():
        if not path.exists():
            errors.append(f"Missing managed document {key}: {rel(path)}")

    agents_path = MANAGED["AGENTS.md"]
    agents_text = texts.get(agents_path, "")
    if agents_text:
        for marker in AGENTS_MARKERS:
            if marker not in agents_text:
                errors.append(f"AGENTS.md missing required marker: {marker}")

    architecture_path = MANAGED["architecture"]
    architecture_text = texts.get(architecture_path, "")
    for marker in ARCHITECTURE_FORBIDDEN:
        if marker in architecture_text:
            errors.append(f"Architecture contains task-log content: {marker}")
    expected_domains = (
        "项目定位",
        "Gradle 模块",
        "Binder 分发与授权",
        "Dhizuku / Device Owner",
        "IStorageProxy",
        "Android 虚拟机",
    )
    for domain in expected_domains:
        if domain not in architecture_text:
            errors.append(f"Architecture missing domain section/content: {domain}")

    experience_path = MANAGED["experience"]
    experience_text = texts.get(experience_path, "")
    for domain in ("PowerShell / 编码", "JDK / Gradle", "ADB", "模拟器", "手机 / 测试数据"):
        if domain not in experience_text:
            errors.append(f"Experience document missing section: {domain}")

    draft_path = MANAGED["release_draft"]
    draft_text = texts.get(draft_path, "")
    if "STATUS: ACCUMULATING" not in draft_text:
        errors.append("Release draft is missing STATUS: ACCUMULATING.")
    draft_sections = (
        "新功能",
        "修复",
        "性能与功耗",
        "兼容性与稳定性",
        "其他用户可见变化",
        "发布前检查",
    )
    positions = []
    for section in draft_sections:
        heading = f"## {section}"
        count = draft_text.count(heading)
        if count != 1:
            errors.append(f"Release draft section {section!r} count is {count}, expected 1.")
        else:
            positions.append(draft_text.index(heading))
    if positions and positions != sorted(positions):
        errors.append("Release draft sections are not in the required order.")

    local_sop_path = LOCAL_OPTIONAL["fdroid_sop"]
    if local_sop_path.exists():
        fdroid_sop_text = texts.get(local_sop_path, "")
        for marker in ("AllowedAPKSigningKeys", "build-reference-apk.sh", "--upload"):
            if marker not in fdroid_sop_text:
                errors.append(f"Local F-Droid SOP missing required content marker: {marker}")

    managed_texts = {
        key: texts.get(path, "")
        for key, path in {**MANAGED, **LOCAL_OPTIONAL}.items()
        if texts.get(path, "")
    }
    for key, text in managed_texts.items():
        headings = [match.group(2).strip() for match in HEADING_RE.finditer(text)]
        duplicates = [
            heading for heading, count in Counter(headings).items()
            if count > 1 and heading
        ]
        for heading in duplicates:
            errors.append(f"{key}: duplicate heading: {heading}")


def main() -> int:
    if len(sys.argv) >= 2:
        root = Path(sys.argv[1]).resolve()
        if root != ROOT:
            print(f"ROOT_MISMATCH expected={ROOT} actual={root}", file=sys.stderr)
            return 2

    errors: list[str] = []
    markdown_files = discover_markdown()
    texts: dict[Path, str] = {}

    for path in markdown_files:
        try:
            raw = path.read_bytes()
            text = raw.decode("utf-8")
        except UnicodeDecodeError as exc:
            errors.append(f"{rel(path)}: invalid UTF-8: {exc}")
            continue

        texts[path] = text
        if "\ufffd" in text:
            errors.append(f"{rel(path)}: contains U+FFFD replacement character")
        if "锟" in text:
            errors.append(f"{rel(path)}: contains likely mojibake marker 锟")
        check_links(path, text, errors)

    check_managed_docs(texts, errors)

    print(f"DOCS_SCANNED={len(markdown_files)}")
    print(f"MANAGED_DOCS={len(MANAGED)}")
    if errors:
        print("PROJECT_DOCS=FAIL")
        for error in errors:
            print(f"ERROR: {error}")
        return 1

    print("PROJECT_DOCS=PASS")
    print("ENCODING=UTF8")
    print("LOCAL_LINKS=VALID")
    print("MANAGED_SECTIONS=VALID")
    print("RELEASE_DRAFT_STRUCTURE=VALID")
    print("DOCUMENT_SIZE_LIMIT=NONE")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
