#!/usr/bin/env python3
"""Convert web favicon/icon-pack zips into Android adaptive launcher icon resources.

Input: assets/icons/*.zip, each containing favicon.svg (plus optional site.webmanifest).
Output: generated mipmap PNG layers, adaptive-icon XML, and values/icon_colors.xml.

Requires rsvg-convert (librsvg) for SVG rasterization.
Usage: python3 scripts/convert_icon_zips.py [--input assets/icons] [--res app/src/main/res]
"""

from __future__ import annotations

import argparse
import copy
import json
import re
import shutil
import subprocess
import sys
import tempfile
import zipfile
from pathlib import Path
import xml.etree.ElementTree as ET

SVG_NS = "http://www.w3.org/2000/svg"
ET.register_namespace("", SVG_NS)

DENSITIES = {
    "mdpi": 1.0,
    "hdpi": 1.5,
    "xhdpi": 2.0,
    "xxhdpi": 3.0,
    "xxxhdpi": 4.0,
}


def q(tag: str) -> str:
    return f"{{{SVG_NS}}}{tag}"


def sanitize_name(stem: str) -> str:
    name = re.sub(r"[^a-z0-9_]+", "_", stem.lower()).strip("_")
    if not name or not name[0].isalpha():
        raise ValueError(f"cannot derive a valid resource name from {stem!r}")
    return name


def parse_number(value: str | None) -> float | None:
    if value is None:
        return None
    m = re.match(r"^\s*(-?(?:\d+(?:\.\d*)?|\.\d+))", value)
    return float(m.group(1)) if m else None


def svg_viewbox(root: ET.Element) -> tuple[float, float]:
    vb = root.attrib.get("viewBox")
    if vb:
        parts = re.split(r"[\s,]+", vb.strip())
        if len(parts) == 4:
            return float(parts[2]), float(parts[3])
    w = parse_number(root.attrib.get("width"))
    h = parse_number(root.attrib.get("height"))
    return (w or 512.0), (h or 512.0)


def css_hex_to_android(value: str) -> str:
    value = value.strip().lstrip("#")
    if len(value) == 3:
        value = "".join(c * 2 for c in value)
    if len(value) == 6:
        return "#FF" + value.upper()
    if len(value) == 8:
        # CSS #RRGGBBAA -> Android #AARRGGBB
        r, g, b, a = value[0:2], value[2:4], value[4:6], value[6:8]
        return ("#" + a + r + g + b).upper()
    raise ValueError(f"unsupported colour {value!r}")


def is_background_rect(el: ET.Element, vw: float, vh: float) -> bool:
    if el.tag != q("rect"):
        return False
    w = parse_number(el.attrib.get("width"))
    h = parse_number(el.attrib.get("height"))
    if w is None or h is None:
        return False
    return w >= 0.95 * vw and h >= 0.95 * vh


def background_colour(svg_text: str, root: ET.Element, vw: float, vh: float, manifest: dict | None) -> str:
    for child in root:
        if is_background_rect(child, vw, vh):
            fill = child.attrib.get("fill", "")
            if fill.startswith("#"):
                return css_hex_to_android(fill)
    if manifest:
        for key in ("background_color", "theme_color"):
            val = manifest.get(key)
            if isinstance(val, str) and val.startswith("#"):
                return css_hex_to_android(val)
    # Fall back to the first opaque rect fill in the document.
    for el in root.iter():
        if el.tag == q("rect"):
            fill = el.attrib.get("fill", "")
            if fill.startswith("#"):
                return css_hex_to_android(fill)
    raise ValueError("could not determine icon background colour")


def strip_background(root: ET.Element, vw: float, vh: float) -> None:
    for child in list(root):
        if is_background_rect(child, vw, vh):
            root.remove(child)


def make_foreground(root: ET.Element, vw: float, vh: float) -> ET.Element:
    fg = copy.deepcopy(root)
    strip_background(fg, vw, vh)
    fg.attrib["width"] = str(int(vw))
    fg.attrib["height"] = str(int(vh))
    return fg


def make_monochrome(root: ET.Element, vw: float, vh: float) -> ET.Element:
    mono = make_foreground(root, vw, vh)
    # Drop gradient/pattern definitions; every paint becomes white with original alpha.
    for parent in list(mono.iter()):
        for child in list(parent):
            if child.tag == q("defs"):
                parent.remove(child)
    for el in mono.iter():
        if not isinstance(el.tag, str) or not el.tag.startswith(f"{{{SVG_NS}}}"):
            continue
        for attr, opacity_attr in (("fill", "fill-opacity"), ("stroke", "stroke-opacity")):
            val = el.attrib.get(attr)
            if val is None:
                continue
            alpha = 1.0
            lower = val.strip().lower()
            if lower.startswith("url("):
                pass
            elif lower in ("none", "transparent"):
                continue
            elif val.strip().startswith("#"):
                hexval = val.strip()[1:]
                if len(hexval) == 3:
                    hexval = "".join(c * 2 for c in hexval)
                if len(hexval) == 8:
                    alpha = int(hexval[6:8], 16) / 255.0
                elif len(hexval) not in (6,):
                    continue
            else:
                continue
            el.attrib[attr] = "#FFFFFF"
            if alpha < 1.0:
                existing = parse_number(el.attrib.get(opacity_attr)) or 1.0
                el.attrib[opacity_attr] = f"{existing * alpha:.4f}".rstrip("0").rstrip(".")
    return mono


def write_svg(root: ET.Element, path: Path) -> None:
    tree = ET.ElementTree(root)
    tree.write(path, encoding="utf-8", xml_declaration=True)


def render(svg: Path, png: Path, size: int, rsvg: str) -> None:
    png.parent.mkdir(parents=True, exist_ok=True)
    subprocess.run(
        [rsvg, "-w", str(size), "-h", str(size), "-o", str(png), str(svg)],
        check=True,
        stdout=subprocess.DEVNULL,
        stderr=subprocess.PIPE,
    )


def convert_zip(zip_path: Path, res_dir: Path, rsvg: str, tmp: Path) -> tuple[str, str]:
    name = sanitize_name(zip_path.stem)
    with zipfile.ZipFile(zip_path) as zf:
        try:
            svg_bytes = zf.read("favicon.svg")
        except KeyError as exc:
            raise ValueError(f"{zip_path.name}: missing favicon.svg") from exc
        manifest = None
        try:
            manifest = json.loads(zf.read("site.webmanifest").decode("utf-8"))
        except Exception:
            manifest = None
    try:
        root = ET.fromstring(svg_bytes)
    except ET.ParseError as exc:
        raise ValueError(f"{zip_path.name}: invalid favicon.svg: {exc}") from exc
    vw, vh = svg_viewbox(root)
    bg = background_colour(svg_bytes.decode("utf-8", "replace"), root, vw, vh, manifest)
    fg = make_foreground(root, vw, vh)
    mono = make_monochrome(root, vw, vh)

    work = tmp / name
    work.mkdir(parents=True, exist_ok=True)
    full_svg = work / "full.svg"
    fg_svg = work / "foreground.svg"
    mono_svg = work / "monochrome.svg"
    # Rewrite the full SVG with an explicit canvas size for consistent rasterisation.
    full = copy.deepcopy(root)
    full.attrib["width"] = str(int(vw))
    full.attrib["height"] = str(int(vh))
    write_svg(full, full_svg)
    write_svg(fg, fg_svg)
    write_svg(mono, mono_svg)

    adaptive = res_dir / "mipmap-anydpi-v26" / f"ic_launcher_{name}.xml"
    adaptive.parent.mkdir(parents=True, exist_ok=True)
    adaptive.write_text(
        '<?xml version="1.0" encoding="utf-8"?>\n'
        '<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">\n'
        f'    <background android:drawable="@color/ic_launcher_background_{name}" />\n'
        f'    <foreground android:drawable="@mipmap/ic_launcher_{name}_foreground" />\n'
        f'    <monochrome android:drawable="@mipmap/ic_launcher_{name}_monochrome" />\n'
        '</adaptive-icon>\n',
        encoding="utf-8",
    )

    for density, scale in DENSITIES.items():
        folder = res_dir / f"mipmap-{density}"
        render(full_svg, folder / f"ic_launcher_{name}.png", round(48 * scale), rsvg)
        render(fg_svg, folder / f"ic_launcher_{name}_foreground.png", round(108 * scale), rsvg)
        render(mono_svg, folder / f"ic_launcher_{name}_monochrome.png", round(108 * scale), rsvg)
    return name, bg


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--input", default="assets/icons", help="folder with web icon-pack .zip files")
    parser.add_argument("--res", default="app/src/main/res", help="Android res directory")
    args = parser.parse_args()

    rsvg = shutil.which("rsvg-convert")
    if rsvg is None:
        print("error: rsvg-convert is required (install librsvg2-tools)", file=sys.stderr)
        return 1
    input_dir = Path(args.input)
    res_dir = Path(args.res)
    zips = sorted(input_dir.glob("*.zip"))
    if not zips:
        print(f"error: no .zip files in {input_dir}", file=sys.stderr)
        return 1

    colors: dict[str, str] = {}
    with tempfile.TemporaryDirectory(prefix="polars-icons-") as td:
        tmp = Path(td)
        for zip_path in zips:
            name, bg = convert_zip(zip_path, res_dir, rsvg, tmp)
            colors[name] = bg
            print(f"converted {zip_path.name} -> ic_launcher_{name} ({bg})")

    values = res_dir / "values"
    values.mkdir(parents=True, exist_ok=True)
    lines = [
        '<?xml version="1.0" encoding="utf-8"?>',
        "<!-- Generated by scripts/convert_icon_zips.py from assets/icons/*.zip. -->",
        "<resources>",
    ]
    for name in sorted(colors):
        lines.append(f'    <color name="ic_launcher_background_{name}">{colors[name]}</color>')
    lines.append("</resources>")
    (values / "icon_colors.xml").write_text("\n".join(lines) + "\n", encoding="utf-8")
    print(f"wrote {values / 'icon_colors.xml'}")
    print("Add manifest aliases, AppIcon entries, and localized labels for the generated ic_launcher_<name> resources.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
