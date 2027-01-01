#!/usr/bin/env python3
"""يبني جدول اختبار التنبيهات التلاتة من logcat: متوقع / فعلي / تأخير / إشعار / صوت / تكرار.

بند محمد (١ يناير): «ابعت جدول: الحدث / الوقت المتوقع / الوقت الفعلي / إشعار؟ / صوت؟ / ملاحظات».
التطبيق بيكتب سطر GPrayerAlerts لكل حدث (pre/adhan/iqama) وعن كل صوت اتشغّل، فالجواب
بيتقرأ من سجل النظام مباشرة مش من السمع.
"""
import re, sys, datetime

path = sys.argv[1] if len(sys.argv) > 1 else 'ci-out/logcat.txt'
notif_path = sys.argv[2] if len(sys.argv) > 2 else ''
events = {'pre': [], 'adhan': [], 'iqama': []}
sounds = []
try:
    lines = open(path, encoding='utf-8', errors='ignore').read().splitlines()
except OSError:
    lines = []

for ln in lines:
    if 'GPrayerAlerts' not in ln:
        continue
    body = ln.split('GPrayerAlerts:', 1)[-1].strip()
    m = re.match(r'^(pre|adhan|iqama)\s+(.*)$', body)
    if m:
        kind, rest = m.group(1), m.group(2)
        f = dict(re.findall(r'(\w+)=(\S+)', rest))
        events[kind].append(f)
        continue
    m = re.match(r'^sound\s+(.*)$', body)
    if m:
        sounds.append(dict(re.findall(r'(\w+)=(\S+)', m.group(1))))

def hhmmss(ms):
    try:
        return datetime.datetime.fromtimestamp(int(ms) / 1000).strftime('%H:%M:%S')
    except Exception:
        return '?'

def file_of(uri):
    return uri.rsplit('/', 1)[-1] if uri else ''

out = []
out.append('| الحدث | الصلاة | متوقع | فعلي | التأخير | صوت | الملف/النغمة | إشعار | ملاحظات |')
out.append('|---|---|---|---|---|---|---|---|---|')
problems = []
for kind, label in (('pre', 'تنبيه مسبق'), ('adhan', 'أذان'), ('iqama', 'إقامة')):
    rows = events[kind]
    if not rows:
        problems.append(f'مفيش أثر للـ{label} في السجل')
        out.append(f'| {label} | - | - | - | - | - | - | - | ما ظهرش خالص |')
        continue
    for f in rows:
        at = f.get('at', '0')
        now = f.get('now', '0')
        try:
            delay = int(now) - int(at)
            delay_s = f'{delay/1000:.1f}s'
        except Exception:
            delay_s = '?'
        tone = f.get('tone') or f.get('sound') or ''
        mine = [s for s in sounds if s.get('tag') in (kind, f.get('tone', '')) or
                (kind == 'iqama' and s.get('tag') == tone) or
                (kind == 'pre' and s.get('tag') == 'pre_alert')]
        played = 'أيوه' if mine else 'لأ'
        sfile = file_of(mine[-1].get('uri', '')) if mine else tone
        dur = mine[-1].get('durationMs', '') if mine else ''
        note = []
        if f.get('minutes'):
            note.append('مدة=' + f['minutes'] + 'د')
        if dur:
            note.append('مدة الملف=' + str(int(int(dur) / 1000)) + 'ث')
        out.append(f"| {label} | {f.get('prayer','-')} | {hhmmss(at)} | {hhmmss(now)} | {delay_s} | "
                   f"{played} | {sfile} | - | {'، '.join(note) or '-'} |")
    if len(rows) > 1:
        problems.append(f'تكرار: {label} ظهر {len(rows)} مرات')
    if not any(s.get('tag') in (kind, 'pre_alert') or kind == 'iqama' for s in sounds) and kind != 'adhan':
        problems.append(f'مفيش صوت مسجّل للـ{label}')

if notif_path:
    try:
        txt = open(notif_path, encoding='utf-8', errors='ignore').read()
    except OSError:
        txt = ''
    ids = re.findall(r'id=(\d+)', txt)
    out.append('')
    out.append('أرقام الإشعارات الظاهرة: ' + (', '.join(sorted(set(ids))) or 'مفيش'))

out.append('')
out.append('الصوتيات:')
for s in sounds:
    out.append(f"  - {s.get('tag','?')}: {file_of(s.get('uri',''))} "
               f"({round(int(s.get('durationMs', 0))/1000)}ث) عند {hhmmss(s.get('now','0'))}")
out.append('')
out.append('المشاكل: ' + ('؛ '.join(problems) if problems else 'مفيش'))
print('\n'.join(out))
sys.exit(1 if problems else 0)
