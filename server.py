import http.server,json,os,re,time,threading
R=os.path.join(os.path.dirname(os.path.abspath(__file__)),'web');OUT=os.environ.get('OUT','.');down=False
T={'.html':'text/html','.js':'text/javascript','.json':'application/json','.png':'image/png','.m4a':'audio/mp4'}
L=threading.Lock()
def w(o):
    with L,open(os.path.join(OUT,'events.jsonl'),'a') as f:f.write(json.dumps(o)+'\n')
class H(http.server.BaseHTTPRequestHandler):
    protocol_version='HTTP/1.1'
    def log_message(s,*a):pass
    def send(s,c,b=b'',h={}):
        s.send_response(c)
        for k,v in h.items():s.send_header(k,v)
        s.send_header('Content-Length',str(len(b)));s.end_headers()
        if s.command!='HEAD':s.wfile.write(b)
    def do_POST(s):
        global down
        b=s.rfile.read(int(s.headers.get('Content-Length',0)))
        if s.path=='/log':
            for e in json.loads(b):w({'src':'page','r':int(time.time()*1000),**e})
        elif s.path.startswith('/mark/'):
            m=s.path[6:];w({'src':'test','w':int(time.time()*1000),'ev':m})
            if m=='server-down':down=True
            if m=='server-up':down=False
        s.send(200)
    def do_GET(s):
        p=s.path.split('?')[0];p='/index.html' if p=='/' else p;f=os.path.join(R,p.lstrip('/'))
        if p.endswith('.m4a'):w({'src':'server','w':int(time.time()*1000),'ev':'song-request','path':s.path,'range':s.headers.get('Range'),'down':down})
        if down:return s.send(503)
        if not os.path.isfile(f) or '..' in p:return s.send(404)
        d=open(f,'rb').read();h={'Content-Type':T[os.path.splitext(f)[1]],'Accept-Ranges':'bytes','Cache-Control':'no-store'}
        m=re.match(r'bytes=(\d+)-(\d*)',s.headers.get('Range') or '')
        if m:
            a=int(m[1]);z=min(int(m[2] or len(d)-1),len(d)-1);h['Content-Range']=f'bytes {a}-{z}/{len(d)}';return s.send(206,d[a:z+1],h)
        s.send(200,d,h)
http.server.ThreadingHTTPServer(('127.0.0.1',8123),H).serve_forever()
