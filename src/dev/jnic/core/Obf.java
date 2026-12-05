package dev.jnic.core;

/**
 * RECOVERED SOURCE - HashHackV2.jar
 *
 * Custom string obfuscation layer. In the shipped jar this class carries the
 * SAME algorithm shown here (it is the decoder); the encrypted blobs live in
 * Strings.java as paired int[] constants (D1/D2 interleave) and every config
 * string is produced at runtime by Obf.load().
 *
 * Pipeline per character i (decode direction, exactly as implemented):
 *   1. interleave: even indices from D1, odd from D2
 *   2. xor  : v ^= K2 (67) for i==0, else v ^= previous output char
 *   3. rot  : v = ror8(v, (i*5 + K1) % 8)     with K1 = 187
 *   4. sbox : v = INV_SBOX[v]                 SBOX[x] = (53*x + 97) & 0xFF
 *   5. mask : v ^= (K2 + i*7) & 0xFF          (this becomes prevOut for next i)
 *
 * The plaintext of every blob is recovered in Strings.java (this file is the
 * public-key side of the scheme: it decodes but never encodes).
 */
public final class Obf {
    static final int K1 = 187;
    static final int K2 = 67;

    private static final int[] SBOX;
    private static final int[] INV_SBOX;

    private Obf() {
    }

    public static String load(int[] d1, int[] d2) {
        int n = d1.length + d2.length;
        int[] b = new int[n];
        for (int i = 0; i < n; i++) {
            b[i] = (i % 2 == 0) ? d1[i / 2] : d2[i / 2];
        }
        StringBuilder sb = new StringBuilder(n);
        int prevOut = K2;
        for (int i = 0; i < n; i++) {
            int v = b[i] & 0xFF;
            v ^= (i == 0) ? K2 : prevOut;
            v = ror(v, (i * 5 + K1) % 8);
            v = INV_SBOX[v];
            prevOut = (v ^ mask(i));
            sb.append((char) prevOut);
        }
        return sb.toString();
    }

    private static int ror(int v, int n) {
        n %= 8;
        return (v >>> n | v << (8 - n)) & 0xFF;
    }

    private static int mask(int i) {
        return (K2 + i * 7) & 0xFF;
    }

    static {
        SBOX = new int[256];
        INV_SBOX = new int[256];
        for (int i = 0; i < 256; i++) {
            SBOX[i] = (i * 53 + 97) & 0xFF;
        }
        for (int i = 0; i < 256; i++) {
            INV_SBOX[SBOX[i]] = i;
        }
    }
}
