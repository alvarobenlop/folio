package es.folio.common;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Component;

/** Cifrado autenticado (AES-256-GCM), HMAC con separación de usos y tokens aleatorios. */
@Component
public class Crypto {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int IV = 12;
    private final SecretKeySpec enc;
    private final SecretKeySpec mac;

    public Crypto(FolioProperties props) {
        if (props.secretKey() == null || props.secretKey().isBlank()) {
            throw new IllegalStateException("Falta APP_SECRET_KEY (32 bytes en base64). Genere una con: openssl rand -base64 32");
        }
        byte[] master;
        try {
            master = Base64.getDecoder().decode(props.secretKey().trim());
        } catch (IllegalArgumentException e) {
            master = new byte[0]; // sin la causa: su mensaje citaría parte de la clave
        }
        if (master.length != 32) throw new IllegalStateException("APP_SECRET_KEY no es válida: deben ser 32 bytes en base64. Genere una con: openssl rand -base64 32");
        enc = new SecretKeySpec(hmac(new SecretKeySpec(master, "HmacSHA256"), "folio/enc"), "AES");
        mac = new SecretKeySpec(hmac(new SecretKeySpec(master, "HmacSHA256"), "folio/mac"), "HmacSHA256");
    }

    public byte[] encrypt(byte[] plain) {
        try {
            byte[] iv = new byte[IV];
            RANDOM.nextBytes(iv);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, enc, new GCMParameterSpec(128, iv));
            byte[] out = c.doFinal(plain);
            return ByteBuffer.allocate(IV + out.length).put(iv).put(out).array();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Error de cifrado", e);
        }
    }

    public byte[] decrypt(byte[] data) {
        try {
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, enc, new GCMParameterSpec(128, data, 0, IV));
            return c.doFinal(data, IV, data.length - IV);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Contenido cifrado ilegible o manipulado", e);
        }
    }

    public String encryptText(String s) {
        return Base64.getEncoder().encodeToString(encrypt(s.getBytes(StandardCharsets.UTF_8)));
    }

    public String decryptText(String s) {
        return new String(decrypt(Base64.getDecoder().decode(s)), StandardCharsets.UTF_8);
    }

    public String sign(String s) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(hmac(mac, s));
    }

    public boolean verify(String s, String signature) {
        return MessageDigest.isEqual(sign(s).getBytes(StandardCharsets.UTF_8), signature.getBytes(StandardCharsets.UTF_8));
    }

    private static byte[] hmac(SecretKeySpec key, String s) {
        try {
            Mac m = Mac.getInstance("HmacSHA256");
            m.init(key);
            return m.doFinal(s.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    public static byte[] randomBytes(int n) {
        byte[] b = new byte[n];
        RANDOM.nextBytes(b);
        return b;
    }

    public static String randomToken() {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes(32));
    }

    public static String sha256(byte[] data) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    public static String sha256(String s) {
        return sha256(s.getBytes(StandardCharsets.UTF_8));
    }
}
