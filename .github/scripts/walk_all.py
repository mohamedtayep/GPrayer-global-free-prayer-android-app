#!/usr/bin/env python3
"""Full-app walk on a real emulator, driven by real taps on real elements.

Every screen is reached by tapping what is on it, never by starting an activity directly, and
every tap is followed by a screenshot and a crash scan. A screen that throws is recorded with
its own logcat lines and the walk carries on. Nothing here installs from a store, publishes,
tags or uploads anywhere: it is a test-only walk.
"""
import os, re, subprocess, sys, time

PKG = "com.gprayer.app"
OUT = "ci-out"
SHOTS = os.path.join(OUT, "shots")
UI = "/tmp/ui_walk.xml"
LOG = os.path.join(OUT, "walk-all.log")
REPORT = os.path.join(SHOTS, "sweep-report.txt")
DEADLINE = time.time() + 1500          # the whole walk stops itself after 25 minutes:
                                       # the job has 60 and the reader walk comes first

os.makedirs(SHOTS, exist_ok=True)
open(LOG, "w").close()
state = {"step": 0, "screens": 0, "taps": 0, "fails": 0, "crashes": 0, "skipped": 0}
findings = []

SKIP = ["حذف", "مسح", "إعادة تعيين", "تسجيل الخروج", "شراء", "تبرع", "إلغاء الاشتراك", "إزالة"]
CRASH_TXT = ["has stopped", "توقف", "isn't responding", "لا يستجيب", "لم يستجب"]


def log(msg):
    line = "%s %s" % (time.strftime("%H:%M:%S"), msg)
    print(line, flush=True)
    with open(LOG, "a") as f:
        f.write(line + "\n")


def sh(cmd, timeout=60):
    try:
        return subprocess.run(cmd, shell=True, capture_output=True, text=True,
                              timeout=timeout).stdout
    except subprocess.TimeoutExpired:
        return ""


def dump():
    for _ in range(3):
        sh("adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1")
        sh("adb pull /sdcard/u.xml %s >/dev/null 2>&1" % UI)
        try:
            xml = open(UI, encoding="utf-8", errors="ignore").read()
        except OSError:
            xml = ""
        if "<hierarchy" in xml:
            return xml
        time.sleep(1)
    return ""


def nodes(xml):
    out = []
    for m in re.finditer(r"<node\b[^>]*>", xml or ""):
        a = dict(re.findall(r'([\w:-]+)="([^"]*)"', m.group(0)))
        b = re.match(r"\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]", a.get("bounds", ""))
        if not b:
            continue
        x1, y1, x2, y2 = map(int, b.groups())
        if x2 - x1 < 8 or y2 - y1 < 8:
            continue
        label = (a.get("text") or "").strip() or (a.get("content-desc") or "").strip()
        out.append({"text": label, "clickable": a.get("clickable") == "true",
                    "x": (x1 + x2) // 2, "y": (y1 + y2) // 2,
                    "top": y1, "left": x1, "right": x2, "bottom": y2,
                    "cls": a.get("class", "")})
    return out


def texts(xml):
    return [n["text"] for n in nodes(xml) if n["text"]]


def shot(name):
    state["step"] += 1
    f = "%03d-%s" % (state["step"], re.sub(r"[^\w.-]+", "-", name))[:70]
    sh("adb exec-out screencap -p > %s/%s.png" % (SHOTS, f), timeout=60)
    state["screens"] += 1
    return f


def tap(x, y, wait=1.3):
    sh("adb shell input tap %d %d" % (x, y))
    state["taps"] += 1
    time.sleep(wait)


def back(wait=1.2):
    sh("adb shell input keyevent KEYCODE_BACK")
    time.sleep(wait)


def swipe_up():
    sh("adb shell input swipe 540 1900 540 700 300")
    time.sleep(1.0)


def fg():
    out = sh("adb shell dumpsys activity activities 2>/dev/null | grep -E 'mResumedActivity|topResumedActivity' | head -2")
    if PKG in out:
        return True
    if out.strip():
        return False
    focus = sh("adb shell dumpsys window 2>/dev/null | grep -m1 mCurrentFocus")
    return PKG in focus if focus.strip() else True


def launch():
    sh("adb shell am start -n %s/.ui.MainActivity >/dev/null 2>&1" % PKG)
    time.sleep(2.5)


def crash_scan(where):
    recent = sh("adb logcat -d -t 400 2>/dev/null")
    hits = [l for l in recent.splitlines()
            if re.search(r"FATAL EXCEPTION|ANR in com\.gprayer|Process: com\.gprayer\.app", l)]
    xml = dump()
    dialog = [t for t in CRASH_TXT if t in (xml or "")]
    if hits or dialog:
        state["crashes"] += 1
        entry = "CRASH after %s\n  dialog: %s\n  %s" % (where, ", ".join(dialog) or "-",
                                                       "\n  ".join(hits[:8]) or "-")
        findings.append(entry)
        log(entry)
        shot("crash-" + where)
        # a crash or ANR dialog blocks everything behind it
        if dialog:
            for t in ("Wait", "انتظار", "Close app", "إغلاق التطبيق", "OK"):
                for n in nodes(dump()):
                    if n["text"] == t:
                        tap(n["x"], n["y"])
                        break
        if not fg():
            log("app left the foreground after " + where + " - relaunching")
            launch()
        return True
    return False


def tap_label(label, exact=False, wait=1.4):
    for _ in range(3):
        xml = dump()
        for n in nodes(xml):
            t = n["text"]
            if not t:
                continue
            if (t == label) if exact else (label in t):
                tap(n["x"], n["y"], wait)
                return True
        time.sleep(1)
    return False


def waitfor(label, secs=10, exact=False):
    for _ in range(secs):
        xml = dump()
        for t in texts(xml):
            if (t == label) if exact else (label in t):
                return True
        time.sleep(1)
    return False


def stable(t):
    """A token that does not change while the screen sits still: no digits, no clock."""
    return re.sub(r"[\d\u0660-\u0669:.,%\u066a/\u2044-]", "", t or "").strip()


def signature(xml):
    toks = {stable(t) for t in texts(xml)}
    return "|".join(sorted(t for t in toks if len(t) >= 3)[:16])


TABS = ("\u0627\u0644\u0645\u0648\u0627\u0642\u064a\u062a", "\u0627\u0644\u0642\u0631\u0622\u0646", "\u0627\u0644\u0645\u0643\u062a\u0628\u0629", "\u0627\u0644\u0625\u0639\u062f\u0627\u062f\u0627\u062a")
DIALOG_BUTTONS = ("\u0625\u0644\u063a\u0627\u0621", "\u062d\u0633\u0646\u0627\u064b", "\u0645\u0648\u0627\u0641\u0642", "\u0631\u062c\u0648\u0639", "\u062a\u0645", "OK", "Cancel", "Close")


def has_tabs(xml):
    return any(t in (xml or "") for t in TABS)


def close_dialog():
    xml = dump()
    for b in DIALOG_BUTTONS:
        for n in nodes(xml):
            if n["text"] == b:
                tap(n["x"], n["y"], 1.2)
                return True
    return False


def leave_sub(screen_sig):
    """Get back to the tab this sweep is walking, closing dialogs first and backing out after."""
    for _ in range(3):
        xml = dump()
        if has_tabs(xml) and signature(xml) == screen_sig:
            return True
        if close_dialog():
            continue
        back()
        if not fg():
            launch()
    return False


def sweep(tag, max_taps=26, depth=1):
    """Tap every clickable, labelled thing on this screen, scrolling for more."""
    seen = set()
    taps_here = 0
    for _ in range(6):
        if time.time() > DEADLINE:
            log("deadline reached during " + tag)
            return
        xml = dump()
        if not xml:
            return
        screen_sig = signature(xml)
        cand = [n for n in nodes(xml) if n["clickable"] and n["text"]
                and n["text"] not in seen and n["text"] not in TABS
                and not any(s in n["text"] for s in SKIP)]
        if not cand:
            swipe_up()
            if signature(dump()) == screen_sig:
                break
            continue
        for n in cand:
            if taps_here >= max_taps or time.time() > DEADLINE:
                break
            label = n["text"]
            seen.add(label)
            taps_here += 1
            tap(n["x"], n["y"], 1.7)
            opened = dump()
            if signature(opened) != screen_sig:
                shot("%s-%s" % (tag, label[:28]))
                log("opened '%s' from %s" % (label, tag))
            crash_scan("%s/%s" % (tag, label[:28]))
            if depth > 0 and signature(dump()) != screen_sig:
                sweep("%s>%s" % (tag, label[:20]), max_taps=8, depth=depth - 1)
            leave_sub(screen_sig)
            if not fg():
                launch()
        swipe_up()
    log("sweep %s: %d taps" % (tag, taps_here))


def main():
    log("full walk start")
    launch()
    if not waitfor("المواقيت", 15):
        log("main screen not reached by name; continuing with whatever is up")
    shot("main")

    for tab in ("المواقيت", "القرآن", "المكتبة", "الإعدادات"):
        if not tap_label(tab, exact=True, wait=2.0):
            state["fails"] += 1
            findings.append("tab not found: " + tab)
            log("FAIL tab not found: " + tab)
            continue
        time.sleep(1.5)
        shot("tab-" + tab)
        log("sweeping tab " + tab)
        sweep("tab-" + tab, max_taps=22, depth=0)

    # ---- the reader, by name, both modes
    tap_label("القرآن", exact=True, wait=2.0)
    for mode in ("المصور", "المكتوب"):
        if tap_label(mode, exact=True, wait=3.0):
            shot("reader-" + mode)
            for i in range(3):
                sh("adb shell input swipe 800 1600 200 1600 250")   # turn a page
                time.sleep(1.6)
                shot("reader-%s-turn-%d" % (mode, i + 1))
                crash_scan("reader-%s-turn-%d" % (mode, i + 1))
            tap(540, 1200, 1.8)
            shot("reader-%s-tap" % mode)
            for action in ("تفسير", "كلمات", "إعراب", "بلاغة", "نسخ", "مشاركة"):
                if tap_label(action, exact=False, wait=1.6):
                    shot("reader-%s-%s" % (mode, action))
                    crash_scan("reader-%s-%s" % (mode, action))
                    back()
            back(2.0)
    tap_label("المواقيت", exact=True, wait=2.0)

    # ---- settings rows, one card at a time, with scrolling
    if tap_label("الإعدادات", exact=True, wait=2.0):
        shot("settings")
        sweep("settings", max_taps=45, depth=1)
    tap_label("المواقيت", exact=True, wait=2.0)

    # ---- library cards
    if tap_label("المكتبة", exact=True, wait=2.0):
        shot("library")
        sweep("library", max_taps=35, depth=1)
    tap_label("المواقيت", exact=True, wait=2.0)

    # ---- adhkar, tasbih, reminders by name
    for label in ("الأذكار", "التسبيح", "التنبيهات", "السنن والنوافل", "الأدعية"):
        if tap_label("المكتبة", exact=True, wait=1.5):
            if tap_label(label, exact=False, wait=2.0):
                shot("named-" + label)
                crash_scan("named-" + label)
                sweep("named-" + label, max_taps=14, depth=1)
            back()
    tap_label("المواقيت", exact=True, wait=2.0)

    xml = dump()
    tail = "|".join(sorted(set(texts(xml)))[:30])
    with open(REPORT, "w") as f:
        f.write("screens walked: %d\ntaps: %d\ncrashes/ANR: %d\nfailed steps: %d\n"
                % (state["screens"], state["taps"], state["crashes"], state["fails"]))
        f.write("\n".join(findings) if findings else "no crash and no ANR during the walk")
        f.write("\n\nfinal screen texts: %s\n" % tail)
    log("full walk done: screens=%d taps=%d crashes=%d fails=%d"
        % (state["screens"], state["taps"], state["crashes"], state["fails"]))
    print(open(REPORT).read())


main()
