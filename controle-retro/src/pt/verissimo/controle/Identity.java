package pt.verissimo.controle;

import java.io.*;
import java.math.BigInteger;
import java.net.Socket;
import java.security.*;
import java.security.cert.*;
import java.security.spec.PKCS8EncodedKeySpec;
import java.text.SimpleDateFormat;
import java.util.*;
import javax.net.ssl.*;

/** Chave e certificado próprios, criados uma vez e guardados na pasta privada do app. */
final class Identity {
    final PrivateKey key;
    final X509Certificate cert;

    Identity(File dir) throws Exception {
        File k = new File(dir, "id2.key"), c = new File(dir, "id2.crt");
        if (!k.exists() || !c.exists()) {
            KeyPairGenerator g = KeyPairGenerator.getInstance("RSA");
            g.initialize(2048);
            KeyPair kp = g.generateKeyPair();
            write(k, kp.getPrivate().getEncoded());
            write(c, selfSigned(kp));
        }
        key = KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(read(k)));
        cert = (X509Certificate) CertificateFactory.getInstance("X.509").generateCertificate(new ByteArrayInputStream(read(c)));
    }

    SSLSocketFactory sockets() throws Exception {
        X509ExtendedKeyManager km = new X509ExtendedKeyManager() {
            public String[] getClientAliases(String t, Principal[] i) { return new String[]{"id"}; }
            public String chooseClientAlias(String[] t, Principal[] i, Socket s) { return "id"; }
            public String chooseEngineClientAlias(String[] t, Principal[] i, SSLEngine e) { return "id"; }
            public String[] getServerAliases(String t, Principal[] i) { return null; }
            public String chooseServerAlias(String t, Principal[] i, Socket s) { return null; }
            public X509Certificate[] getCertificateChain(String a) { return new X509Certificate[]{cert}; }
            public PrivateKey getPrivateKey(String a) { return key; }
        };
        // A TV usa um certificado autoassinado e a ligação nunca sai do próprio aparelho.
        X509TrustManager tm = new X509TrustManager() {
            public void checkClientTrusted(X509Certificate[] c, String a) { }
            public void checkServerTrusted(X509Certificate[] c, String a) { }
            public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
        };
        SSLContext ctx = SSLContext.getInstance("TLS");
        ctx.init(new KeyManager[]{km}, new TrustManager[]{tm}, new SecureRandom());
        return ctx.getSocketFactory();
    }

    // --- X.509 autoassinado, em DER ---
    private static byte[] selfSigned(KeyPair kp) throws Exception {
        byte[] alg = der(0x30, der(6, new byte[]{0x2A, (byte) 0x86, 0x48, (byte) 0x86, (byte) 0xF7, 0x0D, 1, 1, 11}), der(5));
        byte[] name = der(0x30, der(0x31, der(0x30, der(6, new byte[]{0x55, 4, 3}), der(0x0C, Proto.utf8("controle-retro")))));
        SimpleDateFormat f = new SimpleDateFormat("yyyyMMddHHmmss'Z'", Locale.US);
        f.setTimeZone(TimeZone.getTimeZone("UTC"));
        // Início fixo no passado: as TVs arrancam por vezes com o relógio errado.
        byte[] validity = der(0x30, der(0x17, Proto.utf8("200101000000Z")), der(0x18, Proto.utf8("20600101000000Z")));
        byte[] tbs = der(0x30,
                der(0xA0, der(2, new byte[]{2})),
                der(2, BigInteger.valueOf(1000).toByteArray()),
                alg, name, validity, name, kp.getPublic().getEncoded(),
                // Mesmas extensões da implementação de referência: CA com pathlen 0 e nome alternativo.
                der(0xA3, der(0x30,
                        der(0x30, der(6, new byte[]{0x55, 0x1D, 0x13}), der(4, der(0x30, der(1, new byte[]{-1}), der(2, new byte[]{0})))),
                        der(0x30, der(6, new byte[]{0x55, 0x1D, 0x11}), der(4, der(0x30, der(0x82, Proto.utf8("controle-retro"))))))));
        Signature s = Signature.getInstance("SHA256withRSA");
        s.initSign(kp.getPrivate());
        s.update(tbs);
        byte[] sig = s.sign(), bits = new byte[sig.length + 1];
        System.arraycopy(sig, 0, bits, 1, sig.length);
        return der(0x30, tbs, alg, der(3, bits));
    }
    private static byte[] der(int tag, byte[]... parts) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        int n = 0;
        for (byte[] p : parts) n += p.length;
        o.write(tag);
        if (n < 128) o.write(n);
        else if (n < 256) { o.write(0x81); o.write(n); }
        else { o.write(0x82); o.write(n >> 8); o.write(n); }
        for (byte[] p : parts) o.write(p, 0, p.length);
        return o.toByteArray();
    }
    static byte[] read(File f) throws IOException {
        try (FileInputStream in = new FileInputStream(f)) { return HttpServer.readAll(in); }
    }
    static void write(File f, byte[] b) throws IOException {
        try (FileOutputStream o = new FileOutputStream(f)) { o.write(b); }
    }
}
