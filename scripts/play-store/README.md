# Play Store Asset Generator

Reproducible pipeline to generate Google Play Store screenshots, Feature Graphic, and GitHub README hero banners for **Remote Notify**.

## Prerequisites
- Python 3.9+
- Pillow (`pip3 install pillow`)
- Google Chrome / Chromium (`CHROME_BIN` env var optional)

## Usage
```bash
python3 scripts/play-store/generate_listing_assets.py \
  --config scripts/play-store/config.v1.25.json
```

## Outputs
- `project-resources/google-play/generated/v1.25/phone/01..06.png` (`1080×1920`)
- `project-resources/google-play/generated/v1.25/tablet-10in/01..05.png` (`1920×1200`)
- `project-resources/google-play/generated/v1.25/feature-graphic.png` (`1024×500`)
- `project-resources/google-play/generated/v1.25/preview-grid.png` (local QA only — do not upload)
- `project-resources/gh-banner/readme-banner-{dark,light}.png` (`1800×600`)
