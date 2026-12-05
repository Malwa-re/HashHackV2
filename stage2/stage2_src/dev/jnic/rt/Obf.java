package dev.jnic.rt;

/**
 * RECOVERED SOURCE - HashHackV2 stage 2 (dev.jnic.rt)
 *
 * Identical string de-obfuscator to stage 1 (dev.jnic.core.Obf) - same keys
 * K1 = 187 / K2 = 67, same affine S-box. Pipeline per character i:
 *   1. interleave D1 (even) / D2 (odd)
 *   2. xor with K2 (i==0) or previous output
 *   3. ror8(v, (i*5 + K1) % 8)
 *   4. inverse S-box (SBOX[x] = (53*x + 97) & 0xFF)
 *   5. xor mask (K2 + i*7) & 0xFF
 * All plaintexts are inlined in Strings.java / strings_decoded.txt.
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
        for (int i = 0; i < 256; i++) SBOX[i] = (i * 53 + 97) & 0xFF;
        for (int i = 0; i < 256; i++) INV_SBOX[SBOX[i]] = i;
    }
}
