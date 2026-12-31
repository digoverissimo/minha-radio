package pt.verissimo.controle;

import java.io.*;

final class Io {
    static byte[] utf8(String s) {
        try { return s.getBytes("UTF-8"); } catch (UnsupportedEncodingException e) { throw new IllegalStateException(e); }
    }
    static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] b = new byte[8192];
        for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
        return o.toByteArray();
    }
    static byte[] read(File f) throws IOException { try (FileInputStream in = new FileInputStream(f)) { return readAll(in); } }
    static void write(File f, byte[] b) throws IOException { try (FileOutputStream o = new FileOutputStream(f)) { o.write(b); } }
    static void close(Closeable c) { if (c != null) try { c.close(); } catch (IOException e) { /* já fechado */ } }

    private static final String A = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
    static String base64(byte[] b) {
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < b.length; i += 3) {
            int v = (b[i] & 255) << 16 | (i + 1 < b.length ? (b[i + 1] & 255) << 8 : 0) | (i + 2 < b.length ? b[i + 2] & 255 : 0);
            s.append(A.charAt(v >> 18)).append(A.charAt(v >> 12 & 63))
                    .append(i + 1 < b.length ? A.charAt(v >> 6 & 63) : '=').append(i + 2 < b.length ? A.charAt(v & 63) : '=');
        }
        return s.toString();
    }
}
