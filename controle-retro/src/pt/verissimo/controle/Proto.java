package pt.verissimo.controle;

import java.io.*;
import java.util.*;

/** Leitura e escrita mínimas de protobuf: só o que o protocolo da TV usa. */
final class Proto {
    private final ByteArrayOutputStream out = new ByteArrayOutputStream();

    static void varint(OutputStream o, long v) throws IOException {
        while ((v & ~0x7FL) != 0) { o.write((int) ((v & 0x7F) | 0x80)); v >>>= 7; }
        o.write((int) v);
    }
    Proto num(int field, long v) {
        try { varint(out, field << 3); varint(out, v); } catch (IOException e) { throw new IllegalStateException(e); }
        return this;
    }
    Proto bytes(int field, byte[] b) {
        try { varint(out, (field << 3) | 2); varint(out, b.length); out.write(b); } catch (IOException e) { throw new IllegalStateException(e); }
        return this;
    }
    Proto str(int field, String s) { return bytes(field, utf8(s)); }
    Proto msg(int field, Proto p) { return bytes(field, p.done()); }
    byte[] done() { return out.toByteArray(); }

    static byte[] utf8(String s) {
        try { return s.getBytes("UTF-8"); } catch (UnsupportedEncodingException e) { throw new IllegalStateException(e); }
    }

    static void writeFrame(OutputStream o, byte[] msg) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        varint(b, msg.length);
        b.write(msg);
        o.write(b.toByteArray());
        o.flush();
    }

    static byte[] readFrame(InputStream in) throws IOException {
        long len = 0; int shift = 0, c;
        do {
            c = in.read();
            if (c < 0) throw new EOFException();
            len |= (long) (c & 0x7F) << shift;
            shift += 7;
        } while ((c & 0x80) != 0 && shift < 35);
        if (len > 1 << 20) throw new IOException("mensagem demasiado grande");
        byte[] b = new byte[(int) len];
        new DataInputStream(in).readFully(b);
        return b;
    }

    /** Mensagem lida: último valor de cada campo (Long ou byte[]). */
    static final class Msg {
        final Map<Integer, Object> f = new HashMap<>();
        Msg(byte[] b) throws IOException {
            int[] p = {0};
            while (p[0] < b.length) {
                long tag = rd(b, p);
                int field = (int) (tag >>> 3);
                switch ((int) (tag & 7)) {
                    case 0: f.put(field, rd(b, p)); break;
                    case 1: p[0] += 8; break;
                    case 5: p[0] += 4; break;
                    case 2:
                        long n = rd(b, p);
                        if (n < 0 || n > b.length - p[0]) throw new IOException("protobuf truncado");
                        f.put(field, Arrays.copyOfRange(b, p[0], p[0] + (int) n));
                        p[0] += (int) n;
                        break;
                    default: throw new IOException("protobuf invalido");
                }
            }
        }
        private static long rd(byte[] b, int[] p) throws IOException {
            long v = 0;
            for (int s = 0; s < 64; s += 7) {
                if (p[0] >= b.length) throw new IOException("protobuf truncado");
                byte c = b[p[0]++];
                v |= (long) (c & 0x7F) << s;
                if (c >= 0) return v;
            }
            throw new IOException("varint invalido");
        }
        boolean has(int n) { return f.containsKey(n); }
        int num(int n) { Object o = f.get(n); return o instanceof Long ? ((Long) o).intValue() : 0; }
        String str(int n) throws IOException { Object o = f.get(n); return o instanceof byte[] ? new String((byte[]) o, "UTF-8") : ""; }
        Msg msg(int n) throws IOException { Object o = f.get(n); return new Msg(o instanceof byte[] ? (byte[]) o : new byte[0]); }
    }
}
