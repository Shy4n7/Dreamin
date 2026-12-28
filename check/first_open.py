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
page = lambda: 'Bring your music' in texts()
def want(ok, what):
    print('##', what, 'OK' if ok else 'WRONG', '' if ok else texts()[:20])
    if not ok: bad.append(what)
print('## 1 fresh install'); print('##', adb('install', 'new.apk', t=180).strip()); start(); time.sleep(4); shot('a1_first'); want(page(), 'new install shows the page'); want(find('send you notifications') is None, 'nothing asked over it')
stop(); start(); time.sleep(4); want(page(), 'closed without choosing, shown again')
tap('^Start without one$'); time.sleep(1); shot('a2_after'); allow('a3_permission'); time.sleep(5); greet('', 'a4_home'); stop(); start(); time.sleep(5); want(not page(), 'not again after Start without one')
def update(name, first):
    print('## update:', name); adb('uninstall', P); print('##', adb('install', '-g', 'v1.5.apk', t=180).strip()); first(); stop(); print('##', adb('install', '-r', 'new.apk', t=180).strip())
    seen = []; start(); t0 = time.time()
    for k in range(4): seen.append(page()); shot(f'{name}_{k}', 216)
    want(not any(seen), name + ' never shows the page'); time.sleep(4)
def named():
    start(); time.sleep(8); tap('^Your name$'); sh('input text Maya'); time.sleep(1); sh('input keyevent KEYCODE_ENTER'); time.sleep(8); print('## old version', [x for x in texts() if x.startswith('Good ')])
update('with_name', named); greet('Maya', 'c1_with_name')
update('without_name', lambda: (start(), time.sleep(8))); greet('', 'c2_without_name')
update('never_opened', lambda: None); greet('', 'c3_never_opened')
c = adb('logcat', '-b', 'crash', '-d'); print('## crash lines', len(c.splitlines())); print('\n'.join('## ' + l for l in c.splitlines()[:40]))
print('## BAD', bad); sys.exit(1 if bad else 0)
