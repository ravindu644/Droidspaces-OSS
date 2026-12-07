#!/usr/bin/env python3
"""
Render the release announcement poster for Telegram, in one of the app's own themes.

    python3 scripts/release-post/release_post.py --theme catppuccin
    python3 scripts/release-post/release_post.py --style all --theme all
    python3 scripts/release-post/release_post.py --list-themes

Writes output/release-post/v<version>-<style>-<theme>.png, 3240x3240 (1:1 at 3x). Send it to
Telegram as a file to keep it sharp. Needs Chromium or Chrome on PATH (or CHROME_BIN) and a
network connection for Google Fonts.

Styles:
  cookies   the name, the version in a tilted pill, the app inside two nested cookie shapes
  rack      the logo's three server bars, one line of the news in each
  shapes    a light poster: the theme's light container colour, two Expressive shapes in from
            the corners, and the app upright on the right

Everything on the poster comes from the tree: the version, name and repository from
src/include/droidspaces.h, the date from the release tag, the logo from the launcher icon, the
themes from ThemePalette in Color.kt. The phone shows the Home tab rebuilt in screen.html. Its counts, kernel and Android version are examples, set
by the flags below.
"""

import argparse
import datetime
import html
import math
import os
import re
import secrets
import shutil
import subprocess
import sys
import tempfile

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
HEADER = os.path.join(ROOT, "src/include/droidspaces.h")
APP = os.path.join(ROOT, "Android/app/src/main")
COLOR_KT = os.path.join(APP, "java/com/droidspaces/app/ui/theme/Color.kt")
LOGO_XML = os.path.join(APP, "res/drawable/ic_launcher_foreground.xml")
SITE = "droidspaces.org"
STYLES = ("cookies", "rack", "shapes")

# The launcher icon's viewport is 48x48 with the bars in the middle; this crops to them
LOGO_VIEWBOX = "9.4 11.5 29.2 25"
# GitHub's mark, so the repository line reads as GitHub at a glance
GITHUB_MARK = (
    "M48.854 0C21.839 0 0 22 0 49.217c0 21.756 13.993 40.172 33.405 46.69 2.427.49 3.316-1.059 "
    "3.316-2.362 0-1.141-.08-5.052-.08-9.127-13.59 2.934-16.42-5.867-16.42-5.867-2.184-5.704-5.42-"
    "7.17-5.42-7.17-4.448-3.015.324-3.015.324-3.015 4.934.326 7.523 5.052 7.523 5.052 4.367 7.496 "
    "11.404 5.378 14.235 4.074.404-3.178 1.699-5.378 3.074-6.6-10.839-1.141-22.243-5.378-22.243-"
    "24.283 0-5.378 1.94-9.778 5.014-13.2-.485-1.222-2.184-6.275.486-13.038 0 0 4.125-1.304 13.426 "
    "5.052a46.97 46.97 0 0 1 12.214-1.63c4.125 0 8.33.571 12.213 1.63 9.302-6.356 13.427-5.052 "
    "13.427-5.052 2.67 6.763.97 11.816.485 13.038 3.155 3.422 5.015 7.822 5.015 13.2 0 18.905-"
    "11.404 23.06-22.324 24.283 1.78 1.548 3.316 4.481 3.316 9.126 0 6.6-.08 11.897-.08 13.526 0 "
    "1.304.89 2.853 3.316 2.364 19.412-6.52 33.405-24.935 33.405-46.691C97.707 22 75.788 0 48.854 0z")

# The scheme roles the templates use. The dark ones keep their names (--primary); the light
# ones, which only the shapes style uses, get a light- prefix (--light-primary).
ROLES = ("background", "onSurface", "onSurfaceVariant", "primary", "onPrimary", "secondary",
         "surfaceContainer", "surfaceContainerHighest", "outlineVariant")
LIGHT_ROLES = ("primary", "primaryContainer", "onPrimaryContainer", "tertiary")

# The shapes each style draws, as cookie() arguments: lobes, radius, depth, centre x, y, turn
SHAPES = {
    # the inner cookie is the outer one at 75%, turned 45 degrees so its lobes sit between the
    # outer ones; its widest point stays inside the outer's narrowest
    "cookies": {"cookie_outer": (9, 500, 0.05, 830, 930, 0.2),
                "cookie_inner": (9, 375, 0.05, 830, 930, 0.2 + math.pi / 4)},
    # one in from each corner: a cookie top right, a clover turned into an X bottom left
    "shapes": {"corner_cookie": (9, 246, 0.07, 1020, 50, math.radians(10)),
               "corner_clover": (4, 237, 0.24, 40, 1070, math.pi / 4)},
}


def die(msg):
    sys.exit("release_post: " + msg)


def read(path):
    with open(path, encoding="utf-8") as f:
        return f.read()


def define(name):
    m = re.search(r'#define %s "([^"]*)"' % name, read(HEADER))
    if not m:
        die(f"no {name} in {HEADER}")
    return m.group(1)


def rgb(hex8):
    """Color(0xAARRGGBB) as Compose holds it: floats from 0 to 1."""
    return tuple(int(hex8[i:i + 2], 16) / 255 for i in (2, 4, 6))


def hexc(c):
    # Compose packs an sRGB Color back into 8 bits with (v * 255 + 0.5).toInt()
    return "#" + "".join("%02X" % int(v * 255 + 0.5) for v in c)


def blend(a, b, ratio):
    """Theme.kt's Color.blend: ratio 0 gives a, 1 gives b."""
    return tuple(x * (1 - ratio) + y * ratio for x, y in zip(a, b))


def derive_dark(p, s):
    """darkColorSchemeFor() in Theme.kt, for the roles the poster uses. Keep it in step."""
    k = lambda v: rgb("FF" + v)
    return {
        "background": blend(k("121212"), p, 0.15),
        "onSurface": k("E2E2E6"),
        "onSurfaceVariant": k("C6C6CA"),
        "primary": p,
        "onPrimary": blend(p, (0, 0, 0), 0.70),
        "secondary": s,
        "surfaceContainer": blend(k("1E1E22"), p, 0.20),
        "surfaceContainerHighest": blend(k("333338"), p, 0.25),
        "outlineVariant": blend(k("46464A"), p, 0.30),
    }


def derive_light(p, t):
    """lightColorSchemeFor() in Theme.kt, for the roles the poster uses. Keep it in step."""
    return {
        "primary": p,
        "primaryContainer": blend(p, (1, 1, 1), 0.55),
        "onPrimaryContainer": blend(p, (0, 0, 0), 0.55),
        "tertiary": t,
    }


def palettes():
    """ThemePalette's entries in app order: key -> (display name, {role: '#RRGGBB'})."""
    src = read(COLOR_KT)
    start, end = src.find("enum class ThemePalette"), src.find("companion object")
    if start < 0 or end < 0:
        die(f"cannot find ThemePalette in {COLOR_KT}")
    body = src[start:end]
    entries = list(re.finditer(r"^    ([A-Z][A-Z_]*)\($", body, re.M))
    out = {}
    for i, m in enumerate(entries):
        block = body[m.end():entries[i + 1].start() if i + 1 < len(entries) else len(body)]
        name = re.search(r'displayName = "([^"]+)"', block)
        seeds = dict(re.findall(r"(\w+(?:Dark|Light)) = Color\(0x([0-9A-Fa-f]{8})\)", block))

        def scheme(kind, roles, derive, seed_names):
            # a palette read off a real Material You scheme carries every role itself; the
            # others are blended from their seeds the way Theme.kt does it
            fixed = re.search(rf"fixed{kind} = {kind.lower()}ColorScheme\((.*?)\n\s*\),", block, re.S)
            if fixed:
                have = {k: rgb(v) for k, v in re.findall(r"(\w+) = Color\(0x([0-9A-Fa-f]{8})\)", fixed.group(1))}
            elif all(n in seeds for n in seed_names):
                have = derive(*(rgb(seeds[n]) for n in seed_names))
            else:
                die(f"{m.group(1)} in {COLOR_KT} has neither fixed{kind} nor {kind.lower()} seeds")
            missing = [r for r in roles if r not in have]
            if missing:
                die(f"cannot read {m.group(1)}'s {kind.lower()} scheme from {COLOR_KT}: missing {missing}")
            return {r: hexc(have[r]) for r in roles}

        if not name:
            die(f"cannot read {m.group(1)}'s displayName from {COLOR_KT}")
        colors = scheme("Dark", ROLES, derive_dark, ("primaryDark", "secondaryDark"))
        light = scheme("Light", LIGHT_ROLES, derive_light, ("primaryLight", "tertiaryLight"))
        colors.update({"light-" + r: c for r, c in light.items()})
        out[m.group(1).lower()] = (name.group(1), colors)
    if not out:
        die(f"no palettes found in {COLOR_KT}")
    return out


def pick_theme(arg, themes):
    want = re.sub(r"[^a-z]", "", arg.lower())
    for key, (name, _) in themes.items():
        if want in (re.sub(r"[^a-z]", "", key), re.sub(r"[^a-z]", "", name.lower())):
            return key
    die(f"no theme '{arg}'. Themes: " + ", ".join(themes))


def release_date(version):
    """The tag's commit date in local time, or today when the tag does not exist yet."""
    r = subprocess.run(["git", "-C", ROOT, "log", "-1", "--format=%cI", "v" + version],
                       capture_output=True, text=True)
    d = (datetime.datetime.fromisoformat(r.stdout.strip()).astimezone().date()
         if r.returncode == 0 and r.stdout.strip() else datetime.date.today())
    return f"{d.day} {d:%B %Y}"


def cookie(lobes, r, amp, cx, cy, rot, steps=240):
    """A Material 3 Expressive cookie shape as an SVG path: r(t) = r (1 + amp cos(lobes t))."""
    pts = []
    for i in range(steps):
        t = 2 * math.pi * i / steps
        rr = r * (1 + amp * math.cos(lobes * t))
        pts.append(f"{cx + rr * math.cos(t + rot):.1f},{cy + rr * math.sin(t + rot):.1f}")
    return "M" + " L".join(pts) + "Z"


def fill(template, values):
    page = read(os.path.join(HERE, template))
    for k, v in values.items():
        page = page.replace("{{" + k + "}}", str(v))
    left = re.findall(r"\{\{\w+\}\}", page)
    if left:
        die(f"{template} has unfilled placeholders: {', '.join(sorted(set(left)))}")
    return page


def chromium():
    for n in (os.environ.get("CHROME_BIN"), "chromium", "chromium-browser", "google-chrome",
              "google-chrome-stable", "chrome"):
        if n and shutil.which(n):
            return shutil.which(n)
    die("needs Chromium or Chrome on PATH, or CHROME_BIN")


def render(page, png, width, height, scale):
    """Headless Chromium screenshot. The virtual time budget lets the web fonts arrive first."""
    subprocess.run([chromium(), "--headless=new", "--hide-scrollbars", f"--window-size={width},{height}",
                    f"--force-device-scale-factor={scale}", "--virtual-time-budget=6000",
                    f"--screenshot={png}", "file://" + page],
                   check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    if not os.path.exists(png):
        die(f"Chromium wrote no {png}")


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--theme", default="broccoli", help="a ThemePalette name, or all (default: broccoli, the app's default)")
    ap.add_argument("--style", default="cookies", help="cookies, rack, shapes, or all (default: cookies)")
    ap.add_argument("--list-themes", action="store_true", help="print the themes and exit")
    ap.add_argument("--version", help="default: DS_VERSION")
    ap.add_argument("--date", help='default: the tag\'s date, else today, as "6 December 2026"')
    ap.add_argument("--containers", type=int, default=6, help="screen: containers count (default 6)")
    ap.add_argument("--running", type=int, default=4, help="screen: running count (default 4)")
    ap.add_argument("--android", default="16 (36)", help='screen: Android version (default "16 (36)")')
    ap.add_argument("--kernel", help="screen: kernel release (default: a made-up GKI one)")
    ap.add_argument("--arch", default="aarch64", help="screen: architecture (default aarch64)")
    ap.add_argument("--abis", default="arm64-v8a, armeabi-v7a, armeabi", help="screen: supported ABIs")
    a = ap.parse_args()

    themes = palettes()
    if a.list_themes:
        for key, (name, scheme) in themes.items():
            print(f"{key:12} {name:12} primary {scheme['primary']}  background {scheme['background']}")
        return
    if a.running > a.containers:
        die("--running cannot be more than --containers")
    keys = list(themes) if a.theme == "all" else [pick_theme(a.theme, themes)]
    styles = STYLES if a.style == "all" else [a.style]
    if any(s not in STYLES for s in styles):
        die(f"no style '{a.style}'. Styles: {', '.join(STYLES)}, all")

    version = a.version or define("DS_VERSION")
    repo = define("DS_REPO").split("github.com/")[-1]
    logo = "".join(f'<path d="{d}"/>' for d in re.findall(r'android:pathData="([^"]+)"', read(LOGO_XML)))
    if not logo:
        die(f"no pathData in {LOGO_XML}")
    links = (f'<div class="links"><span><svg class="gh" viewBox="0 0 98 96"><path d="{GITHUB_MARK}"/></svg>'
             f'{html.escape(repo)}</span><span><svg class="ds" viewBox="{LOGO_VIEWBOX}">{logo}</svg>{SITE}</span></div>')
    date = a.date or release_date(version)
    common = {
        "version": html.escape(version),
        "date": html.escape(date), "logo": logo, "logo_viewbox": LOGO_VIEWBOX, "links": links,
        "github_mark": GITHUB_MARK, "repo": html.escape(repo), "site": SITE,
        "poster_css": read(os.path.join(HERE, "poster.css")),
        "containers": a.containers, "running": a.running,
        "android": html.escape(a.android), "arch": html.escape(a.arch), "abis": html.escape(a.abis),
        "kernel": html.escape(a.kernel or f"6.12.38-android16-5-g{secrets.token_hex(6)}"),
    }
    out_dir = os.path.join(ROOT, "output", "release-post")
    os.makedirs(out_dir, exist_ok=True)

    for key in keys:
        name, scheme = themes[key]
        values = dict(common, colors=";".join(f"--{r}:{c}" for r, c in scheme.items()))
        with tempfile.TemporaryDirectory() as tmp:
            if any(s != "rack" for s in styles):
                page = os.path.join(tmp, "screen.html")
                with open(page, "w", encoding="utf-8") as f:
                    f.write(fill("screen.html", values))
                # the phone draws at 367 dpi: 1080x2340 pixels are 471x1020 dp at 2.29375
                render(page, os.path.join(tmp, "screen.png"), 471, 1020, 2.29375)
            for style in styles:
                v = dict(values, **{k: cookie(*args) for k, args in SHAPES.get(style, {}).items()})
                page = os.path.join(tmp, f"poster-{style}.html")
                with open(page, "w", encoding="utf-8") as f:
                    f.write(fill(f"poster-{style}.html", v))
                png = os.path.join(out_dir, f"v{version}-{style}-{key}.png")
                render(page, png, 1080, 1080, 3)
                print(os.path.relpath(png, ROOT))


if __name__ == "__main__":
    main()
