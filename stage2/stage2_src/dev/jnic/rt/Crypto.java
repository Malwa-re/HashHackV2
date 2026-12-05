package dev.jnic.rt;

/**
 * RECOVERED SOURCE - HashHackV2 stage 2 (dev.jnic.rt)
 *
 * Same AES-256-GCM helper as stage 1 (dev.jnic.core.Crypto) plus one addition:
 *
 * looksEncrypted() - operator convenience used for files/jar/module and
 * files/jar/miner: if the payload already starts with "PK" it is treated as a
 * plain zip/jar and used as-is, otherwise it is decrypted with the shared
 * campaign key (80a9bf02... - see Strings.AES_KEY).
 * Wire format when encrypted: [12-byte nonce | ciphertext | 16-byte GCM tag].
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

    static boolean looksEncrypted(byte[] data) {
        return data == null || data.length < 4 || data[0] != 'P' || data[1] != 'K';
    }

    static byte[] hexToBytes(String hex) {
        byte[] out = new byte[hex.length() / 2];
        for (int i = 0; i < out.length; i++) {
            out[i] = (byte) Integer.parseInt(hex.substring(i * 2, i * 2 + 2), 16);
        }
        return out;
    }
}
