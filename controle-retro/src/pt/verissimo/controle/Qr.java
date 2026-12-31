package pt.verissimo.controle;

/** QR versão 3, correção L, até 53 bytes: chega para o endereço do controle. */
final class Qr {
    static final int N = 29;

    static boolean[][] encode(String text) {
        byte[] t = Proto.utf8(text);
        if (t.length > 53) throw new IllegalArgumentException("texto longo");
        boolean[] bits = new boolean[70 * 8];
        int[] p = {0};
        put(bits, p, 4, 4);
        put(bits, p, t.length, 8);
        for (byte b : t) put(bits, p, b & 0xFF, 8);
        p[0] = Math.min(55 * 8, p[0] + 4);
        p[0] = (p[0] + 7) / 8 * 8;
        for (int pad = 0xEC; p[0] < 55 * 8; pad ^= 0xEC ^ 0x11) put(bits, p, pad, 8);
        int[] gen = {1};
        for (int i = 0, r = 1; i < 15; i++, r = mul(r, 2)) {
            int[] g = new int[gen.length + 1];
            for (int j = 0; j < gen.length; j++) { g[j] ^= gen[j]; g[j + 1] ^= mul(gen[j], r); }
            gen = g;
        }
        int[] rem = new int[70];
        for (int i = 0; i < 55; i++) for (int j = 0; j < 8; j++) if (bits[i * 8 + j]) rem[i] |= 128 >> j;
        for (int i = 0; i < 55; i++) { int c = rem[i]; for (int j = 0; j < 16; j++) rem[i + j] ^= mul(gen[j], c); }
        for (int i = 55; i < 70; i++) put(bits, p, rem[i], 8);

        boolean[][] m = new boolean[N][N], used = new boolean[N][N];
        for (int i = 0; i < N; i++) { set(m, used, 6, i, i % 2 == 0); set(m, used, i, 6, i % 2 == 0); }
        int[][] corners = {{3, 3}, {3, N - 4}, {N - 4, 3}};
        for (int[] c : corners) for (int y = -4; y <= 4; y++) for (int x = -4; x <= 4; x++) {
            int r = c[0] + y, k = c[1] + x, d = Math.max(Math.abs(x), Math.abs(y));
            if (r >= 0 && r < N && k >= 0 && k < N) set(m, used, r, k, d != 2 && d != 4);
        }
        for (int y = -2; y <= 2; y++) for (int x = -2; x <= 2; x++) set(m, used, 22 + y, 22 + x, Math.max(Math.abs(x), Math.abs(y)) != 1);
        // Formato: nível L, máscara 0
        int data = 1 << 3, r = data;
        for (int i = 0; i < 10; i++) r = (r << 1) ^ ((r >> 9) * 0x537);
        int f = (data << 10 | r) ^ 0x5412;
        for (int i = 0; i < 15; i++) {
            boolean v = (f >> i & 1) != 0;
            if (i < 6) set(m, used, i, 8, v); else if (i == 6) set(m, used, 7, 8, v); else if (i == 7) set(m, used, 8, 8, v);
            else if (i == 8) set(m, used, 8, 7, v); else set(m, used, 8, 14 - i, v);
            if (i < 8) set(m, used, 8, N - 1 - i, v); else set(m, used, N - 15 + i, 8, v);
        }
        set(m, used, N - 8, 8, true);
        int i = 0;
        for (int right = N - 1; right >= 1; right -= 2) {
            if (right == 6) right = 5;
            for (int v = 0; v < N; v++) for (int j = 0; j < 2; j++) {
                int x = right - j, y = ((right + 1) & 2) == 0 ? N - 1 - v : v;
                if (used[y][x]) continue;
                boolean b = i < bits.length && bits[i];
                i++;
                m[y][x] = b ^ ((x + y) % 2 == 0);
            }
        }
        return m;
    }
    private static void put(boolean[] b, int[] p, int v, int n) { for (int i = n - 1; i >= 0; i--) b[p[0]++] = (v >> i & 1) != 0; }
    private static void set(boolean[][] m, boolean[][] u, int r, int c, boolean v) { m[r][c] = v; u[r][c] = true; }
    private static int mul(int a, int b) { int z = 0; for (int i = 7; i >= 0; i--) { z = (z << 1) ^ ((z >> 7) * 0x11D); z ^= (b >> i & 1) * a; } return z; }
}
