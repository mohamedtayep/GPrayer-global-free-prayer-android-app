#!/usr/bin/env python3
"""يبني values-<tag>/strings.xml من ملف ترجمة TSV (key<TAB>text) ويتحقق من كل شرط.

الاستخدام:  python3 tools/i18n_build.py <tag> <translations.tsv> [--check-only]

الشروط اللي بيتحقق منها (وبيفشل لو واحدة اتكسرت):
  • كل مفتاح في values/strings.xml له سطر في الملف — صفر ناقص.
  • صفر نص فاضي.
  • صفر نص عربي (ما عدا قايمة الاستثناء ALLOWED).
  • نفس عدد ونوع معاملات الصيغة (%1$s · %2$d · %% ...) زي الأصل بالحرف.
"""
import re, sys, io, xml.etree.ElementTree as ET

ALLOWED = {
    "app_name", "about_app_name", "quran_uthmani", "basmala",
    "riwaya_hafs", "occasion_ramadan", "imsakiyya_ramadan_day",
    "lib_tab_hisn", "lib_tab_muslim", "mark_tadabbur", "mark_wird",
    "mushaf_section_hifz", "sheet_tab_hifz", "tajweed_madd",
}
ARABIC = re.compile(r"[\u0600-\u06FF]")
FORMAT = re.compile(r"%(?:\d+\$)?[-#+ 0,(]*\d*(?:\.\d+)?([a-zA-Z%])")

def load_xml(path):
    root = ET.parse(path).getroot()
    out = {}
    for c in root:
        if c.tag == "string" and c.get("name"):
            out[c.get("name")] = "".join(c.itertext())
    return out

def load_tsv(path):
    out = {}
    with io.open(path, encoding="utf-8") as f:
        for line in f:
            if not line.strip() or line.startswith("#"):
                continue
            key, _, text = line.rstrip("\n").partition("\t")
            out[key.strip()] = text
    return out

def placeholders(text):
    return sorted(FORMAT.findall(text))

def main():
    tag, src = sys.argv[1], sys.argv[2]
    check_only = "--check-only" in sys.argv
    base = load_xml("app/src/main/res/values/strings.xml")
    tr = load_tsv(src)
    problems = []
    for key, ar in base.items():
        if key not in tr:
            problems.append("ناقص: " + key); continue
        text = tr[key]
        if not text.strip():
            problems.append("فاضي: " + key); continue
        if key not in ALLOWED and ARABIC.search(text):
            problems.append("عربي في ترجمة أجنبية: " + key); continue
        if placeholders(ar) != placeholders(text):
            problems.append("معاملات الصيغة مختلفة: %s (%s != %s)" % (key, placeholders(ar), placeholders(text)))
    extra = [k for k in tr if k not in base]
    if extra:
        problems.append("مفاتيح مش موجودة في الأصل: " + ", ".join(extra[:10]))
    if problems:
        print("فشل التحقق (%d):" % len(problems))
        for p in problems[:40]:
            print("  " + p)
        sys.exit(1)
    print("تمام: %d مفتاح، صفر ناقص، صفر فاضي، صفر عربي، والصيغ مطابقة." % len(base))
    if check_only:
        return
    out_dir = "app/src/main/res/values-%s" % tag
    import os
    os.makedirs(out_dir, exist_ok=True)
    def esc(s):
        return (s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                 .replace("'", "\\'").replace('"', '\\"'))
    lines = ['<?xml version="1.0" encoding="utf-8"?>', "<resources>"]
    for key, ar in base.items():
        lines.append('    <string name="%s">%s</string>' % (key, esc(tr[key])))
    lines.append("</resources>")
    io.open(out_dir + "/strings.xml", "w", encoding="utf-8").write("\n".join(lines) + "\n")
    print("كتبت " + out_dir + "/strings.xml")

if __name__ == "__main__":
    main()
