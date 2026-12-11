#!/usr/bin/env python3
"""
Generic Reproducible Google Play Store & GitHub README Asset Generator

Generates Google Play Store marketing screenshots (Phone 1080x1920,
10-inch Tablet 1920x1200), Feature Graphic (1024x500), and Dark/Light
GitHub README hero banners (1800x600) from a declarative JSON config.

Usage:
    python3 generate_listing_assets.py --config path/to/config.json [--repo-root .]

Requirements:
    - Python 3.9+
    - Pillow (pip3 install pillow)
    - Google Chrome or Chromium (set CHROME_BIN env var if non-standard path)
"""

from __future__ import annotations

import argparse
import html
import json
import os
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path
from typing import Any

from PIL import Image, ImageDraw

GRAIN_SVG_URI = (
    "url(\"data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' width='220' height='220'%3E"
    "%3Cfilter id='n'%3E%3CfeTurbulence type='fractalNoise' baseFrequency='.92' numOctaves='3' "
    "stitchTiles='stitch'/%3E%3CfeColorMatrix type='saturate' values='0'/%3E%3C/filter%3E"
    "%3Crect width='100%25' height='100%25' filter='url(%23n)'/%3E%3C/svg%3E\")"
)


def find_chrome() -> str:
    env_bin = os.environ.get("CHROME_BIN")
    if env_bin and Path(env_bin).exists():
        return env_bin
    candidates = [
        "/Applications/Google Chrome.app/Contents/MacOS/Google Chrome",
        "/Applications/Chromium.app/Contents/MacOS/Chromium",
        "/Applications/Brave Browser.app/Contents/MacOS/Brave Browser",
        shutil.which("google-chrome"),
        shutil.which("chromium"),
        shutil.which("chromium-browser"),
    ]
    for candidate in candidates:
        if candidate and Path(candidate).exists():
            return str(candidate)
    raise RuntimeError(
        "Google Chrome or Chromium not found. Install Chrome or set CHROME_BIN."
    )


def resolve_path(rel_or_abs: str, repo_root: Path) -> Path:
    p = Path(rel_or_abs)
    return p if p.is_absolute() else (repo_root / p).resolve()


def crop_screenshot(
    src_path: Path, dst_path: Path, top_frac: float, bottom_frac: float
) -> Path:
    im = Image.open(src_path).convert("RGB")
    w, h = im.size
    top = int(round(h * top_frac))
    bottom = int(round(h * (1.0 - bottom_frac)))
    im.crop((0, top, w, bottom)).save(dst_path, "PNG")
    return dst_path


def build_font_head(brand: dict[str, Any], repo_root: Path) -> tuple[str, str]:
    family = brand.get("font_family", "system-ui")
    display_family = brand.get("display_font_family", "")
    head_links = ""
    font_face_blocks: list[str] = []

    woff2 = brand.get("font_woff2", "")
    bold_woff2 = brand.get("font_bold_woff2", "")
    if woff2:
        font_uri = resolve_path(woff2, repo_root).as_uri()
        weight_range = "400" if bold_woff2 else "100 900"
        font_face_blocks.append(f"""
        @font-face {{
          font-family: '{family}';
          src: url('{font_uri}') format('woff2');
          font-weight: {weight_range};
          font-style: normal;
        }}""")

    if bold_woff2:
        bold_uri = resolve_path(bold_woff2, repo_root).as_uri()
        font_face_blocks.append(f"""
        @font-face {{
          font-family: '{family}';
          src: url('{bold_uri}') format('woff2');
          font-weight: 700;
          font-style: normal;
        }}""")

    display_woff2 = brand.get("display_font_woff2", "")
    if display_family and display_woff2:
        display_uri = resolve_path(display_woff2, repo_root).as_uri()
        font_face_blocks.append(f"""
        @font-face {{
          font-family: '{display_family}';
          src: url('{display_uri}') format('woff2');
          font-weight: 400;
          font-style: normal;
        }}""")

    google_css = brand.get("google_fonts_css", "")
    if google_css:
        head_links = f'<link rel="stylesheet" href="{html.escape(google_css)}" />'

    return head_links, "\n".join(font_face_blocks)


def base_css(
    theme: dict[str, str],
    brand: dict[str, Any],
    font_face_css: str,
    width: int,
    height: int,
) -> str:
    family = brand.get("font_family", "system-ui")
    display_family = brand.get("display_font_family", "")
    display_css = (
        f"h1, .left-headline, .right-headline, .headline, .title {{ "
        f"font-family: '{display_family}', '{family}', sans-serif !important; "
        f"font-weight: 400 !important; letter-spacing: -0.01em !important; }}"
        if display_family
        else ""
    )
    accent = brand.get("accent", "#F8654B")
    grain_opacity = theme.get("grain_opacity", "0.04") if brand.get("enable_grain", True) else "0"
    return f"""
    {font_face_css}
    * {{ box-sizing: border-box; margin: 0; padding: 0; }}
    html, body {{
      width: {width}px;
      height: {height}px;
      overflow: hidden;
      font-family: '{family}', -apple-system, BlinkMacSystemFont, 'Segoe UI', sans-serif;
      background-color: {theme['bg']};
      background-image: {theme.get('bg_accent', 'none')};
      color: {theme['ink']};
      -webkit-font-smoothing: antialiased;
      position: relative;
    }}
    {display_css}
    .grain {{
      position: absolute;
      inset: 0;
      background-image: {GRAIN_SVG_URI};
      opacity: {grain_opacity};
      pointer-events: none;
      z-index: 1;
    }}
    .eyebrow {{
      display: inline-flex;
      align-items: center;
      gap: 10px;
      padding: 10px 22px;
      border-radius: 999px;
      background: {theme['eyebrow_bg']};
      border: 1.5px solid {theme['eyebrow_border']};
      color: {theme['eyebrow_ink']};
      font-size: 21px;
      font-weight: 580;
      letter-spacing: 0.12em;
      text-transform: uppercase;
      line-height: 1;
    }}
    .eyebrow-dot {{
      width: 9px;
      height: 9px;
      border-radius: 50%;
      background: {accent};
      flex-shrink: 0;
    }}
    """


def render_html_to_png(
    chrome_bin: str,
    html_content: str,
    width: int,
    height: int,
    out_png: Path,
    tmp_dir: Path,
    scale: int = 1,
) -> None:
    html_file = tmp_dir / f"{out_png.stem}.html"
    raw_png = tmp_dir / f"{out_png.stem}_raw.png"
    html_file.write_text(html_content, encoding="utf-8")

    cmd = [
        chrome_bin,
        "--headless=new",
        "--disable-gpu",
        "--no-sandbox",
        "--hide-scrollbars",
        f"--force-device-scale-factor={scale}",
        f"--window-size={width},{height}",
        f"--screenshot={raw_png}",
        html_file.resolve().as_uri(),
    ]
    res = subprocess.run(cmd, capture_output=True, text=True)
    if res.returncode != 0 or not raw_png.exists():
        raise RuntimeError(f"Chrome rendering failed for {out_png.name}:\n{res.stderr}")

    im = Image.open(raw_png).convert("RGB")
    expected_scaled = (width * scale, height * scale)
    if im.size != expected_scaled:
        im = im.crop(
            (0, 0, min(im.width, expected_scaled[0]), min(im.height, expected_scaled[1]))
        )
    if im.size != (width, height):
        im = im.resize((width, height), Image.Resampling.LANCZOS)
    out_png.parent.mkdir(parents=True, exist_ok=True)
    im.save(out_png, "PNG", optimize=True)


def build_phone_hero_html(
    hero_cfg: dict[str, Any],
    themes: dict[str, dict[str, str]],
    brand: dict[str, Any],
    head_links: str,
    font_face_css: str,
    icon_uri: str,
    primary_uri: str,
    secondary_uri: str,
) -> str:
    theme = themes[hero_cfg.get("theme", "dark")]
    css = base_css(theme, brand, font_face_css, 2160, 1920)
    layout = hero_cfg.get("layout", "tablet_panoramic")

    if layout == "phone_panoramic":
        devices_css = f"""
        .device-primary {{
          position: absolute;
          left: 580px;
          top: 760px;
          width: 720px;
          padding: 20px;
          border-radius: 62px;
          background: linear-gradient(145deg, #2E2A26 0%, #181614 100%);
          border: 2px solid rgba(255, 255, 255, 0.16);
          box-shadow: {theme['bezel_shadow']};
          transform: rotate(-8deg);
          z-index: 4;
        }}
        .device-primary-inner {{ border-radius: 44px; overflow: hidden; background: #FFF; }}
        .device-primary img {{ display: block; width: 100%; }}
        .device-secondary {{
          position: absolute;
          left: 1220px;
          top: 860px;
          width: 680px;
          padding: 18px;
          border-radius: 58px;
          background: #181614;
          border: 2px solid rgba(255, 255, 255, 0.12);
          box-shadow: {theme['bezel_shadow']};
          transform: rotate(6deg);
          z-index: 3;
        }}
        .device-secondary img {{ display: block; width: 100%; border-radius: 42px; }}
        """
    else:
        devices_css = f"""
        .device-secondary {{
          position: absolute;
          left: 1190px;
          top: 1220px;
          width: 1160px;
          padding: 22px;
          border-radius: 40px;
          background: #1B1917;
          border: 2px solid rgba(255, 255, 255, 0.14);
          box-shadow: {theme['bezel_shadow']};
          transform: rotate(4.5deg);
        }}
        .device-secondary img {{ display: block; width: 100%; border-radius: 22px; }}
        .device-primary {{
          position: absolute;
          left: 140px;
          top: 820px;
          width: 1760px;
          padding: 28px;
          border-radius: 48px;
          background: linear-gradient(145deg, #2E2A26 0%, #191715 100%);
          border: 2px solid rgba(255, 255, 255, 0.18);
          box-shadow: 0 56px 120px rgba(0, 0, 0, 0.65), 0 18px 40px rgba(0, 0, 0, 0.45);
          transform: rotate(-6.5deg);
          z-index: 4;
        }}
        .device-primary-inner {{ background: #FFF; border-radius: 26px; overflow: hidden; }}
        .device-primary img {{ display: block; width: 100%; }}
        """

    pills_html = "".join(
        f'<div class="pill">{html.escape(p)}</div>' for p in hero_cfg.get("pills", [])
    )

    return f"""<!doctype html>
<html>
<head><meta charset="utf-8">{head_links}<style>
{css}
.canvas {{ position: relative; width: 2160px; height: 1920px; z-index: 2; }}
.grid-lines {{
  position: absolute; inset: 0;
  background-image:
    linear-gradient(to right, rgba(255, 255, 255, 0.04) 1px, transparent 1px),
    linear-gradient(to bottom, rgba(255, 255, 255, 0.04) 1px, transparent 1px);
  background-size: 120px 120px;
  mask-image: radial-gradient(circle at 50% 45%, black 30%, transparent 82%);
  pointer-events: none;
}}
.left-copy {{ position: absolute; left: 88px; top: 112px; width: 904px; }}
.brand-row {{ display: flex; align-items: center; gap: 24px; margin-bottom: 44px; }}
.app-icon {{ width: 92px; height: 92px; border-radius: 22px; box-shadow: 0 12px 30px rgba(0,0,0,0.35); }}
.left-headline {{ font-size: 90px; font-weight: 460; line-height: 1.03; letter-spacing: -0.03em; margin-bottom: 28px; }}
.left-subtitle {{ font-size: 33px; font-weight: 380; line-height: 1.38; color: {theme['ink_sub']}; max-width: 820px; margin-bottom: 34px; }}
.hero-pills {{ display: flex; gap: 14px; }}
.pill {{
  padding: 12px 24px; border-radius: 999px;
  background: rgba(255,255,255,0.08); border: 1.5px solid rgba(255,255,255,0.20);
  color: {theme['ink']}; font-size: 22px; font-weight: 520; letter-spacing: 0.06em;
}}
.right-copy {{ position: absolute; left: 1168px; top: 124px; width: 840px; }}
.right-headline {{ font-size: 76px; font-weight: 440; line-height: 1.06; letter-spacing: -0.025em; margin-top: 28px; margin-bottom: 24px; }}
.right-subtitle {{ font-size: 33px; font-weight: 380; line-height: 1.38; color: {theme['ink_sub']}; }}
{devices_css}
</style></head>
<body>
  <div class="grain"></div>
  <div class="canvas">
    <div class="grid-lines"></div>
    <div class="left-copy">
      <div class="brand-row">
        <img class="app-icon" src="{icon_uri}" alt="App icon" />
        <div class="eyebrow"><span class="eyebrow-dot"></span>{html.escape(hero_cfg['eyebrow'])}</div>
      </div>
      <h1 class="left-headline">{html.escape(hero_cfg['headline'])}</h1>
      <p class="left-subtitle">{html.escape(hero_cfg['subtitle'])}</p>
      <div class="hero-pills">{pills_html}</div>
    </div>
    <div class="right-copy">
      <div class="eyebrow"><span class="eyebrow-dot"></span>{html.escape(hero_cfg['right_eyebrow'])}</div>
      <h2 class="right-headline">{html.escape(hero_cfg['right_headline'])}</h2>
      <p class="right-subtitle">{html.escape(hero_cfg.get('right_subtitle', ''))}</p>
    </div>
    <div class="device-secondary"><img src="{secondary_uri}" alt="Secondary screen" /></div>
    <div class="device-primary"><div class="device-primary-inner"><img src="{primary_uri}" alt="Primary screen" /></div></div>
  </div>
</body>
</html>
"""


def build_phone_slide_html(
    slide_cfg: dict[str, Any],
    themes: dict[str, dict[str, str]],
    brand: dict[str, Any],
    head_links: str,
    font_face_css: str,
    screenshot_uri: str,
) -> str:
    theme = themes[slide_cfg.get("theme", "light")]
    css = base_css(theme, brand, font_face_css, 1080, 1920)
    return f"""<!doctype html>
<html>
<head><meta charset="utf-8">{head_links}<style>
{css}
.canvas {{
  position: relative; width: 1080px; height: 1920px;
  display: flex; flex-direction: column; align-items: center;
  padding: 96px 76px 0 76px; z-index: 2;
}}
.header {{
  text-align: center; display: flex; flex-direction: column;
  align-items: center; justify-content: center;
  height: 370px; margin-bottom: 44px;
}}
.headline {{
  font-size: 72px; font-weight: 460; line-height: 1.06; letter-spacing: -0.028em;
  color: {theme['ink']}; margin-top: 28px; margin-bottom: 22px; max-width: 920px;
}}
.subtitle {{ font-size: 31px; font-weight: 380; line-height: 1.36; color: {theme['ink_sub']}; max-width: 820px; }}
.phone-frame {{
  width: 784px; flex: 1;
  background: linear-gradient(180deg, #2A2622 0%, #181614 100%);
  border-radius: 68px 68px 0 0; padding: 22px 22px 0 22px;
  border: 2px solid rgba(255,255,255,0.14); border-bottom: none;
  box-shadow: {theme['bezel_shadow']};
  display: flex; flex-direction: column; overflow: hidden;
}}
.phone-screen {{ width: 100%; flex: 1; border-radius: 48px 48px 0 0; overflow: hidden; background: #FFF; }}
.phone-screen img {{ display: block; width: 100%; height: auto; }}
</style></head>
<body>
  <div class="grain"></div>
  <div class="canvas">
    <div class="header">
      <div class="eyebrow"><span class="eyebrow-dot"></span>{html.escape(slide_cfg['eyebrow'])}</div>
      <h1 class="headline">{html.escape(slide_cfg['headline'])}</h1>
      <p class="subtitle">{html.escape(slide_cfg['subtitle'])}</p>
    </div>
    <div class="phone-frame"><div class="phone-screen"><img src="{screenshot_uri}" alt="" /></div></div>
  </div>
</body>
</html>
"""


def build_tablet_slide_html(
    slide_cfg: dict[str, Any],
    themes: dict[str, dict[str, str]],
    brand: dict[str, Any],
    head_links: str,
    font_face_css: str,
    screenshot_uri: str,
    icon_uri: str,
    show_icon: bool,
) -> str:
    theme = themes[slide_cfg.get("theme", "dark")]
    accent = brand.get("accent", "#F8654B")
    css = base_css(theme, brand, font_face_css, 1920, 1200)
    icon_html = f'<img class="app-icon" src="{icon_uri}" alt="App icon" />' if show_icon else ""
    return f"""<!doctype html>
<html>
<head><meta charset="utf-8">{head_links}<style>
{css}
.canvas {{
  position: relative; width: 1920px; height: 1200px;
  display: flex; align-items: center; gap: 72px; padding: 84px 88px; z-index: 2;
}}
.copy-col {{ width: 640px; flex-shrink: 0; display: flex; flex-direction: column; align-items: flex-start; }}
.brand-row {{ display: flex; align-items: center; gap: 20px; margin-bottom: 34px; }}
.app-icon {{ width: 74px; height: 74px; border-radius: 18px; box-shadow: 0 10px 24px rgba(0,0,0,0.32); }}
.eyebrow {{ font-size: 19px; padding: 9px 18px; }}
.headline {{ font-size: 68px; font-weight: 450; line-height: 1.06; letter-spacing: -0.028em; margin-bottom: 26px; }}
.subtitle {{ font-size: 28px; font-weight: 380; line-height: 1.42; color: {theme['ink_sub']}; }}
.divider {{ width: 72px; height: 4px; border-radius: 2px; background: {accent}; margin-top: 40px; }}
.device-col {{ flex: 1; display: flex; justify-content: center; align-items: center; }}
.tablet-frame {{
  width: 100%; padding: 22px; border-radius: 38px;
  background: linear-gradient(145deg, #2D2925 0%, #181614 100%);
  border: 2px solid rgba(255,255,255,0.14); box-shadow: {theme['bezel_shadow']};
}}
.tablet-screen {{ width: 100%; border-radius: 20px; overflow: hidden; background: #FFF; }}
.tablet-screen img {{ display: block; width: 100%; height: auto; }}
</style></head>
<body>
  <div class="grain"></div>
  <div class="canvas">
    <div class="copy-col">
      <div class="brand-row">{icon_html}<div class="eyebrow"><span class="eyebrow-dot"></span>{html.escape(slide_cfg['eyebrow'])}</div></div>
      <h1 class="headline">{html.escape(slide_cfg['headline'])}</h1>
      <p class="subtitle">{html.escape(slide_cfg['subtitle'])}</p>
      <div class="divider"></div>
    </div>
    <div class="device-col"><div class="tablet-frame"><div class="tablet-screen"><img src="{screenshot_uri}" alt="" /></div></div></div>
  </div>
</body>
</html>
"""


def build_feature_graphic_html(
    fg_cfg: dict[str, Any],
    themes: dict[str, dict[str, str]],
    brand: dict[str, Any],
    head_links: str,
    font_face_css: str,
    icon_uri: str,
    screenshot_uris: list[str],
    repo_root: Path | None = None,
) -> str:
    theme = themes[fg_cfg.get("theme", "dark")]
    layout = fg_cfg.get("layout", "single_tablet")
    css = base_css(theme, brand, font_face_css, 1024, 500)
    pills_html = "".join(f'<span class="fg-pill">{html.escape(p)}</span>' for p in fg_cfg.get("pills", []))

    is_light_ink = theme.get("ink", "#F3F7F2").upper().startswith("#1") or theme.get("ink", "").upper().startswith("#0")
    grid_color = theme.get("grid_color", "rgba(24, 29, 24, 0.05)" if is_light_ink else "rgba(255, 255, 255, 0.04)")
    pill_bg = theme.get("pill_bg", "rgba(24, 29, 24, 0.09)" if is_light_ink else "rgba(255, 255, 255, 0.08)")
    pill_border = theme.get("pill_border", "rgba(24, 29, 24, 0.22)" if is_light_ink else "rgba(255, 255, 255, 0.20)")

    bg_image_css = ""
    if theme.get("bg_image") and repo_root is not None:
        bg_uri = resolve_path(theme["bg_image"], repo_root).as_uri()
        bg_image_css = f"""
.bg-image {{
  position: absolute; inset: 0;
  background-image: url('{bg_uri}');
  background-size: cover; background-position: center;
  z-index: 0; pointer-events: none;
}}"""
        bg_image_div = '<div class="bg-image"></div>'
    else:
        bg_image_div = ""

    if layout == "three_phone_fan":
        if len(screenshot_uris) != 3:
            raise ValueError("feature_graphic layout 'three_phone_fan' requires exactly 3 screenshot slots [left, center, right].")
        left_uri, center_uri, right_uri = screenshot_uris
        device_css = """
/* Symmetric 3-phone V-fan on the right: upright hero center phone on top, two fanned phones tucked behind */
.fan-stage {
  position: absolute; left: 525px; top: 0; width: 499px; height: 500px;
}
.fan-phone {
  position: absolute;
  background: linear-gradient(145deg, #2E2A26 0%, #181614 100%);
  border: 1.5px solid rgba(255,255,255,0.20);
  overflow: hidden;
}
.fan-phone-screen {
  width: 100%; height: 100%; overflow: hidden; background: #FFF;
}
.fan-phone-screen img { display: block; width: 100%; height: auto; }
.fan-left {
  left: 44px; top: 108px; width: 176px; height: 390px;
  padding: 6px; border-radius: 24px;
  box-shadow: 0 20px 44px rgba(0,0,0,0.48);
  transform: rotate(-10deg); transform-origin: center center; z-index: 2;
}
.fan-left .fan-phone-screen { border-radius: 18px; }
.fan-right {
  left: 276px; top: 108px; width: 176px; height: 390px;
  padding: 6px; border-radius: 24px;
  box-shadow: 0 20px 44px rgba(0,0,0,0.48);
  transform: rotate(10deg); transform-origin: center center; z-index: 2;
}
.fan-right .fan-phone-screen { border-radius: 18px; }
.fan-center {
  left: 152px; top: 56px; width: 194px; height: 425px;
  padding: 7px; border-radius: 26px;
  box-shadow: 0 32px 70px rgba(0,0,0,0.68), 0 10px 24px rgba(0,0,0,0.48);
  transform: rotate(0deg); z-index: 4;
}
.fan-center .fan-phone-screen { border-radius: 20px; }
"""
        device_html = f"""
    <div class="fan-stage">
      <div class="fan-phone fan-left"><div class="fan-phone-screen"><img src="{left_uri}" alt="" /></div></div>
      <div class="fan-phone fan-right"><div class="fan-phone-screen"><img src="{right_uri}" alt="" /></div></div>
      <div class="fan-phone fan-center"><div class="fan-phone-screen"><img src="{center_uri}" alt="" /></div></div>
    </div>"""
    elif layout == "two_phone_stagger":
        if len(screenshot_uris) != 2:
            raise ValueError("feature_graphic layout 'two_phone_stagger' requires exactly 2 screenshot slots [back, front].")
        back_uri, front_uri = screenshot_uris
        device_css = """
/* Dual staggered phones: larger readable screens with depth separation */
.stagger-stage {
  position: absolute; left: 530px; top: 0; width: 494px; height: 500px;
}
.stagger-phone {
  position: absolute;
  background: linear-gradient(145deg, #2E2A26 0%, #181614 100%);
  border: 1.5px solid rgba(255,255,255,0.20);
  overflow: hidden;
}
.stagger-screen {
  width: 100%; height: 100%; overflow: hidden; background: #FFF;
}
.stagger-screen img { display: block; width: 100%; height: auto; }
.stagger-back {
  left: 56px; top: 96px; width: 188px; height: 410px;
  padding: 6px; border-radius: 25px;
  box-shadow: 0 22px 48px rgba(0,0,0,0.48);
  transform: rotate(-7deg); transform-origin: center center; z-index: 2;
}
.stagger-back .stagger-screen { border-radius: 19px; }
.stagger-front {
  left: 224px; top: 44px; width: 204px; height: 440px;
  padding: 7px; border-radius: 27px;
  box-shadow: 0 34px 74px rgba(0,0,0,0.66), 0 12px 26px rgba(0,0,0,0.46);
  transform: rotate(3deg); transform-origin: center center; z-index: 4;
}
.stagger-front .stagger-screen { border-radius: 20px; }
"""
        device_html = f"""
    <div class="stagger-stage">
      <div class="stagger-phone stagger-back"><div class="stagger-screen"><img src="{back_uri}" alt="" /></div></div>
      <div class="stagger-phone stagger-front"><div class="stagger-screen"><img src="{front_uri}" alt="" /></div></div>
    </div>"""
    elif layout == "tablet_and_phone":
        if len(screenshot_uris) != 2:
            raise ValueError("feature_graphic layout 'tablet_and_phone' requires tablet_slot + phone_slot.")
        tablet_uri, phone_uri = screenshot_uris
        device_css = """
/* Multi-device pairing: landscape tablet in back + upright phone in foreground */
.combo-stage {
  position: absolute; left: 528px; top: 0; width: 496px; height: 500px;
}
.combo-tablet {
  position: absolute; left: 16px; top: 68px; width: 472px; padding: 11px;
  border-radius: 20px; background: linear-gradient(145deg, #2E2A26 0%, #191715 100%);
  border: 1.5px solid rgba(255,255,255,0.20);
  box-shadow: 0 24px 56px rgba(0,0,0,0.52);
  transform: rotate(-3deg); z-index: 2;
}
.combo-tablet img { display: block; width: 100%; border-radius: 10px; }
.combo-phone {
  position: absolute; left: 268px; top: 108px; width: 174px; height: 382px; padding: 6px;
  border-radius: 24px; background: linear-gradient(145deg, #2E2A26 0%, #181614 100%);
  border: 1.5px solid rgba(255,255,255,0.22);
  box-shadow: 0 32px 68px rgba(0,0,0,0.68), 0 10px 24px rgba(0,0,0,0.48);
  transform: rotate(4deg); z-index: 4; overflow: hidden;
}
.combo-phone-screen { width: 100%; height: 100%; border-radius: 18px; overflow: hidden; background: #FFF; }
.combo-phone-screen img { display: block; width: 100%; height: auto; }
"""
        device_html = f"""
    <div class="combo-stage">
      <div class="combo-tablet"><img src="{tablet_uri}" alt="" /></div>
      <div class="combo-phone"><div class="combo-phone-screen"><img src="{phone_uri}" alt="" /></div></div>
    </div>"""
    else:
        device_css = """
/* Large angled device with focal content inside the safe zone and natural right-edge bleed */
.device {
  position: absolute; left: 540px; top: 64px; width: 540px; padding: 13px;
  border-radius: 24px; background: linear-gradient(145deg, #2E2A26 0%, #191715 100%);
  border: 1.5px solid rgba(255,255,255,0.20);
  box-shadow: 0 28px 64px rgba(0,0,0,0.58), 0 10px 24px rgba(0,0,0,0.42);
  transform: rotate(-4deg); z-index: 3;
}
.device img { display: block; width: 100%; border-radius: 12px; }
"""
        device_html = f'<div class="device"><img src="{screenshot_uris[0]}" alt="" /></div>'

    return f"""<!doctype html>
<html>
<head><meta charset="utf-8">{head_links}<style>
{css}
{bg_image_css}
.canvas {{ position: relative; width: 1024px; height: 500px; z-index: 2; overflow: hidden; }}
.grid-lines {{
  position: absolute; inset: 0;
  background-image:
    linear-gradient(to right, {grid_color} 1px, transparent 1px),
    linear-gradient(to bottom, {grid_color} 1px, transparent 1px);
  background-size: 48px 48px;
  mask-image: radial-gradient(ellipse at 50% 50%, black 35%, transparent 88%);
  pointer-events: none;
}}
/* Keep brand logo, title, slogan & pills strictly inside Google Play's 15% safe zone (x>=154, y=76..424) */
.left {{ position: absolute; left: 152px; top: 50%; transform: translateY(-50%); width: 356px; z-index: 5; }}
.brand {{ display: flex; align-items: center; gap: 12px; margin-bottom: 16px; }}
.app-icon {{ width: 52px; height: 52px; border-radius: 13px; box-shadow: 0 8px 18px rgba(0,0,0,0.38); }}
.eyebrow {{ font-size: 11px; padding: 5px 12px; gap: 6px; letter-spacing: 0.1em; }}
.eyebrow-dot {{ width: 5px; height: 5px; }}
.title {{ font-size: 46px; font-weight: 480; line-height: 1.05; letter-spacing: -0.025em; margin-bottom: 12px; }}
.subtitle {{ font-size: 18px; font-weight: 380; line-height: 1.38; color: {theme['ink_sub']}; margin-bottom: 20px; }}
.pills {{ display: flex; gap: 8px; }}
.fg-pill {{
  padding: 6px 14px; border-radius: 999px; background: {pill_bg};
  border: 1px solid {pill_border}; color: {theme['ink']};
  font-size: 12.5px; font-weight: 520; letter-spacing: 0.06em;
}}
{device_css}
</style></head>
<body>
  {bg_image_div}
  <div class="grain"></div>
  <div class="canvas">
    <div class="grid-lines"></div>
    <div class="left">
      <div class="brand">
        <img class="app-icon" src="{icon_uri}" alt="App icon" />
        <div class="eyebrow"><span class="eyebrow-dot"></span>{html.escape(fg_cfg['eyebrow'])}</div>
      </div>
      <h1 class="title">{html.escape(fg_cfg['title'])}</h1>
      <p class="subtitle">{html.escape(fg_cfg['subtitle'])}</p>
      <div class="pills">{pills_html}</div>
    </div>
    {device_html}
  </div>
</body>
</html>
"""


def build_readme_banner_html(
    banner_cfg: dict[str, Any],
    themes: dict[str, dict[str, str]],
    brand: dict[str, Any],
    head_links: str,
    font_face_css: str,
    icon_uri: str,
    primary_uri: str,
    secondary_uri: str,
    phone_uri: str | None,
    theme_name: str,
) -> str:
    theme = themes[theme_name]
    is_dark = theme_name == "dark"
    css = base_css(theme, brand, font_face_css, 1800, 600)
    grid_color = "rgba(255,255,255,0.045)" if is_dark else "rgba(29,30,34,0.055)"
    pill_bg = "rgba(255,255,255,0.08)" if is_dark else "rgba(29,30,34,0.06)"
    pill_border = "rgba(255,255,255,0.20)" if is_dark else "rgba(29,30,34,0.16)"
    pills_html = "".join(f'<span class="banner-pill">{html.escape(p)}</span>' for p in banner_cfg.get("pills", []))
    phone_html = (
        f'<div class="device-phone"><div class="device-phone-screen"><img src="{phone_uri}" alt="" /></div></div>'
        if phone_uri
        else ""
    )
    return f"""<!doctype html>
<html>
<head><meta charset="utf-8">{head_links}<style>
{css}
.canvas {{ position: relative; width: 1800px; height: 600px; z-index: 2; overflow: hidden; }}
.grid-lines {{
  position: absolute; inset: 0;
  background-image: linear-gradient(to right, {grid_color} 1px, transparent 1px), linear-gradient(to bottom, {grid_color} 1px, transparent 1px);
  background-size: 72px 72px; mask-image: radial-gradient(ellipse at 64% 50%, black 25%, transparent 82%);
}}
.left {{ position: absolute; left: 76px; top: 76px; width: 720px; z-index: 5; }}
.brand {{ display: flex; align-items: center; gap: 20px; margin-bottom: 28px; }}
.app-icon {{ width: 76px; height: 76px; border-radius: 18px; box-shadow: 0 10px 26px rgba(0,0,0,0.3); }}
.eyebrow {{ font-size: 15px; padding: 8px 16px; gap: 8px; }}
.eyebrow-dot {{ width: 7px; height: 7px; }}
.title {{ font-size: 80px; font-weight: 480; line-height: 1.02; letter-spacing: -0.028em; margin-bottom: 18px; }}
.subtitle {{ font-size: 27px; font-weight: 380; line-height: 1.36; color: {theme['ink_sub']}; max-width: 640px; margin-bottom: 34px; }}
.pills {{ display: flex; gap: 12px; }}
.banner-pill {{
  padding: 9px 20px; border-radius: 999px; background: {pill_bg};
  border: 1.5px solid {pill_border}; color: {theme['ink']};
  font-size: 16px; font-weight: 520; letter-spacing: 0.07em;
}}
.device-secondary {{
  position: absolute; left: 1210px; top: 175px; width: 660px; padding: 14px;
  border-radius: 26px; background: #1B1917; border: 1.5px solid rgba(255,255,255,0.14);
  box-shadow: {theme['bezel_shadow']}; transform: rotate(5.5deg); z-index: 2;
}}
.device-secondary img {{ display: block; width: 100%; border-radius: 14px; }}
.device-primary {{
  position: absolute; left: 845px; top: 66px; width: 720px; padding: 16px;
  border-radius: 28px; background: linear-gradient(145deg, #2E2A26 0%, #191715 100%);
  border: 1.5px solid rgba(255,255,255,0.20); box-shadow: {theme['bezel_shadow']};
  transform: rotate(-4deg); z-index: 3;
}}
.device-primary-inner {{ background: #FFF; border-radius: 14px; overflow: hidden; }}
.device-primary img {{ display: block; width: 100%; }}
.device-phone {{
  position: absolute; left: 1470px; top: 168px; width: 248px; padding: 10px 10px 0 10px;
  border-radius: 32px 32px 0 0; background: linear-gradient(180deg, #2B2723 0%, #181614 100%);
  border: 1.5px solid rgba(255,255,255,0.22); border-bottom: none;
  box-shadow: {theme['bezel_shadow']}; transform: rotate(3.5deg); z-index: 4;
}}
.device-phone-screen {{ width: 100%; border-radius: 22px 22px 0 0; overflow: hidden; background: #FFF; }}
.device-phone-screen img {{ display: block; width: 100%; height: auto; }}
</style></head>
<body>
  <div class="grain"></div>
  <div class="canvas">
    <div class="grid-lines"></div>
    <div class="left">
      <div class="brand">
        <img class="app-icon" src="{icon_uri}" alt="App icon" />
        <div class="eyebrow"><span class="eyebrow-dot"></span>{html.escape(banner_cfg['eyebrow'])}</div>
      </div>
      <h1 class="title">{html.escape(banner_cfg['title'])}</h1>
      <p class="subtitle">{html.escape(banner_cfg['subtitle'])}</p>
      <div class="pills">{pills_html}</div>
    </div>
    <div class="device-secondary"><img src="{secondary_uri}" alt="" /></div>
    <div class="device-primary"><div class="device-primary-inner"><img src="{primary_uri}" alt="" /></div></div>
    {phone_html}
  </div>
</body>
</html>
"""


def build_preview_grid(
    phone_files: list[Path],
    tablet_files: list[Path],
    feature_graphic: Path | None,
    out_path: Path,
) -> None:
    pad, gap = 32, 18
    p_w, p_h = 220, 391
    t_w, t_h = 268, 168
    fg_w, fg_h = 614, 300

    row1_w = len(phone_files) * p_w + max(0, len(phone_files) - 1) * gap
    row2_w = len(tablet_files) * t_w + max(0, len(tablet_files) - 1) * gap
    total_w = max(row1_w, row2_w, fg_w if feature_graphic else 0) + pad * 2

    total_h = pad
    if phone_files:
        total_h += 34 + p_h + 44
    if tablet_files:
        total_h += 34 + t_h + 44
    if feature_graphic:
        total_h += 34 + fg_h
    total_h += pad

    sheet = Image.new("RGB", (total_w, total_h), (255, 255, 255))
    draw = ImageDraw.Draw(sheet)
    y = pad

    if phone_files:
        draw.text((pad, y), "PHONE GALLERY (1080x1920) - Slides 1 & 2 panoramic hero", fill=(30, 30, 30))
        y += 34
        for i, pf in enumerate(phone_files):
            sheet.paste(Image.open(pf).resize((p_w, p_h), Image.Resampling.LANCZOS), (pad + i * (p_w + gap), y))
        y += p_h + 44

    if tablet_files:
        draw.text((pad, y), "10-INCH TABLET GALLERY (1920x1200)", fill=(30, 30, 30))
        y += 34
        for i, tf in enumerate(tablet_files):
            sheet.paste(Image.open(tf).resize((t_w, t_h), Image.Resampling.LANCZOS), (pad + i * (t_w + gap), y))
        y += t_h + 44

    if feature_graphic:
        draw.text((pad, y), "FEATURE GRAPHIC (1024x500)", fill=(30, 30, 30))
        y += 34
        sheet.paste(Image.open(feature_graphic).resize((fg_w, fg_h), Image.Resampling.LANCZOS), (pad, y))

    sheet.save(out_path, "PNG", optimize=True)


def main() -> None:
    parser = argparse.ArgumentParser(description="Generate Play Store & README marketing assets.")
    parser.add_argument("--config", required=True, help="Path to JSON config file.")
    parser.add_argument("--repo-root", default=".", help="Repository root for resolving relative paths.")
    args = parser.parse_args()

    repo_root = Path(args.repo_root).resolve()
    config_path = resolve_path(args.config, repo_root)
    if not config_path.exists():
        sys.exit(f"Config not found: {config_path}")

    cfg = json.loads(config_path.read_text(encoding="utf-8"))
    chrome_bin = find_chrome()
    out_dir = resolve_path(cfg["output_dir"], repo_root)
    phone_dir = out_dir / "phone"
    tablet_dir = out_dir / "tablet-10inch"
    phone_dir.mkdir(parents=True, exist_ok=True)

    brand = cfg.get("brand", {})
    themes = cfg["themes"]
    crop_cfg = cfg["crop"]
    head_links, font_face_css = build_font_head(brand, repo_root)
    icon_uri = resolve_path(cfg["app_icon"], repo_root).as_uri()

    with tempfile.TemporaryDirectory(prefix="play_store_assets_") as tmp:
        tmp_dir = Path(tmp)
        cropped_cache: dict[tuple[str, str], str] = {}

        def get_uri(slot: str, crop_mode: str) -> str:
            key = (slot, crop_mode)
            if key in cropped_cache:
                return cropped_cache[key]
            src = resolve_path(cfg["screenshots"][slot], repo_root)
            if not src.exists():
                raise FileNotFoundError(f"Missing screenshot for slot '{slot}': {src}")
            c = crop_cfg[crop_mode]
            dst = tmp_dir / f"{slot}_{crop_mode}.png"
            crop_screenshot(src, dst, c["top"], c["bottom"])
            uri = dst.resolve().as_uri()
            cropped_cache[key] = uri
            return uri

        phone_files: list[Path] = []
        if "phone_hero" in cfg:
            hc = cfg["phone_hero"]
            hero_crop = "phone" if hc.get("layout") == "phone_panoramic" else hc.get("crop_mode", "tablet_fullscreen")
            hero_html = build_phone_hero_html(
                hc, themes, brand, head_links, font_face_css, icon_uri,
                get_uri(hc["primary_slot"], hero_crop),
                get_uri(hc["secondary_slot"], hero_crop),
            )
            pano = tmp_dir / "hero_pano.png"
            render_html_to_png(chrome_bin, hero_html, 2160, 1920, pano, tmp_dir)
            pano_im = Image.open(pano).convert("RGB")
            left, right = phone_dir / "01_hero_left.png", phone_dir / "02_hero_right.png"
            pano_im.crop((0, 0, 1080, 1920)).save(left, "PNG", optimize=True)
            pano_im.crop((1080, 0, 2160, 1920)).save(right, "PNG", optimize=True)
            phone_files.extend([left, right])
            print(f"  ✓ {left}\n  ✓ {right}")

        for slide in cfg.get("phone_slides", []):
            out_png = phone_dir / slide["filename"]
            html_str = build_phone_slide_html(
                slide, themes, brand, head_links, font_face_css,
                get_uri(slide["slot"], slide.get("crop_mode", "phone")),
            )
            render_html_to_png(chrome_bin, html_str, 1080, 1920, out_png, tmp_dir)
            phone_files.append(out_png)
            print(f"  ✓ {out_png}")

        tablet_files: list[Path] = []
        if cfg.get("tablet_slides"):
            tablet_dir.mkdir(parents=True, exist_ok=True)
            for idx, slide in enumerate(cfg["tablet_slides"]):
                out_png = tablet_dir / slide["filename"]
                html_str = build_tablet_slide_html(
                    slide, themes, brand, head_links, font_face_css,
                    get_uri(slide["slot"], slide.get("crop_mode", "tablet")),
                    icon_uri, show_icon=(idx == 0),
                )
                render_html_to_png(chrome_bin, html_str, 1920, 1200, out_png, tmp_dir)
                tablet_files.append(out_png)
                print(f"  ✓ {out_png}")

        def resolve_fg_uris(fg_cfg: dict[str, Any]) -> list[str]:
            fg_layout = fg_cfg.get("layout", "single_tablet")
            if fg_layout in ("three_phone_fan", "two_phone_stagger"):
                fg_crop = fg_cfg.get("crop_mode", "phone")
                return [get_uri(s, fg_crop) for s in fg_cfg["slots"]]
            if fg_layout == "tablet_and_phone":
                t_crop = fg_cfg.get("tablet_crop_mode", "tablet")
                p_crop = fg_cfg.get("phone_crop_mode", "phone")
                return [get_uri(fg_cfg["tablet_slot"], t_crop), get_uri(fg_cfg["phone_slot"], p_crop)]
            fg_crop = fg_cfg.get("crop_mode", "tablet_fullscreen")
            return [get_uri(fg_cfg["slot"], fg_crop)]

        fg_png: Path | None = None
        if "feature_graphic" in cfg:
            fg = cfg["feature_graphic"]
            fg_png = out_dir / "feature-graphic.png"
            fg_html = build_feature_graphic_html(
                fg, themes, brand, head_links, font_face_css, icon_uri, resolve_fg_uris(fg), repo_root
            )
            render_html_to_png(chrome_bin, fg_html, 1024, 500, fg_png, tmp_dir, scale=2)
            print(f"  ✓ {fg_png}")

        if cfg.get("feature_graphic_variants"):
            var_dir = out_dir / "feature-graphic-variants"
            var_dir.mkdir(parents=True, exist_ok=True)
            base_fg = cfg.get("feature_graphic", {})
            var_items: list[tuple[str, Path]] = []
            for v_cfg in cfg["feature_graphic_variants"]:
                merged = {**base_fg, **v_cfg}
                v_png = var_dir / merged["filename"]
                v_html = build_feature_graphic_html(
                    merged, themes, brand, head_links, font_face_css, icon_uri, resolve_fg_uris(merged), repo_root
                )
                render_html_to_png(chrome_bin, v_html, 1024, 500, v_png, tmp_dir, scale=2)
                var_items.append((merged["filename"], v_png))
                print(f"  ✓ {v_png}")

            cols = 3
            rows = (len(var_items) + cols - 1) // cols
            cw, ch, gap, pad = 512, 250, 18, 24
            sheet = Image.new("RGB", (pad * 2 + cols * cw + (cols - 1) * gap, pad * 2 + rows * (ch + 28) + (rows - 1) * gap), (245, 245, 245))
            draw = ImageDraw.Draw(sheet)
            for idx, (fname, vp) in enumerate(var_items):
                r, c = divmod(idx, cols)
                x = pad + c * (cw + gap)
                y = pad + r * (ch + 28 + gap)
                sheet.paste(Image.open(vp).resize((cw, ch), Image.Resampling.LANCZOS), (x, y))
                draw.text((x + 4, y + ch + 6), fname, fill=(30, 30, 30))
            v_grid = out_dir / "feature-graphic-variants-grid.png"
            sheet.save(v_grid, "PNG", optimize=True)
            print(f"  ✓ {v_grid}")

        if "readme_banner" in cfg:
            bc = cfg["readme_banner"]
            t_crop = bc.get("tablet_crop_mode", "tablet_fullscreen")
            p_uri = get_uri(bc["primary_slot"], t_crop)
            s_uri = get_uri(bc["secondary_slot"], t_crop)
            ph_uri = get_uri(bc["phone_slot"], "phone") if bc.get("phone_slot") else None
            variants: list[tuple[str, str]] = []
            if "output_path_dark" in bc:
                variants.append(("dark", bc["output_path_dark"]))
            if "output_path_light" in bc:
                variants.append(("light" if "light" in themes else "paper", bc["output_path_light"]))
            for t_name, out_rel in variants:
                b_png = resolve_path(out_rel, repo_root)
                b_html = build_readme_banner_html(
                    bc, themes, brand, head_links, font_face_css, icon_uri, p_uri, s_uri, ph_uri, t_name
                )
                render_html_to_png(chrome_bin, b_html, 1800, 600, b_png, tmp_dir, scale=2)
                print(f"  ✓ {b_png}")

        preview_png = out_dir / "preview-grid.png"
        build_preview_grid(phone_files, tablet_files, fg_png, preview_png)
        print(f"  ✓ {preview_png}")


if __name__ == "__main__":
    main()
