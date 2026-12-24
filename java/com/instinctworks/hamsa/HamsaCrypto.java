package com.instinctworks.hamsa;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;

import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Hamsa message cipher.
 *
 * Key derivation : PBKDF2WithHmacSHA256, salt "hamsa-v1-key-salt", 210000 rounds, 256-bit key.
 * Message cipher : AES-256-GCM, random 12-byte nonce per message, 128-bit tag, no AAD.
 * Wire format    : base64url (no padding) of  version(1) || nonce(12) || ciphertext||tag.
 *
 * No third-party crypto, no invented primitives. This class has no Android dependency so the
 * same code runs on a plain JVM for tests.
 */
public final class HamsaCrypto {

    public static final byte VERSION = 1;
    public static final int KDF_ITERATIONS = 210000;
    public static final int NONCE_LEN = 12;
    public static final int TAG_BITS = 128;

    private static final byte[] SALT = "hamsa-v1-key-salt".getBytes(StandardCharsets.UTF_8);
    private static final SecureRandom RNG = new SecureRandom();

    private static String cachedKeyString;
    private static byte[] cachedKey;

    private HamsaCrypto() {
    }

    /** Drops spaces and line breaks so a key pasted from a chat still works. */
    public static String normalizeKey(String raw) {
        if (raw == null) return "";
        StringBuilder sb = new StringBuilder(raw.length());
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (!Character.isWhitespace(c) && c != '\u200f' && c != '\u200e' && c != '\ufeff') {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    public static byte[] deriveKey(String keyString) throws GeneralSecurityException {
        String k = normalizeKey(keyString);
        if (k.isEmpty()) throw new GeneralSecurityException("empty key");
        synchronized (HamsaCrypto.class) {
            if (cachedKey != null && k.equals(cachedKeyString)) return cachedKey;
        }
        PBEKeySpec spec = new PBEKeySpec(k.toCharArray(), SALT, KDF_ITERATIONS, 256);
        try {
            SecretKeyFactory factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
            byte[] key = factory.generateSecret(spec).getEncoded();
            synchronized (HamsaCrypto.class) {
                cachedKeyString = k;
                cachedKey = key;
            }
            return key;
        } finally {
            spec.clearPassword();
        }
    }

    public static String encrypt(String plain, String keyString) throws GeneralSecurityException {
        if (plain == null) plain = "";
        byte[] key = deriveKey(keyString);
        byte[] nonce = new byte[NONCE_LEN];
        RNG.nextBytes(nonce);

        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(TAG_BITS, nonce));
        byte[] sealed = cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8));

        byte[] out = new byte[1 + NONCE_LEN + sealed.length];
        out[0] = VERSION;
        System.arraycopy(nonce, 0, out, 1, NONCE_LEN);
        System.arraycopy(sealed, 0, out, 1 + NONCE_LEN, sealed.length);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(out);
    }

    public static String decrypt(String wire, String keyString) throws GeneralSecurityException {
        byte[] raw;
        try {
            raw = Base64.getUrlDecoder().decode(normalizeWire(wire));
        } catch (IllegalArgumentException e) {
            throw new GeneralSecurityException("not base64url");
        }
        if (raw.length < 1 + NONCE_LEN + 16) throw new GeneralSecurityException("too short");
        if (raw[0] != VERSION) throw new GeneralSecurityException("unknown version " + raw[0]);

        byte[] key = deriveKey(keyString);
        byte[] nonce = new byte[NONCE_LEN];
        System.arraycopy(raw, 1, nonce, 0, NONCE_LEN);
        int ctLen = raw.length - 1 - NONCE_LEN;
        byte[] sealed = new byte[ctLen];
        System.arraycopy(raw, 1 + NONCE_LEN, sealed, 0, ctLen);

        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(TAG_BITS, nonce));
        byte[] plain = cipher.doFinal(sealed);
        return new String(plain, StandardCharsets.UTF_8);
    }

    /** Cheap pre-check so the UI can tell "this looks like a Hamsa message" from random text. */
    public static boolean looksEncrypted(String s) {
        String w = normalizeWire(s);
        if (w.length() < 40) return false;
        for (int i = 0; i < w.length(); i++) {
            char c = w.charAt(i);
            boolean ok = (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '-' || c == '_' || c == '=';
            if (!ok) return false;
        }
        try {
            byte[] raw = Base64.getUrlDecoder().decode(w);
            return raw.length >= 1 + NONCE_LEN + 16 && raw[0] == VERSION;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    public static String randomKeyString() {
        byte[] b = new byte[32];
        RNG.nextBytes(b);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }

    private static String normalizeWire(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isWhitespace(c) || c == '\u200f' || c == '\u200e' || c == '\ufeff') continue;
            sb.append(c);
        }
        return sb.toString();
    }
}
