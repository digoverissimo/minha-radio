package pt.verissimo.controle;

import java.io.*;
import java.net.*;
import java.util.*;

/** Responde a "controle.local" para o atalho do iPhone continuar a servir se o IP da TV mudar. */
final class Mdns {
    static final String HOST = "controle";
    private volatile boolean stopped;
    private volatile MulticastSocket sock;

    static InetAddress lan() {
        try {
            for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!n.isUp() || n.isLoopback() || n.isPointToPoint()) continue;
                for (InetAddress a : Collections.list(n.getInetAddresses()))
                    if (a instanceof Inet4Address && a.isSiteLocalAddress()) return a;
            }
        } catch (IOException e) { /* sem rede */ }
        return null;
    }
    void start() {
        Thread t = new Thread(this::loop, "mdns");
        t.setDaemon(true);
        t.start();
    }
    void stop() { stopped = true; MulticastSocket s = sock; if (s != null) s.close(); }

    private void loop() {
        while (!stopped) {
            InetAddress ip = lan();
            if (ip != null) {
                try (MulticastSocket s = new MulticastSocket(null)) {
                    sock = s;
                    s.setReuseAddress(true);
                    s.bind(new InetSocketAddress(5353));
                    InetSocketAddress group = new InetSocketAddress(InetAddress.getByName("224.0.0.251"), 5353);
                    NetworkInterface nic = NetworkInterface.getByInetAddress(ip);
                    s.setNetworkInterface(nic);
                    s.joinGroup(group, nic);
                    s.setTimeToLive(255);
                    s.setSoTimeout(10000);
                    byte[] ans = answer(ip);
                    s.send(new DatagramPacket(ans, ans.length, group));
                    byte[] buf = new byte[4096];
                    while (!stopped && ip.equals(lan())) {
                        DatagramPacket p = new DatagramPacket(buf, buf.length);
                        try { s.receive(p); } catch (SocketTimeoutException e) { continue; }
                        if (asks(buf, p.getLength())) s.send(new DatagramPacket(ans, ans.length, group));
                    }
                } catch (IOException e) { /* rede mudou: recomeça */ }
            }
            try { Thread.sleep(3000); } catch (InterruptedException e) { return; }
        }
    }
    static boolean asks(byte[] b, int len) {
        if (len < 12 || (b[2] & 0x80) != 0) return false;
        byte[] n = name();
        for (int i = 12; i + n.length + 4 <= len; i++) {
            int j = 0;
            while (j < n.length && Character.toLowerCase((char) b[i + j]) == n[j]) j++;
            if (j == n.length) {
                int type = (b[i + j] & 0xFF) << 8 | (b[i + j + 1] & 0xFF);
                if (type == 1 || type == 28 || type == 255) return true;
            }
        }
        return false;
    }
    private static byte[] name() {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        for (String p : new String[]{HOST, "local"}) { byte[] b = Proto.utf8(p); o.write(b.length); o.write(b, 0, b.length); }
        o.write(0);
        return o.toByteArray();
    }
    static byte[] answer(InetAddress ip) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        DataOutputStream o = new DataOutputStream(b);
        o.writeShort(0); o.writeShort(0x8400); o.writeShort(0); o.writeShort(1); o.writeShort(0); o.writeShort(1);
        byte[] n = name();
        o.write(n); o.writeShort(1); o.writeShort(0x8001); o.writeInt(120); o.writeShort(4); o.write(ip.getAddress());
        // NSEC: só existe IPv4, para o iPhone não ficar à espera de IPv6.
        o.write(n); o.writeShort(47); o.writeShort(0x8001); o.writeInt(120); o.writeShort(n.length + 3);
        o.write(n); o.write(0); o.write(1); o.write(0x40);
        return b.toByteArray();
    }
}
