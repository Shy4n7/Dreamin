import base64, io, re, subprocess, sys, time
import xml.etree.ElementTree as ET
from PIL import Image
P = 'com.shyan.dreamin'; bad = []
def adb(*a, t=60, raw=False):
    try: r = subprocess.run(['adb', *a], capture_output=True, timeout=t)
    except subprocess.TimeoutExpired: print('## timeout', a); return b'' if raw else ''
    return r.stdout if raw else (r.stdout + r.stderr).decode('utf8', 'replace')
sh = lambda c, t=60: adb('shell', c, t=t)
def shot(name, w=432):
    b = adb('exec-out', 'screencap', '-p', raw=True)
    try: im = Image.open(io.BytesIO(b)).convert('RGB')
    except Exception as e: print('## no picture', name, e); return
    o = io.BytesIO(); im.resize((w, w * im.height // im.width)).save(o, 'JPEG', quality=86); s = base64.b64encode(o.getvalue()).decode()
    for i in range(0, len(s), 3000): print(f'SHOT {name} {i//3000:03d} {s[i:i+3000]}')
def nodes():
    for _ in range(4):
        sh('uiautomator dump /sdcard/w.xml', 40); x = sh('cat /sdcard/w.xml')
        try: return list(ET.fromstring(x[x.index('<?xml'):]).iter('node'))
        except Exception: time.sleep(2)
    return []
def texts(): return [t for n in nodes() for t in (n.get('text'), n.get('content-desc')) if t]
def find(p): return next((n for n in nodes() if re.search(p, n.get('text') or '') or re.search(p, n.get('content-desc') or '')), None)
def mid(n): a = list(map(int, re.findall(r'\d+', n.get('bounds')))); return (a[0]+a[2])//2, (a[1]+a[3])//2
def tap(p, hold=False):
    n = find(p)
    if n is None: print('## NOT FOUND', p, texts()[:30]); bad.append('missing ' + p); return
    x, y = mid(n)
    if hold: x = list(map(int, re.findall(r'\d+', n.get('bounds'))))[0] + 60; sh(f'input swipe {x} {y} {x} {y} 900')
    else: sh(f'input tap {x} {y}')
    time.sleep(2)
def start(): print('##', ' '.join(re.findall(r'(?:TotalTime|LaunchState): \S+', sh(f'am start -W -n {P}/.MainActivity')))); 
def stop(): sh(f'am force-stop {P}'); time.sleep(1)
def greet(want, name):
    g = [t for t in texts() if t.startswith('Good ')]; ok = len(g) == 1 and re.fullmatch('Good (morning|afternoon|evening|night)' + (', ' + want if want else ''), g[0]) is not None
    print('##', name, 'greeting', g, 'OK' if ok else 'WRONG'); shot(name)
    if not ok: bad.append(name)
def allow(name):
    n = find(r'^(Allow|ALLOW)$')
    if n is not None: shot(name); print('## permission asked at', name); x, y = mid(n); sh(f'input tap {x} {y}'); time.sleep(2)
adb('root'); time.sleep(3); adb('wait-for-device')
for a in ('animator_duration_scale', 'transition_animation_scale', 'window_animation_scale'): sh(f'settings put global {a} 0')
sh('settings put global hide_error_dialogs 1'); adb('logcat', '-c')
print('## 1 fresh install, nothing granted'); print('##', adb('install', 'new.apk', t=180).strip())
t = time.time(); start(); shot('a1_first')
for i in range(12): 
    time.sleep(max(0, (i + 1) * 3 - (time.time() - t))); print(f'## {time.time()-t:.1f}s'); shot(f'a2_{i:02d}', 216)
    if i == 1: allow('a2_permission')
allow('a3_permission'); greet('', 'a4_home')
if any('call you' in x for x in texts()): bad.append('name question')
print('## texts', texts()[:40])
tap('^Good '); print('## a tap does nothing:', 'Add your name' not in texts())
tap('^Good ', hold=True); shot('b1_add_name'); print('## dialog', [x for x in texts() if 'name' in x.lower()])
sh('input text Maya'); time.sleep(1); shot('b2_typed'); tap('^Save$'); greet('Maya', 'b3_named')
stop(); start(); time.sleep(8); greet('Maya', 'b4_after_restart')
tap('^Good ', hold=True); shot('b5_change'); sh('input keyevent KEYCODE_MOVE_END'); [sh('input keyevent KEYCODE_DEL') for _ in range(4)]; time.sleep(1); shot('b6_empty'); tap('^Save$'); greet('', 'b7_name_gone')
stop(); start(); time.sleep(8); greet('', 'b8_after_restart')
tap('App info'); shot('b9_tips'); sh('input keyevent KEYCODE_BACK')
print('## 2 update of 1.5 with a name'); adb('uninstall', P); print('##', adb('install', '-g', 'v1.5.apk', t=180).strip()); start(); time.sleep(8)
tap('^Your name$'); sh('input text Shyan'); time.sleep(1); shot('c1_old_question'); tap('^Start listening$'); time.sleep(6); shot('c2_old_home'); stop()
print('##', adb('install', '-r', 'new.apk', t=180).strip()); start(); time.sleep(8); greet('Shyan', 'c3_updated')
print('## 3 update of 1.5 that was opened but never got a name'); adb('uninstall', P); adb('install', '-g', 'v1.5.apk', t=180); start(); time.sleep(8); shot('d1_old_question'); stop()
adb('install', '-r', 'new.apk', t=180); start(); time.sleep(8); greet('', 'd2_updated')
print('## 4 fresh and offline'); adb('uninstall', P); sh('cmd connectivity airplane-mode enable'); time.sleep(4); adb('install', '-g', 'new.apk', t=180); start(); time.sleep(12); greet('', 'e1_offline'); print('## texts', texts()[:30])
sh('cmd connectivity airplane-mode disable'); time.sleep(20); shot('e2_back_online')
c = adb('logcat', '-b', 'crash', '-d'); print('## crash lines', len(c.splitlines())); print('\n'.join('## ' + l for l in c.splitlines()[:40]))
print('## BAD', bad); sys.exit(1 if bad else 0)
