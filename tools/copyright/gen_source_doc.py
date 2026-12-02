#!/usr/bin/env python3
"""生成软件著作权登记用的源代码文档（前 30 页 + 后 30 页）。

口径（中国版权保护中心常见要求）：
- A4 纵版，每页 50 行，正文为程序源代码；
- 页眉含软件名称、版本号与页码，页码从前 30 页到后 30 页连续编号；
- 只截取前后各 30 页，中间部分用省略说明（不体现在页码里，按代理惯例直接从
  第 30 页接第 31 页）。

超长行按 100 字符硬折行并缩进续行，保证每页恰好 50 个物理行、不会溢出到下一页。

用法：
    python tools/copyright/gen_source_doc.py            # 生成 PDF
    python tools/copyright/gen_source_doc.py --html     # 只生成 HTML（调试排版用）
"""

from __future__ import annotations

import argparse
import os
import shutil
import subprocess
import sys
import tempfile
import unicodedata
from pathlib import Path

SOFTWARE_NAME = "AI 编程实训助手"
SOFTWARE_VERSION = "V1.0"
PAGES_PER_SIDE = 30
LINES_PER_PAGE = 50
MAX_COLUMNS = 90

REPO = Path(__file__).resolve().parents[2]
SOURCE_ROOTS = [
    "backend/src/main/java",
    "backend/src/main/resources/mapper",
    "backend/src/main/resources/db/migration",
    "frontend/src",
]
SUFFIXES = {".java", ".xml", ".sql", ".vue", ".ts"}
# 生成物与测试代码排除：软著提交的是「源程序」，展示产品代码而非测试与开发桩。
EXCLUDE_NAME_KEYWORDS = ("types.gen.ts", ".d.ts", ".spec.ts", ".test.ts")
EXCLUDE_PATH_PARTS = ("/__tests__/", "/mocks/")

OUT_DIR = REPO / "docs" / "copyright"
OUT_NAME = "源代码文档_AI编程实训助手_V1.0.pdf"

EDGE_CANDIDATES = [
    r"C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe",
    r"C:\Program Files\Microsoft\Edge\Application\msedge.exe",
]


def collect_files() -> list[Path]:
    files: list[Path] = []
    for root in SOURCE_ROOTS:
        base = REPO / root
        if not base.is_dir():
            continue
        for path in base.rglob("*"):
            if not path.is_file() or path.suffix not in SUFFIXES:
                continue
            if any(keyword in path.name for keyword in EXCLUDE_NAME_KEYWORDS):
                continue
            posix = "/" + path.relative_to(REPO).as_posix()
            if any(part in posix for part in EXCLUDE_PATH_PARTS):
                continue
            files.append(path)
    files.sort(key=lambda p: p.relative_to(REPO).as_posix())
    return files


def shorten(path: str) -> str:
    """把路径压到能放进一行（长包名逐级省略前缀）。"""
    candidates = [
        path,
        path.replace("io/github/dream07code/", ""),
        path.replace("src/main/java/", "").replace("io/github/dream07code/", ""),
    ]
    for candidate in candidates:
        if len(f"---------- {candidate} ----------") <= MAX_COLUMNS:
            return candidate
    return candidates[-1]


def cell_width(char: str) -> int:
    """终端列宽：中日韩全角字符占 2 列，其余 1 列（等宽字体下约等于 2 个半角宽）。"""
    return 2 if unicodedata.east_asian_width(char) in ("W", "F") else 1


def wrap(line: str) -> list[str]:
    """按显示列宽折行（中文算 2 列），续行缩进两格，保证不发生溢出。"""
    out: list[str] = []
    current = ""
    width = 0
    for char in line:
        cells = cell_width(char)
        if width + cells > MAX_COLUMNS:
            out.append(current)
            current = "  " + char
            width = 2 + cells
        else:
            current += char
            width += cells
    out.append(current)
    return out


def display_lines(files: list[Path]) -> list[str]:
    """把源码摊平成「屏幕行」：文件分隔条 + 每个物理行（超长按 100 列折行）。"""
    lines: list[str] = []
    for path in files:
        rel = path.relative_to(REPO).as_posix()
        rel = rel.replace("backend/src/main/", "src/main/").replace("backend/", "")
        rel = rel.replace("frontend/", "")
        lines.extend(wrap(f"---------- {shorten(rel)} ----------"))
        try:
            text = path.read_text(encoding="utf-8", errors="replace")
        except OSError:
            lines.append("/* 读取失败，已跳过 */")
            continue
        for raw in text.splitlines():
            line = raw.replace("\t", "    ").rstrip()
            if not line:
                lines.append("")
                continue
            lines.extend(wrap(line))
    return lines


def page_html(number: int, total: int, body: list[str]) -> str:
    header = (
        f'<div class="hd"><span>{SOFTWARE_NAME} {SOFTWARE_VERSION}</span>'
        f'<span>第 {number} 页 / 共 {total} 页</span></div>'
    )
    code = "\n".join(line.replace("&", "&amp;").replace("<", "&lt;") for line in body)
    return f'<section class="page">{header}<pre class="code">{code}</pre></section>'


def build_html(pages: list[list[str]]) -> str:
    total = len(pages)
    body = "\n".join(page_html(index + 1, total, lines) for index, lines in enumerate(pages))
    return f"""<!DOCTYPE html>
<html lang="zh-CN">
<head>
<meta charset="utf-8">
<title>{SOFTWARE_NAME} {SOFTWARE_VERSION} 源代码文档</title>
<style>
  @page {{ size: A4; margin: 0; }}
  html, body {{ margin: 0; padding: 0; }}
  .page {{
    position: relative;
    box-sizing: border-box;
    width: 210mm; height: 296.9mm;
    padding: 12mm 12mm 10mm;
    page-break-after: always;
    break-after: page;
    overflow: hidden;
  }}
  .page:last-child {{ page-break-after: auto; break-after: auto; }}
  .hd {{
    display: flex; justify-content: space-between;
    font-family: "SimSun", "宋体", serif;
    font-size: 8.5pt; color: #333;
    border-bottom: 0.4pt solid #999;
    padding-bottom: 1.6mm; margin-bottom: 3mm;
  }}
  pre.code {{
    margin: 0;
    font-family: Consolas, "Cascadia Mono", "Microsoft YaHei", monospace;
    font-size: 9pt; line-height: 1.5;
    white-space: pre;
    tab-size: 4;
  }}
</style>
</head>
<body>
{body}
</body>
</html>
"""


def find_browser() -> Path:
    for candidate in EDGE_CANDIDATES:
        path = Path(candidate)
        if path.exists():
            return path
    raise SystemExit("未找到 Edge，无法打印 PDF；可用 --html 只生成 HTML 后手动打印。")


def print_pdf(html_path: Path, pdf_path: Path) -> None:
    browser = find_browser()
    profile = Path(tempfile.mkdtemp(prefix="edge-pdf-"))
    try:
        subprocess.run(
            [
                str(browser),
                "--headless=new",
                "--disable-gpu",
                "--no-pdf-header-footer",
                f"--user-data-dir={profile}",
                f"--print-to-pdf={pdf_path}",
                html_path.as_uri(),
            ],
            check=True,
            stdout=subprocess.DEVNULL,
            stderr=subprocess.DEVNULL,
        )
    finally:
        shutil.rmtree(profile, ignore_errors=True)


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--html", action="store_true", help="只生成 HTML，不打印 PDF")
    args = parser.parse_args()

    files = collect_files()
    lines = display_lines(files)
    need = PAGES_PER_SIDE * LINES_PER_PAGE
    if len(lines) < need * 2:
        raise SystemExit(f"源码行数不足：只有 {len(lines)} 行，无法取前后各 {need} 行")

    head, tail = lines[:need], lines[-need:]
    pages = [head[i : i + LINES_PER_PAGE] for i in range(0, need, LINES_PER_PAGE)]
    pages += [tail[i : i + LINES_PER_PAGE] for i in range(0, need, LINES_PER_PAGE)]

    OUT_DIR.mkdir(parents=True, exist_ok=True)
    build_dir = REPO / "build" / "copyright"
    build_dir.mkdir(parents=True, exist_ok=True)
    html_path = build_dir / "source-code.html"
    html_path.write_text(build_html(pages), encoding="utf-8")

    print(f"源文件 {len(files)} 个，展开后 {len(lines)} 行")
    print(f"取前 {need} 行 + 后 {need} 行 → {len(pages)} 页 × {LINES_PER_PAGE} 行")
    print(f"HTML: {html_path}")

    if not args.html:
        pdf_path = OUT_DIR / OUT_NAME
        print_pdf(html_path, pdf_path)
        print(f"PDF:  {pdf_path}  ({pdf_path.stat().st_size / 1024:.0f} KB)")
    return 0


if __name__ == "__main__":
    sys.exit(main())
