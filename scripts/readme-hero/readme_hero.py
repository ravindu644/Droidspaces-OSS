#!/usr/bin/env python3
"""
Render the README hero, in English and Chinese, and the website's link preview from the same art.

    python3 scripts/readme-hero/readme_hero.py
    python3 scripts/readme-hero/readme_hero.py --shot new-terminal.png

Writes Documentation/resources/readme/hero.png and hero-zh.png (1920x1080), and
output/readme-hero/og-image.png (1200x630), which goes to droidspaces.github.io as
assets/images/og-image.png. Needs Chromium or Chrome on PATH (or CHROME_BIN) and a network
connection for the Chinese font; the Latin one is the app's own.

The binary size comes from README.md, the logo from the launcher icon. The front phone shows
containers.webp, the Containers tab, and the one behind it terminal.webp, the app's terminal. Both
are 1080 px wide captures with the phone's status bar and gesture bar cropped off, as the website's
screenshots are. In the hero about the first 1800 px of the front one are visible, in the link
preview about 50 px less: after a new capture, check that neither edge cuts through a line of text.
"""

import argparse
import html
import os
import re
import sys
import tempfile

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
sys.path.insert(0, os.path.join(HERE, "..", "release-post"))
import release_post as rp  # noqa: E402  render, the fonts and the logo are shared with the poster

README = os.path.join(ROOT, "README.md")
OUT = os.path.join(ROOT, "Documentation/resources/readme")

# Each language's words. {kb} is the size README.md states.
LANGS = {
    "en": {"file": "hero.png", "headline_size": 112,
           "headline": "Real Linux<br>on Android,<br>systemd and all.",
           "subline": "Droidspaces runs full Linux distributions directly on your phone's own kernel. "
                      "No emulation, no virtual machine.",
           "pills": ("systemd and OpenRC", "Runs Docker", "One binary, about {kb} KB")},
    # CJK glyphs are wider, so the headline is set smaller to keep the longest line clear of the phone
    "zh": {"file": "hero-zh.png", "headline_size": 70,
           "headline": "真正的 Linux，<br>运行在 Android 上，<br>systemd 等功能一应俱全。",
           "subline": "Droidspaces 可直接在手机自身的内核上运行完整的 Linux 发行版。无需模拟，也无需虚拟机。",
           "pills": ("支持 systemd 和 OpenRC", "支持运行 Docker", "单个二进制文件约 {kb} KB")},
}


def binary_kb():
    m = re.search(r"binary of about (\d+) KB", rp.read(README))
    if not m:
        rp.die(f"cannot find 'binary of about N KB' in {README}")
    return m.group(1)


def page(lang, shots, shift):
    words = LANGS[lang]
    kb = binary_kb()
    logo = "".join(f'<path d="{d}"/>' for d in re.findall(r'android:pathData="([^"]+)"', rp.read(rp.LOGO_XML)))
    values = {
        "fonts": rp.FONTS,
        "lang": "zh-CN" if lang == "zh" else lang,
        "shift": shift,
        "headline_size": words["headline_size"],
        # the headline's line breaks are part of the design, so it is the one value not escaped
        "headline": words["headline"],
        "subline": html.escape(words["subline"]),
        "pills": "".join(f"<span>{html.escape(p.format(kb=kb))}</span>" for p in words["pills"]),
        "logo": logo, "logo_viewbox": rp.LOGO_VIEWBOX,
        **{name: "file://" + os.path.abspath(path) for name, path in shots.items()},
    }
    out = rp.read(os.path.join(HERE, "hero.html"))
    for k, v in values.items():
        out = out.replace("{{" + k + "}}", str(v))
    left = re.findall(r"\{\{\w+\}\}", out)
    if left:
        rp.die(f"hero.html has unfilled placeholders: {', '.join(sorted(set(left)))}")
    return out


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--shot", default=os.path.join(HERE, "terminal.webp"), help="the terminal, on the phone behind")
    ap.add_argument("--containers", default=os.path.join(HERE, "containers.webp"),
                    help="the Containers tab, on the front phone")
    a = ap.parse_args()
    shots = {"terminal": a.shot, "containers": a.containers}
    for shot in shots.values():
        if not os.path.exists(shot):
            rp.die(f"no screenshot at {shot}")

    og_dir = os.path.join(ROOT, "output", "readme-hero")
    os.makedirs(og_dir, exist_ok=True)
    # The link preview is 1.905:1 and the hero 16:9, so the preview drops 44 px off the top and
    # 28 off the bottom, then renders at 0.625 for 1200x630
    jobs = [(lang, os.path.join(OUT, w["file"]), 0, 1080, 1) for lang, w in LANGS.items()]
    jobs.append(("en", os.path.join(og_dir, "og-image.png"), -44, 1008, 0.625))
    with tempfile.TemporaryDirectory() as tmp:
        for lang, png, shift, height, scale in jobs:
            src = os.path.join(tmp, f"hero-{lang}{shift}.html")
            with open(src, "w", encoding="utf-8") as f:
                f.write(page(lang, shots, shift))
            rp.render(src, png, 1920, height, scale)
            print(os.path.relpath(png, ROOT))


if __name__ == "__main__":
    main()
