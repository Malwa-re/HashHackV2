package dev.jnic.core;

/**
 * RECOVERED SOURCE - HashHackV2.jar
 *
 * Minimal AES-256-GCM decryptor for the stage-2 blob.
 * Wire format: [12-byte nonce][ciphertext][16-byte GCM auth tag]
 * (the tag is implicit: doFinal covers data[12..len) and validates it).
 */
public final class Crypto {

    private Crypto() {
    }

    public static byte[] decryptAesGcm(byte[] data, String keyHex) throws Exception {
        if (data.length < 28) { // 12-byte nonce + 16-byte tag minimum
            throw new IllegalArgumentException("payload too short");
        }
        byte[] key = hexToBytes(keyHex);
        javax.crypto.Cipher c = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding");
        c.init(javax.crypto.Cipher.DECRYPT_MODE,
                new javax.crypto.spec.SecretKeySpec(key, "AES"),
                new javax.crypto.spec.GCMParameterSpec(128, java.util.Arrays.copyOfRange(data, 0, 12)));
        return c.doFinal(data, 12, data.length - 12);
    }

    static byte[] hexToBytes(String hex) {
        byte[] out = new byte[hex.length() / 2];
        for (int i = 0; i < out.length; i++) {
            out[i] = (byte) Integer.parseInt(hex.substring(i * 2, i * 2 + 2), 16);
        }
        return out;
    }

    static String bytesToHex(byte[] b) {
        StringBuilder sb = new StringBuilder(b.length * 2);
        for (byte x : b) sb.append(String.format("%02x", x));
        return sb.toString();
    }

    static String utf8(byte[] b) {
        return new String(b, java.nio.charset.StandardCharsets.UTF_8);
    }
}
