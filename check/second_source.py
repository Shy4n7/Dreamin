# What the second source answers this server: how often, and why no audio.
import json,urllib.request,urllib.error,time,concurrent.futures as cf,collections,re
F=open('app/src/main/java/com/shyan/dreamin/data/service/YtMusicFallbackResolver.kt').read(); K=re.search(r'INNERTUBE_API_KEY = "([^"]+)"',F).group(1)
def post(u,b,h):
    t=time.time()
    try:
        with urllib.request.urlopen(urllib.request.Request(u,json.dumps(b).encode(),{'Content-Type':'application/json',**h}),timeout=20) as r: return r.status,json.load(r),time.time()-t
    except urllib.error.HTTPError as e: return e.code,{'body':e.read(200).decode('utf8','replace')},time.time()-t
    except Exception as e: return repr(e)[:80],{},time.time()-t
UA={'User-Agent':'com.google.ios.youtube/1.04 (RealityDevice17,1; U; CPU visionOS 26_6_0 like Mac OS X; en_US)','X-YouTube-Client-Name':'101','X-YouTube-Client-Version':'1.04'}
C={'clientName':'VISIONOS','clientVersion':'1.04','clientId':'101','clientScreen':'WATCH','platform':'MOBILE','hl':'en','gl':'US'}
v=''
W={'X-YouTube-Client-Name':'67','X-YouTube-Client-Version':'1.20250101.01.00','Origin':'https://music.youtube.com','Referer':'https://music.youtube.com/'}
def ask(n):
    s,j,d=post('https://music.youtube.com/youtubei/v1/search?prettyPrint=false&key='+K,{'context':{'client':{'clientName':'WEB_REMIX','clientVersion':'1.20250101.01.00','hl':'en','gl':'IN'}},'query':f'love song {n}','params':'EgWKAQIIAWoKEAMQBBAJEAoQBQ=='},W)
    return s,json.dumps(j).count('musicResponsiveListItemRenderer"'),d,j.get('body','')
for r in range(0):
    t=time.time()
    with cf.ThreadPoolExecutor(5) as p: a=list(p.map(ask,range(r*80,r*80+80)))
    print('round',r,'%.0fs'%(time.time()-t),collections.Counter((x[0],'songs' if x[1] else 'empty') for x in a),'slowest %.1fs'%max(x[2] for x in a),[x[3][:120] for x in a if x[3]][:1],flush=True)
def play(i):
    s,j,d=post('https://www.youtube.com/youtubei/v1/player?key='+K,{'context':{'client':{**C,'visitorData':v}},'videoId':i,'contentCheckOk':True,'racyCheckOk':True},UA); p=j.get('playabilityStatus',{}); d=j.get('videoDetails',{})
    return p.get('status'),(p.get('reason') or '')[:40],'audio' if any(f.get('mimeType','').startswith('audio/') and f.get('url') for f in j.get('streamingData',{}).get('adaptiveFormats',[])) else 'none'
def walk(o,k):
    if isinstance(o,dict):
        for a,b in o.items():
            if a==k: yield b
            else: yield from walk(b,k)
    elif isinstance(o,list):
        for b in o: yield from walk(b,k)
def find(q,params):
    s,j,d=post('https://music.youtube.com/youtubei/v1/search?prettyPrint=false&key='+K,{'context':{'client':{'clientName':'WEB_REMIX','clientVersion':'1.20250101.01.00','hl':'en','gl':'IN'}},'query':q,'params':params},W); out=[]
    for it in walk(j,'musicResponsiveListItemRenderer'):
        we=next(walk(it.get('overlay',{}),'watchEndpoint'),{}); ty=next(walk(we,'musicVideoType'),'-').replace('MUSIC_VIDEO_TYPE_','')
        cols=[''.join(r.get('text','') for r in next(walk(c,'text'),{}).get('runs',[])) for c in it.get('flexColumns',[])]
        out.append((we.get('videoId'),ty,cols[:2]))
    return out
for q in ['Rasathi A.R. Rahman Shahul Hameed','Rasathi Shahul Hameed Thiruda Thiruda','Punnakaiyil Minsaram Ilaiyaraaja S. Janaki','Theanmearkku Paruva Unnikrishnan','Thenmerku Paruva Kaatru A.R. Rahman','Konjam Nilavu A.R. Rahman','Kannum Kannum A.R. Rahman Mano Thiruda Thiruda','Valaiyosai Lata Mangeshkar','Yamune Aatrile Ilaiyaraaja Mitali','Kummi Adi A.R. Rahman Sillunu Oru Kaadhal','Kannukku Mai Azhagu Unni Menon']:
    print('ASK',q)
    for i,ty,c in find(q,'EgWKAQIIAWoKEAMQBBAJEAoQBQ==')[:6]: print('  ','songs',i,ty,c)
