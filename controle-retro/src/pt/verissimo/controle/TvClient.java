package pt.verissimo.controle;

import java.io.*;
import java.math.BigInteger;
import java.net.*;
import java.security.MessageDigest;
import java.security.interfaces.RSAPublicKey;
import java.util.concurrent.*;
import javax.net.ssl.*;

/** Cliente do Android TV Remote v2: emparelha (6467) e mantém a sessão de comandos (6466). */
final class TvClient {
    static final int SHORT = 3;
    private static final int PING = 1, KEY = 2, IME = 4, POWER = 32, VOLUME = 64, APP = 512;

    interface Hosts { String[] get(); }

    private final Identity id;
    private final File pairedFlag;
    private final Hosts hosts;
    private final int pairPort, remotePort;

    private volatile OutputStream out;
    private volatile SSLSocket session;
    private volatile boolean stopped;
    private final Object wake = new Object();

    volatile boolean paired, connected, on;
    volatile int volume, volumeMax;
    volatile boolean muted;
    volatile String app = "", model = "", error = "";
    /** Combinação de endereço e versão TLS em uso; avança quando a TV recusa. */
    private int route;
    private volatile int imeCounter, fieldCounter;

    private SSLSocket pairing;

    TvClient(File dir, Hosts hosts, int pairPort, int remotePort) throws Exception {
        this.id = new Identity(dir);
        this.pairedFlag = new File(dir, "paired2");
        this.hosts = hosts;
        this.pairPort = pairPort;
        this.remotePort = remotePort;
        this.paired = pairedFlag.exists();
    }

    void start() {
        Thread t = new Thread(this::loop, "tv-session");
        t.setDaemon(true);
        t.start();
    }
    void stop() { stopped = true; close(session); close(pairing); nudge(); }
    void nudge() { synchronized (wake) { wake.notifyAll(); } }

    private SSLSocket open(int port, int route) throws Exception {
        IOException last = null;
        String[] all = hosts.get();
        for (int i = 0; i < all.length; i++) {
            String h = all[(route + i) % all.length];
            Socket raw = new Socket();
            try {
                raw.connect(new InetSocketAddress(h, port), 2500);
                raw.setTcpNoDelay(true);
                raw.setSoTimeout(12000);
                SSLSocket s = (SSLSocket) id.sockets().createSocket(raw, h, port, true);
                if (route / all.length % 2 == 1) s.setEnabledProtocols(new String[]{"TLSv1.2"});
                s.startHandshake();
                return s;
            } catch (IOException e) { last = e; close(raw); }
        }
        throw last != null ? last : new IOException("sem endereço");
    }

    // ---------- sessão ----------
    private void loop() {
        while (!stopped) {
            boolean got = false;
            if (paired) {
                try {
                    SSLSocket s = open(remotePort, route);
                    session = s;
                    s.setSoTimeout(20000);
                    InputStream in = new BufferedInputStream(s.getInputStream());
                    OutputStream o = s.getOutputStream();
                    while (!stopped) {
                        Proto.Msg m = new Proto.Msg(Proto.readFrame(in));
                        got = true;
                        error = "";
                        handle(m, o);
                    }
                } catch (Exception e) {
                    // Nunca apaga o emparelhamento sozinho: tenta outra rota e mostra o motivo.
                    if (!got && !stopped) {
                        error = "rota " + route + ": " + e.getClass().getSimpleName() + " " + e.getMessage();
                        route = (route + 1) % 4;
                    }
                }
                connected = false;
                out = null;
                close(session);
            }
            synchronized (wake) {
                try { wake.wait(got || !error.isEmpty() ? 800 : 3000); } catch (InterruptedException e) { return; }
            }
        }
    }

    private void handle(Proto.Msg m, OutputStream o) throws IOException {
        if (m.has(1)) {
            Proto.Msg c = m.msg(1);
            model = c.msg(2).str(1);
            features = c.num(1) & (PING | KEY | IME | POWER | VOLUME | APP);
            send(o, new Proto().msg(1, new Proto().num(1, features).msg(2, new Proto()
                    .num(3, 1).str(4, "1").str(5, "atvremote").str(6, "1.0.0"))));
        } else if (m.has(2)) {
            send(o, new Proto().msg(2, new Proto().num(1, features)));
        } else if (m.has(8)) {
            send(o, new Proto().msg(9, new Proto().num(1, m.msg(8).num(1))));
        } else if (m.has(20)) {
            Proto.Msg a = m.msg(20).msg(1);
            app = a.str(12);
            if (a.num(1) != 0) imeCounter = a.num(1);
            int fc = m.msg(20).msg(2).num(1);
            if (fc != 0) fieldCounter = fc;
        } else if (m.has(21)) {
            imeCounter = m.msg(21).num(1);
            fieldCounter = m.msg(21).num(2);
        } else if (m.has(22)) {
            if (m.msg(22).has(2)) fieldCounter = m.msg(22).msg(2).num(1);
        } else if (m.has(40)) {
            on = m.msg(40).num(1) != 0;
            out = o;
            connected = true;
        } else if (m.has(50)) {
            Proto.Msg v = m.msg(50);
            volumeMax = v.num(6);
            volume = v.num(7);
            muted = v.num(8) != 0;
        }
    }
    private int features;

    private synchronized void send(OutputStream o, Proto p) throws IOException { Proto.writeFrame(o, p.done()); }
    private void command(Proto p) throws IOException {
        OutputStream o = out;
        if (o == null) { nudge(); throw new IOException("sem ligação à TV"); }
        try { send(o, p); } catch (IOException e) { close(session); throw e; }
    }
    void key(int code, int direction) throws IOException {
        command(new Proto().msg(10, new Proto().num(1, code).num(2, direction)));
    }
    void launch(String link) throws IOException { command(new Proto().msg(90, new Proto().str(1, link))); }
    void text(String t) throws IOException {
        if (t.isEmpty()) return;
        Proto ime = new Proto().num(1, t.length()).num(2, t.length()).str(3, t);
        command(new Proto().msg(21, new Proto().num(1, imeCounter).num(2, fieldCounter)
                .msg(3, new Proto().num(1, 1).msg(2, ime))));
    }

    // ---------- emparelhamento ----------
    private static Proto outer() { return new Proto().num(1, 2).num(2, 200); }

    /** Faz a TV mostrar o código de 6 caracteres. */
    synchronized void pairStart() throws Exception {
        close(pairing);
        SSLSocket s = open(pairPort, 0);
        pairing = s;
        Proto enc = new Proto().num(1, 3).num(2, 6);
        OutputStream o = s.getOutputStream();
        Proto.writeFrame(o, outer().msg(10, new Proto().str(1, "atvremote").str(2, "Controle Retro")).done());
        while (true) {
            Proto.Msg m = new Proto.Msg(Proto.readFrame(s.getInputStream()));
            if (m.num(2) != 200) throw new IOException("a TV recusou (" + m.num(2) + ")");
            if (m.has(11)) Proto.writeFrame(o, outer().msg(20, new Proto().msg(1, enc).num(3, 1)).done());
            else if (m.has(20)) Proto.writeFrame(o, outer().msg(30, new Proto().msg(1, enc).num(2, 1)).done());
            else if (m.has(31)) return;
            else throw new IOException("resposta inesperada da TV");
        }
    }

    /** Devolve false se o código estiver errado (pode tentar-se de novo). */
    synchronized boolean pairFinish(String code) throws Exception {
        SSLSocket s = pairing;
        if (s == null || s.isClosed()) throw new IOException("o código expirou");
        if (!code.matches("[0-9A-Fa-f]{6}")) return false;
        MessageDigest h = MessageDigest.getInstance("SHA-256");
        RSAPublicKey[] keys = {(RSAPublicKey) id.cert.getPublicKey(),
                (RSAPublicKey) s.getSession().getPeerCertificates()[0].getPublicKey()};
        for (RSAPublicKey k : keys) { h.update(unsigned(k.getModulus())); h.update(unsigned(k.getPublicExponent())); }
        h.update((byte) Integer.parseInt(code.substring(2, 4), 16));
        h.update((byte) Integer.parseInt(code.substring(4, 6), 16));
        byte[] secret = h.digest();
        if ((secret[0] & 0xFF) != Integer.parseInt(code.substring(0, 2), 16)) return false;
        Proto.writeFrame(s.getOutputStream(), outer().msg(40, new Proto().bytes(1, secret)).done());
        Proto.Msg m = new Proto.Msg(Proto.readFrame(s.getInputStream()));
        close(s);
        pairing = null;
        if (m.num(2) != 200 || !m.has(41)) throw new IOException("a TV recusou o código");
        error = "";
        route = 0;
        setPaired(true);
        nudge();
        return true;
    }

    private void setPaired(boolean p) {
        paired = p;
        try { if (p) Identity.write(pairedFlag, new byte[]{1}); else pairedFlag.delete(); } catch (IOException e) { /* repete-se no próximo arranque */ }
    }
    private static byte[] unsigned(BigInteger b) {
        byte[] a = b.toByteArray();
        return a[0] == 0 && a.length > 1 ? java.util.Arrays.copyOfRange(a, 1, a.length) : a;
    }
    private static void close(Closeable c) { if (c != null) try { c.close(); } catch (IOException e) { /* já fechado */ } }
}
