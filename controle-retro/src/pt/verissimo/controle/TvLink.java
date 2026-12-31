package pt.verissimo.controle;

import java.io.*;
import java.net.*;
import java.nio.*;
import java.util.concurrent.*;

/** Fala ADB com a própria TV e mantém lá aberto o Injector, que carrega nas teclas. */
final class TvLink {
    private static final int CNXN = 0x4e584e43, AUTH = 0x48545541, OPEN = 0x4e45504f, OKAY = 0x59414b4f, CLSE = 0x45534c43, WRTE = 0x45545257;

    private final AdbKey key;
    private final String command;
    private final int port;
    private volatile Socket socket;
    private volatile boolean stopped;
    private volatile int remoteId;
    private final Semaphore window = new Semaphore(0);

    /** off: depuração desligada; auth: à espera de autorização na TV; start: a arrancar; ok: pronto. */
    volatile String stage = "start", error = "";

    TvLink(File dir, String apk, int port) throws Exception {
        key = new AdbKey(dir);
        command = "exec:CLASSPATH=" + apk + " exec app_process /system/bin pt.verissimo.controle.Injector 2>&1";
        this.port = port;
    }
    boolean connected() { return stage.equals("ok"); }
    void start() {
        Thread t = new Thread(this::loop, "adb");
        t.setDaemon(true);
        t.start();
    }
    void stop() { stopped = true; Io.close(socket); }

    private void loop() {
        while (!stopped) {
            Socket s = new Socket();
            socket = s;
            try {
                try { s.connect(new InetSocketAddress("127.0.0.1", port), 3000); }
                catch (IOException e) { stage = "off"; throw e; }
                s.setTcpNoDelay(true);
                session(s);
            } catch (Exception e) {
                if (!stage.equals("off")) { stage = "start"; error = String.valueOf(e.getMessage()); }
            }
            Io.close(s);
            try { Thread.sleep(2000); } catch (InterruptedException e) { return; }
        }
    }

    private void session(Socket s) throws Exception {
        DataInputStream in = new DataInputStream(new BufferedInputStream(s.getInputStream()));
        if (stage.equals("off")) stage = "start";
        s.setSoTimeout(15000);
        send(CNXN, 0x01000000, 4096, Io.utf8("host::\0"));
        boolean signed = false;
        StringBuilder text = new StringBuilder();
        while (true) {
            byte[] h = new byte[24];
            in.readFully(h);
            ByteBuffer b = ByteBuffer.wrap(h).order(ByteOrder.LITTLE_ENDIAN);
            int cmd = b.getInt(), a0 = b.getInt(), a1 = b.getInt(), len = b.getInt();
            if (len < 0 || len > 1 << 20) throw new IOException("resposta ADB invalida");
            byte[] data = new byte[len];
            in.readFully(data);
            switch (cmd) {
                case AUTH:
                    if (!signed) { signed = true; send(AUTH, 2, 0, key.sign(data)); }
                    else { stage = "auth"; error = ""; s.setSoTimeout(120000); send(AUTH, 3, 0, key.publicKey()); }
                    break;
                case CNXN:
                    stage = "start";
                    s.setSoTimeout(20000);
                    send(OPEN, 1, 0, Io.utf8(command + "\0"));
                    break;
                case OKAY:
                    remoteId = a0;
                    window.drainPermits();
                    window.release();
                    break;
                case WRTE:
                    send(OKAY, 1, a0, new byte[0]);
                    text.append(new String(data, "UTF-8"));
                    for (int i; (i = text.indexOf("\n")) >= 0; text.delete(0, i + 1)) {
                        String l = text.substring(0, i).trim();
                        if (l.equals("READY")) { stage = "ok"; error = ""; s.setSoTimeout(0); }
                        else if (!l.isEmpty()) error = l;
                    }
                    break;
                case CLSE:
                    throw new IOException(error.isEmpty() ? "a TV fechou o canal de comandos" : error);
                default: // ignorado
            }
        }
    }

    private synchronized void send(int cmd, int a0, int a1, byte[] d) throws IOException {
        int sum = 0;
        for (byte x : d) sum += x & 255;
        ByteBuffer b = ByteBuffer.allocate(24 + d.length).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(cmd).putInt(a0).putInt(a1).putInt(d.length).putInt(sum).putInt(~cmd).put(d);
        OutputStream o = socket.getOutputStream();
        o.write(b.array());
        o.flush();
    }

    /** Uma linha para o Injector. O ADB exige confirmação entre blocos, daí a espera. */
    private final Object order = new Object();
    void line(String l) throws IOException {
        synchronized (order) {
            if (!connected()) throw new IOException("sem ligação à TV");
            byte[] d = Io.utf8(l + "\n");
            for (int p = 0; p < d.length; p += 4096) {
                try { if (!window.tryAcquire(3, TimeUnit.SECONDS)) throw new IOException("a TV não respondeu"); }
                catch (InterruptedException e) { throw new IOException("interrompido"); }
                send(WRTE, 1, remoteId, java.util.Arrays.copyOfRange(d, p, Math.min(d.length, p + 4096)));
            }
        }
    }
}
