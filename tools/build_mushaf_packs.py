#!/usr/bin/env python3
<<<<<<< HEAD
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
=======
"""Build the mushaf page packs and keep the manifest honest.

The manifest at app/src/main/assets/content/mushaf_packs.json lists sixty parts,
each a page range of the 604 Madinah webp pages under mushaf/pages. This script
zips each range into dist/mushaf-packs/mushaf-NNN.zip, then writes the real
byte size and sha256 of every zip back into the manifest, so the hashes in the
repo are the hashes of the files that were actually uploaded, never a value
typed by hand.

The zip layout is fixed: entries stored (not deflated), named 001.webp onwards,
sorted, with one constant timestamp and unix mode 100644, so building the same
pages twice gives the same bytes.

Usage:
  python3 tools/build_mushaf_packs.py            # build all parts
  python3 tools/build_mushaf_packs.py --only 1   # build one part (for a check)
"""

import argparse
import hashlib
import json
import os
import sys
import zipfile

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
PAGES = os.path.join(ROOT, "mushaf", "pages")
MANIFEST = os.path.join(ROOT, "app", "src", "main", "assets", "content", "mushaf_packs.json")
OUT = os.path.join(ROOT, "dist", "mushaf-packs")
BUNDLED = os.path.join(ROOT, "app", "src", "main", "assets", "content", "mushaf")

# Fixed so the same pages always produce the same zip bytes.
STAMP = (2026, 12, 17, 12, 14, 14)
MODE = 0o100644
RELEASE_TAG = "mushaf-pages"
URL_BASE = ("https://github.com/mohamedtayep/GPrayer-global-free-prayer-android-app"
            "/releases/download/" + RELEASE_TAG)


def zip_name(index):
    return "mushaf-%03d.zip" % index


def build_part(part):
    first, last = int(part["from"]), int(part["to"])
    out_path = os.path.join(OUT, zip_name(int(part["index"])))
    with zipfile.ZipFile(out_path, "w", zipfile.ZIP_STORED, allowZip64=True) as z:
        for page in range(first, last + 1):
            name = "%03d.webp" % page
            src = os.path.join(PAGES, name)
            if not os.path.exists(src):
                sys.exit("missing page image: %s" % src)
            info = zipfile.ZipInfo(name, date_time=STAMP)
            info.compress_type = zipfile.ZIP_STORED
            info.create_system = 3
            info.external_attr = MODE << 16
            with open(src, "rb") as fh:
                z.writestr(info, fh.read())
    return out_path


def digest(path):
    h = hashlib.sha256()
    with open(path, "rb") as fh:
        for chunk in iter(lambda: fh.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest(), os.path.getsize(path)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--only", type=int, default=0, help="build just this part index")
    args = ap.parse_args()

    with open(MANIFEST, encoding="utf-8") as fh:
        manifest = json.load(fh)
    parts = manifest["parts"]
    os.makedirs(OUT, exist_ok=True)

    changed = []
    for part in parts:
        if args.only and int(part["index"]) != args.only:
            continue
        path = build_part(part)
        sha, size = digest(path)
        if part.get("sha256") != sha or int(part.get("bytes", -1)) != size:
            changed.append((part["index"], part.get("sha256"), sha, part.get("bytes"), size))
        part["sha256"] = sha
        part["bytes"] = size
        part["url"] = "%s/%s" % (URL_BASE, zip_name(int(part["index"])))
        print("part %02d  pages %d-%d  %d bytes  %s" % (
            int(part["index"]), int(part["from"]), int(part["to"]), size, sha))

    if args.only:
        print("single-part check only; the manifest was not written")
        return

    # The first part also ships inside the APK, so it has to be the same bytes
    # as the uploaded one or the app would verify a file it never downloaded.
    bundled = [p for p in parts if p.get("bundled")]
    if bundled:
        os.makedirs(BUNDLED, exist_ok=True)
        src = os.path.join(OUT, zip_name(int(bundled[0]["index"])))
        dst = os.path.join(BUNDLED, zip_name(int(bundled[0]["index"])))
        with open(src, "rb") as a, open(dst, "wb") as b:
            b.write(a.read())

    with open(MANIFEST, "w", encoding="utf-8") as fh:
        json.dump(manifest, fh, ensure_ascii=False, indent=1)
        fh.write("\n")

    total = sum(int(p["bytes"]) for p in parts)
    print("wrote %s: %d parts, %d bytes total" % (MANIFEST, len(parts), total))
    if changed:
        print("manifest corrected for parts: %s" % ", ".join(str(c[0]) for c in changed))
    else:
        print("every hash already matched the built zips")


if __name__ == "__main__":
    main()
>>>>>>> 71c4156351731324456f83401259f1aac5b53054
