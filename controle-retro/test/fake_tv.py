"""adbd simulado: confirma a chave, a assinatura e os blocos, e regista o que o Injector receberia."""
import socket,struct,os,threading,base64,time
from cryptography.hazmat.primitives.asymmetric import rsa,padding,utils
from cryptography.hazmat.primitives import hashes
L=open('/tmp/fake.log','w',buffering=1);known=[]
def rd(s,n):
    d=b''
    while len(d)<n:
        x=s.recv(n-len(d))
        if not x:raise EOFError
        d+=x
    return d
def msg(s):
    c,a,b,n,k,m=struct.unpack('<4s5I',rd(s,24));d=rd(s,n);assert k==sum(d) and m==struct.unpack('<I',c)[0]^0xffffffff;return c,a,b,d
def put(s,c,a,b,d=b''):s.sendall(struct.pack('<4s5I',c,a,b,len(d),sum(d),struct.unpack('<I',c)[0]^0xffffffff)+d)
def go(s):
    assert msg(s)[0]==b'CNXN'
    t=os.urandom(20);put(s,b'AUTH',1,0,t);c,a,_,d=msg(s);assert a==2
    def ok(k):
        try:k.verify(d,t,padding.PKCS1v15(),utils.Prehashed(hashes.SHA1()));return True
        except Exception:return False
    if not any(map(ok,known)):
        L.write('chave desconhecida\n');put(s,b'AUTH',1,0,os.urandom(20));c,a,_,p=msg(s);assert a==3
        raw=base64.b64decode(p.split(b' ')[0]);w,n0=struct.unpack('<2I',raw[:8]);n=int.from_bytes(raw[8:264],'little');rr=int.from_bytes(raw[264:520],'little');e=struct.unpack('<I',raw[520:])[0]
        assert w==64 and (n*n0)%2**32==2**32-1 and rr==pow(2,4096,n) and e==65537
        k=rsa.RSAPublicNumbers(e,n).public_key();assert ok(k);known.append(k);time.sleep(4);L.write('autorizado\n')
    else:L.write('chave conhecida\n')
    put(s,b'CNXN',0x01000000,4096,b'device::');c,a,_,d=msg(s);assert c==b'OPEN';L.write(d.decode()+'\n')
    put(s,b'OKAY',77,a);put(s,b'WRTE',77,a,b'READY\n')
    while 1:
        c,x,y,d=msg(s)
        if c==b'WRTE':assert y==77;L.write(d.decode());time.sleep(.01);put(s,b'OKAY',77,a)
l=socket.create_server(('127.0.0.1',15555))
def w(s):
    try:go(s)
    except EOFError:L.write('fim\n')
    except Exception as e:L.write('FALHA '+repr(e)+'\n')
while 1:threading.Thread(target=w,args=(l.accept()[0],),daemon=True).start()
