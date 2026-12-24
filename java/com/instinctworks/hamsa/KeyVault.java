package com.instinctworks.hamsa;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Stores the user's key string in app-private storage, wrapped with an AES key that lives in the
 * Android keystore when the device offers one. If the keystore is unavailable the key is kept
 * unwrapped in the same private file rather than lost.
 */
public final class KeyVault {

    private static final String PREFS = "hamsa_store";
    private static final String K_WRAPPED = "key_wrapped";
    private static final String K_PLAIN = "key_plain";
    private static final String K_SET = "key_set";
    private static final String ALIAS = "hamsa_wrap_v1";

    private KeyVault() {
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static boolean hasKey(Context ctx) {
        return prefs(ctx).getBoolean(K_SET, false);
    }

    public static void save(Context ctx, String keyString) {
        String k = HamsaCrypto.normalizeKey(keyString);
        SharedPreferences p = prefs(ctx);
        boolean wrapped = false;
        if (!k.isEmpty()) {
            try {
                byte[] iv = new byte[12];
                new java.security.SecureRandom().nextBytes(iv);
                Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
                c.init(Cipher.ENCRYPT_MODE, wrapKey(), new GCMParameterSpec(128, iv));
                byte[] ct = c.doFinal(k.getBytes("UTF-8"));
                byte[] out = new byte[iv.length + ct.length];
                System.arraycopy(iv, 0, out, 0, iv.length);
                System.arraycopy(ct, 0, out, iv.length, ct.length);
                p.edit().putString(K_WRAPPED, Base64.encodeToString(out, Base64.NO_WRAP))
                        .remove(K_PLAIN).putBoolean(K_SET, true).apply();
                wrapped = true;
            } catch (Throwable ignored) {
                wrapped = false;
            }
        }
        if (!wrapped) {
            p.edit().putString(K_PLAIN, k).remove(K_WRAPPED).putBoolean(K_SET, !k.isEmpty()).apply();
        }
    }

    public static String load(Context ctx) {
        SharedPreferences p = prefs(ctx);
        String wrapped = p.getString(K_WRAPPED, null);
        if (wrapped != null) {
            try {
                byte[] all = Base64.decode(wrapped, Base64.NO_WRAP);
                byte[] iv = new byte[12];
                System.arraycopy(all, 0, iv, 0, 12);
                byte[] ct = new byte[all.length - 12];
                System.arraycopy(all, 12, ct, 0, ct.length);
                Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
                c.init(Cipher.DECRYPT_MODE, wrapKey(), new GCMParameterSpec(128, iv));
                return new String(c.doFinal(ct), "UTF-8");
            } catch (Throwable ignored) {
                // fall through to the plain copy
            }
        }
        return p.getString(K_PLAIN, "");
    }

    public static void clear(Context ctx) {
        prefs(ctx).edit().clear().apply();
    }

    private static SecretKey wrapKey() throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        if (ks.containsAlias(ALIAS)) {
            return ((KeyStore.SecretKeyEntry) ks.getEntry(ALIAS, null)).getSecretKey();
        }
        KeyGenerator kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        kg.init(new KeyGenParameterSpec.Builder(ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build());
        return kg.generateKey();
    }
}
