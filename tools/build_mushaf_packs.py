#!/usr/bin/env python3
"""Build the sixty mushaf page packs and the manifest that describes them.

Run from the repository root:  python3 tools/build_mushaf_packs.py

Reads mushaf/pages/001.webp … 604.webp, writes
  dist/mushaf-packs/mushaf-001.zip … mushaf-060.zip   (ZIP_STORED: webp is already compressed)
  app/src/main/assets/content/mushaf_packs.json       (per-pack size, sha256, url)
  app/src/main/assets/content/mushaf/mushaf-001.zip   (the pack that ships inside the APK)

The manifest is generated from the files that were just written, so its hashes are always the
hashes of what was uploaded. Nothing here needs the network and nothing is uploaded.
"""
import hashlib
import json
import os
import shutil
import sys
import zipfile

PAGES = 604
PACKS = 60
REPO = "mohamedtayep/GPrayer-global-free-prayer-android-app"
TAG = "mushaf-pages"
SRC = os.path.join("mushaf", "pages")
OUT = os.path.join("dist", "mushaf-packs")
MANIFEST = os.path.join("app", "src", "main", "assets", "content", "mushaf_packs.json")
BUNDLED = os.path.join("app", "src", "main", "assets", "content", "mushaf", "mushaf-001.zip")


def bounds():
    base, rem = divmod(PAGES, PACKS)
    out, start = [], 1
    for index in range(PACKS):
        size = base + (1 if index < rem else 0)
        out.append((index + 1, start, start + size - 1))
        start += size
    return out


def main():
    missing = [p for p in range(1, PAGES + 1) if not os.path.exists(os.path.join(SRC, f"{p:03d}.webp"))]
    if missing:
        print(f"{len(missing)} pages missing, first: {missing[:5]}", file=sys.stderr)
        return 1
    os.makedirs(OUT, exist_ok=True)
    parts = []
    for index, first, last in bounds():
        name = f"mushaf-{index:03d}.zip"
        path = os.path.join(OUT, name)
        with zipfile.ZipFile(path, "w", zipfile.ZIP_STORED) as archive:
            for page in range(first, last + 1):
                archive.write(os.path.join(SRC, f"{page:03d}.webp"), arcname=f"{page:03d}.webp")
        data = open(path, "rb").read()
        parts.append({
            "index": index,
            "from": first,
            "to": last,
            "bytes": len(data),
            "sha256": hashlib.sha256(data).hexdigest(),
            "url": f"https://github.com/{REPO}/releases/download/{TAG}/{name}",
            "fallbackUrl": "",
            "bundled": index == 1,
        })
    manifest = {"version": 1, "pages": PAGES, "format": "webp", "width": 1240, "parts": parts}
    os.makedirs(os.path.dirname(MANIFEST), exist_ok=True)
    with open(MANIFEST, "w", encoding="utf-8") as handle:
        json.dump(manifest, handle, ensure_ascii=False, indent=1)
        handle.write("\n")
    os.makedirs(os.path.dirname(BUNDLED), exist_ok=True)
    shutil.copy(os.path.join(OUT, "mushaf-001.zip"), BUNDLED)
    total = sum(p["bytes"] for p in parts)
    print(f"{len(parts)} packs, {total / 1e6:.1f} MB total, "
          f"{min(p['bytes'] for p in parts) / 1e6:.2f}-{max(p['bytes'] for p in parts) / 1e6:.2f} MB each")
    return 0


if __name__ == "__main__":
    sys.exit(main())
