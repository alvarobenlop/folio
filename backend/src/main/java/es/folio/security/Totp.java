package es.folio.security;

import es.folio.common.Crypto;
import java.nio.ByteBuffer;
import java.security.GeneralSecurityException;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/** TOTP (RFC 6238): SHA-1, 6 dígitos, 30 s, tolerancia ±1 intervalo. */
public final class Totp {
    private static final String B32 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";

    private Totp() {}

    public static String newSecret() {
        StringBuilder s = new StringBuilder();
        for (byte b : Crypto.randomBytes(32)) s.append(B32.charAt(b & 31));
        return s.toString();
    }

    /** Devuelve el intervalo aceptado o -1. El llamante lo guarda para impedir reutilizar un código. */
    public static long match(String secret, String code, long epochSecond, long lastStep) {
        if (code == null || !code.matches("\\d{6}")) return -1;
        long step = epochSecond / 30;
        for (long s = step - 1; s <= step + 1; s++) if (s > lastStep && code(secret, s).equals(code)) return s;
        return -1;
    }

    public static String code(String secret, long step) {
        try {
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(decode(secret), "HmacSHA1"));
            byte[] h = mac.doFinal(ByteBuffer.allocate(8).putLong(step).array());
            int o = h[h.length - 1] & 0xf;
            int bin = ByteBuffer.wrap(h, o, 4).getInt() & 0x7fffffff;
            return String.format("%06d", bin % 1_000_000);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private static byte[] decode(String s) {
        ByteBuffer out = ByteBuffer.allocate(s.length() * 5 / 8);
        int buf = 0;
        int bits = 0;
        for (char c : s.toCharArray()) {
            buf = buf << 5 | B32.indexOf(c);
            bits += 5;
            if (bits >= 8) {
                bits -= 8;
                out.put((byte) (buf >> bits));
            }
        }
        return out.array();
    }
}
