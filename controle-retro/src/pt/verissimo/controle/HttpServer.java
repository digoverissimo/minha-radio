package pt.verissimo.controle;

import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;

/** Servidor HTTP mínimo. Tudo vive em /r/CHAVE/, por isso só entra quem leu o QR na TV. */
final class HttpServer {
    interface Apps { String json(); byte[] icon(String pkg); }

    private static final Map<String, Integer> KEYS = new HashMap<>();
    static {
        String[] k = ("HOME 3,BACK 4,UP 19,DOWN 20,LEFT 21,RIGHT 22,OK 23,VOLUP 24,VOLDOWN 25,POWER 26,ENTER 66,DEL 67,"
                + "MENU 82,PLAY 85,STOP 86,NEXT 87,PREV 88,REW 89,FF 90,MUTE 164,INFO 165,CHUP 166,CHDOWN 167,GUIDE 172,"
                + "SETTINGS 176,INPUT 178").split(",");
        for (String s : k) KEYS.put(s.split(" ")[0], Integer.parseInt(s.split(" ")[1]));
        for (int i = 0; i < 10; i++) KEYS.put("" + i, 7 + i);
    }

    private final TvClient tv;
    private final byte[] page, icon;
    private final Apps apps;
    private final String base;
    private final ServerSocket server;
    private final ExecutorService pool = new ThreadPoolExecutor(0, 24, 30, TimeUnit.SECONDS, new SynchronousQueue<Runnable>());

    HttpServer(int port, String token, TvClient tv, byte[] page, byte[] icon, Apps apps) throws IOException {
        this.base = "/r/" + token + "/";
        this.tv = tv; this.page = page; this.icon = icon; this.apps = apps;
        server = new ServerSocket();
        server.setReuseAddress(true);
        server.bind(new InetSocketAddress(port));
    }
    void start() {
        Thread t = new Thread(() -> {
            while (!server.isClosed()) {
                try {
                    Socket s = server.accept();
                    try { pool.execute(() -> serve(s)); } catch (RejectedExecutionException e) { s.close(); }
                } catch (IOException e) { /* fechado ou ligação perdida */ }
            }
        }, "http");
        t.setDaemon(true);
        t.start();
    }
    void stop() { try { server.close(); } catch (IOException e) { /* já fechado */ } pool.shutdownNow(); }

    private void serve(Socket s) {
        try (Socket c = s) {
            c.setSoTimeout(25000);
            c.setTcpNoDelay(true);
            InputStream in = new BufferedInputStream(c.getInputStream());
            OutputStream out = c.getOutputStream();
            String line;
            while ((line = line(in)) != null && !line.isEmpty()) {
                String[] rq = line.split(" ");
                if (rq.length < 2) return;
                int len = 0;
                boolean keep = true;
                for (String h; (h = line(in)) != null && !h.isEmpty(); ) {
                    String l = h.toLowerCase(Locale.US);
                    if (l.startsWith("content-length:")) len = Integer.parseInt(l.substring(15).trim());
                    if (l.startsWith("connection:") && l.contains("close")) keep = false;
                }
                if (len < 0 || len > 8192) return;
                byte[] body = new byte[len];
                new DataInputStream(in).readFully(body);
                route(out, rq[0], rq[1], new String(body, "UTF-8"));
                if (!keep) return;
            }
        } catch (IOException | NumberFormatException e) { /* cliente saiu */ }
    }

    private void route(OutputStream o, String method, String url, String body) throws IOException {
        int q = url.indexOf('?');
        String path = q < 0 ? url : url.substring(0, q), arg = q < 0 ? "" : URLDecoder.decode(url.substring(q + 1), "UTF-8");
        if (!path.startsWith(base)) { reply(o, 404, "text/plain", Proto.utf8("Abre o Controle Retro na TV e le o codigo QR.")); return; }
        String p = path.substring(base.length());
        try {
            if (method.equals("GET")) {
                switch (p) {
                    case "": reply(o, 200, "text/html; charset=utf-8", page); return;
                    case "icon.png": reply(o, 200, "image/png", icon); return;
                    case "state": json(o, 200, state()); return;
                    case "apps": json(o, 200, apps.json()); return;
                    case "appicon":
                        byte[] b = apps.icon(arg);
                        if (b != null) { reply(o, 200, "image/png", b); return; }
                }
            } else if (method.equals("POST")) {
                switch (p) {
                    case "key":
                        String[] a = arg.split(",");
                        Integer code = KEYS.get(a[0]);
                        if (code == null) break;
                        tv.key(code, a.length > 1 ? (a[1].equals("down") ? 1 : 2) : TvClient.SHORT);
                        json(o, 200, "{}"); return;
                    case "text": tv.text(body); json(o, 200, "{}"); return;
                    case "app":
                        if (!body.matches("[A-Za-z0-9_.]{1,200}")) break;
                        tv.launch("market://launch?id=" + body);
                        json(o, 200, "{}"); return;
                    case "pair": tv.pairStart(); json(o, 200, "{}"); return;
                    case "code": json(o, 200, "{\"ok\":" + tv.pairFinish(body.trim()) + "}"); return;
                }
            }
            json(o, 404, "{}");
        } catch (Exception e) {
            json(o, 503, "{\"error\":" + quote(String.valueOf(e.getMessage())) + "}");
        }
    }
    private String state() {
        return "{\"paired\":" + tv.paired + ",\"connected\":" + tv.connected + ",\"on\":" + tv.on + ",\"vol\":" + tv.volume
                + ",\"max\":" + tv.volumeMax + ",\"muted\":" + tv.muted + ",\"app\":" + quote(tv.app) + ",\"error\":" + quote(tv.error) + ",\"model\":" + quote(tv.model) + "}";
    }
    static String quote(String s) {
        StringBuilder b = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            if (c == '"' || c == '\\') b.append('\\').append(c);
            else if (c < 32) b.append(' ');
            else b.append(c);
        }
        return b.append('"').toString();
    }
    private static void json(OutputStream o, int code, String s) throws IOException { reply(o, code, "application/json; charset=utf-8", Proto.utf8(s)); }
    private static void reply(OutputStream o, int code, String type, byte[] b) throws IOException {
        ByteArrayOutputStream r = new ByteArrayOutputStream();
        r.write(Proto.utf8("HTTP/1.1 " + code + (code == 200 ? " OK" : " Erro") + "\r\nContent-Type: " + type + "\r\nContent-Length: " + b.length
                + "\r\nCache-Control: " + (type.equals("image/png") ? "max-age=86400" : "no-store") + "\r\nReferrer-Policy: no-referrer\r\nX-Frame-Options: DENY\r\n\r\n"));
        r.write(b);
        o.write(r.toByteArray());
        o.flush();
    }
    private static String line(InputStream in) throws IOException {
        StringBuilder b = new StringBuilder();
        for (int c; (c = in.read()) != '\n'; ) {
            if (c < 0) return b.length() == 0 ? null : b.toString();
            if (c != '\r') b.append((char) c);
            if (b.length() > 8192) throw new IOException("linha demasiado longa");
        }
        return b.toString();
    }
    static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] b = new byte[8192];
        for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
        return o.toByteArray();
    }
}
