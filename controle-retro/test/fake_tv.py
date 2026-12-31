"""TV simulada: fala o protocolo com as definições oficiais do androidtvremote2 e mostra o que recebe."""
import sys,types,importlib,ssl,socket,threading,hashlib,os,json
R='/home/claude/ref/androidtvremote2'
p=types.ModuleType("p");p.__path__=[R];sys.modules["p"]=p
polo=importlib.import_module("p.polo_pb2");rm=importlib.import_module("p.remotemessage_pb2");cg=importlib.import_module("p.certificate_generator")
from cryptography import x509
D='/tmp/fake';os.makedirs(D,exist_ok=True)
c,k=cg.generate_selfsigned_cert("tv");open(D+'/s.pem','wb').write(c+k)
srvk=x509.load_pem_x509_certificate(c).public_key().public_numbers()
log=open(D+'/log','w',buffering=1);trusted=set();code=None;refuse=int(os.environ.get('REFUSE','0'))
i2b=lambda v:v.to_bytes((v.bit_length()+7)//8,'big')
def rd(s):
    n=sh=0
    while 1:
        b=s.recv(1)
        if not b: raise EOFError
        n|=(b[0]&127)<<sh;sh+=7
        if b[0]<128:break
    d=b''
    while len(d)<n:
        x=s.recv(n-len(d))
        if not x: raise EOFError
        d+=x
    return d
def wr(s,m):
    d=m.SerializeToString();n=len(d);h=b''
    while n>127:h+=bytes([n&127|128]);n>>=7
    s.sendall(h+bytes([n])+d)
def pair(s):
    global code
    der=s.getpeercert(True);cn=x509.load_der_x509_certificate(der).public_key().public_numbers()
    while 1:
        m=polo.OuterMessage();m.ParseFromString(rd(s));r=polo.OuterMessage(protocol_version=2,status=200)
        if m.HasField('pairing_request'):r.pairing_request_ack.server_name='tv';log.write('pair '+m.pairing_request.client_name+'\n')
        elif m.HasField('options'):
            e=r.options.input_encodings.add();e.type=3;e.symbol_length=6;r.options.preferred_role=2
        elif m.HasField('configuration'):
            r.configuration_ack.SetInParent();n=os.urandom(2)
            h=hashlib.sha256(i2b(cn.n)+i2b(cn.e)+i2b(srvk.n)+i2b(srvk.e)+n).digest();code=(h[:1]+n).hex().upper();open(D+'/code','w').write(code)
        elif m.HasField('secret'):
            h=hashlib.sha256(i2b(cn.n)+i2b(cn.e)+i2b(srvk.n)+i2b(srvk.e)+bytes.fromhex(code[2:])).digest()
            if h==m.secret.secret:r.secret_ack.secret=h;trusted.add(der);log.write('paired\n')
            else:r.status=402
        wr(s,r)
def remote(s):
    if s.getpeercert(True) not in trusted:log.write('refused\n');return
    global refuse
    if refuse:refuse-=1;log.write('refuse on purpose\n');return
    M=rm.RemoteMessage
    m=M();m.remote_configure.code1=622;m.remote_configure.device_info.model='MiTV-MOOQ0';wr(s,m)
    vol=18
    def v():
        m=M();x=m.remote_set_volume_level;x.volume_max=100;x.volume_level=vol;wr(s,m)
    while 1:
        q=M();q.ParseFromString(rd(s));f=q.WhichOneof('') if 0 else [a.name for a,_ in q.ListFields()][0]
        if f=='remote_configure':m=M();m.remote_set_active.SetInParent();wr(s,m)
        elif f=='remote_set_active':
            m=M();m.remote_start.started=True;wr(s,m);v()
            m=M();m.remote_ime_key_inject.app_info.counter=7;m.remote_ime_key_inject.app_info.app_package='com.tv.home';m.remote_ime_key_inject.text_field_status.counter_field=9;wr(s,m)
            m=M();m.remote_ping_request.val1=5;wr(s,m)
        else:
            log.write(' '.join(str(q).split())+'\n')
            if f=='remote_key_inject' and q.remote_key_inject.key_code in(24,25):vol+=1 if q.remote_key_inject.key_code==24 else -1;v()
def serve(port,fn):
    import _ssl
    x=ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER);x.load_cert_chain(D+'/s.pem')
    # aceita qualquer certificado de cliente, como a TV: via OpenSSL verify callback
    from OpenSSL import SSL
    c=SSL.Context(SSL.TLS_SERVER_METHOD);c.use_certificate_file(D+'/s.pem');c.use_privatekey_file(D+'/s.pem');c.set_verify(SSL.VERIFY_PEER|SSL.VERIFY_FAIL_IF_NO_PEER_CERT,lambda *a:True)
    l=socket.create_server(('127.0.0.1',port))
    from cryptography.hazmat.primitives.serialization import Encoding
    class W:
        def __init__(s,o):s.o=o
        def recv(s,n):
            try:return s.o.recv(n)
            except SSL.Error:return b''
        def sendall(s,d):s.o.sendall(d)
        def getpeercert(s,b):return s.o.get_peer_certificate().to_cryptography().public_bytes(Encoding.DER)
    def go(a):
        o=SSL.Connection(c,a);o.set_accept_state()
        try:o.do_handshake();fn(W(o))
        except Exception as e:log.write('end '+type(e).__name__+' '+str(e)[:80]+'\n')
        try:o.shutdown()
        except Exception:pass
        a.close()
    while 1:threading.Thread(target=go,args=(l.accept()[0],),daemon=True).start()
threading.Thread(target=serve,args=(16467,pair),daemon=True).start();serve(16466,remote)
