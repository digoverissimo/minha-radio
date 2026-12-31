package pt.verissimo.controle;

import java.io.File;
import java.math.BigInteger;
import java.nio.*;
import java.security.*;
import java.security.interfaces.RSAPrivateCrtKey;
import java.security.spec.*;
import javax.crypto.Cipher;

/** Chave RSA do app para a depuração ADB. Criada uma vez, fica na pasta privada. */
final class AdbKey {
    private static final byte[] SHA1_PREFIX = {0x30, 0x21, 0x30, 9, 6, 5, 0x2B, 0x0E, 3, 2, 0x1A, 5, 0, 4, 0x14};
    private final RSAPrivateCrtKey key;

    AdbKey(File dir) throws Exception {
        File f = new File(dir, "adb.key");
        if (!f.exists()) {
            KeyPairGenerator g = KeyPairGenerator.getInstance("RSA");
            g.initialize(new RSAKeyGenParameterSpec(2048, RSAKeyGenParameterSpec.F4));
            Io.write(f, g.generateKeyPair().getPrivate().getEncoded());
        }
        key = (RSAPrivateCrtKey) KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(Io.read(f)));
    }

    /** O token já conta como resumo SHA-1: só falta o preenchimento PKCS#1. */
    byte[] sign(byte[] token) throws Exception {
        Cipher c = Cipher.getInstance("RSA/ECB/PKCS1Padding");
        c.init(Cipher.ENCRYPT_MODE, key);
        c.update(SHA1_PREFIX);
        return c.doFinal(token);
    }

    /** Formato próprio do Android: tamanho, -1/n mod 2^32, módulo, R^2 e expoente, em little-endian. */
    byte[] publicKey() {
        BigInteger n = key.getModulus(), w = BigInteger.ONE.shiftLeft(32);
        ByteBuffer b = ByteBuffer.allocate(524).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(64);
        b.putInt(n.modInverse(w).negate().mod(w).intValue());
        b.put(little(n));
        b.put(little(BigInteger.ONE.shiftLeft(4096).mod(n)));
        b.putInt(key.getPublicExponent().intValue());
        return Io.utf8(Io.base64(b.array()) + " controle-retro\0");
    }
    private static byte[] little(BigInteger v) {
        byte[] a = v.toByteArray(), r = new byte[256];
        for (int i = 0; i < 256 && i < a.length; i++) r[i] = a[a.length - 1 - i];
        return r;
    }
}
