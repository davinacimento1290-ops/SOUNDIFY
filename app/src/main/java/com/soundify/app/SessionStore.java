package com.soundify.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

final class SessionStore {
    private static final String PREFS = "soundify_secure_session";
    private static final String TOKEN = "access_token";
    private static final String DONO_TOKEN = "dono_access_token";
    private static final String KEY_ALIAS = "soundify_session_key";
    private static final String DONO_KEY_ALIAS = "soundify_dono_session_key";

    private SessionStore() { }

    static synchronized void saveToken(Context context, String token) throws Exception {
        saveEncrypted(context, TOKEN, token, KEY_ALIAS);
    }

    static synchronized String getToken(Context context) {
        return getEncrypted(context, TOKEN, KEY_ALIAS);
    }

    static synchronized void saveDonoToken(Context context, String token) throws Exception {
        saveEncrypted(context, DONO_TOKEN, token, DONO_KEY_ALIAS);
    }

    static synchronized String getDonoToken(Context context) {
        return getEncrypted(context, DONO_TOKEN, DONO_KEY_ALIAS);
    }

    private static void saveEncrypted(Context context, String preference, String token, String alias) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, getKey(alias));
        byte[] iv = cipher.getIV();
        byte[] encrypted = cipher.doFinal(token.getBytes(StandardCharsets.UTF_8));
        ByteBuffer buffer = ByteBuffer.allocate(4 + iv.length + encrypted.length);
        buffer.putInt(iv.length).put(iv).put(encrypted);
        prefs(context).edit().putString(preference, android.util.Base64.encodeToString(buffer.array(), android.util.Base64.NO_WRAP)).apply();
    }

    private static String getEncrypted(Context context, String preference, String alias) {
        try {
            String stored = prefs(context).getString(preference, null);
            if (stored == null) return null;
            byte[] raw = android.util.Base64.decode(stored, android.util.Base64.NO_WRAP);
            ByteBuffer buffer = ByteBuffer.wrap(raw);
            int ivLength = buffer.getInt();
            if (ivLength < 12 || ivLength > 16 || buffer.remaining() <= ivLength) throw new IllegalStateException("Sessão inválida");
            byte[] iv = new byte[ivLength];
            buffer.get(iv);
            byte[] encrypted = new byte[buffer.remaining()];
            buffer.get(encrypted);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, getKey(alias), new GCMParameterSpec(128, iv));
            return new String(cipher.doFinal(encrypted), StandardCharsets.UTF_8);
        } catch (Exception error) {
            clearPreference(context, preference);
            return null;
        }
    }

    static boolean hasToken(Context context) {
        String token = getToken(context);
        return token != null && !token.isEmpty();
    }

    static void clear(Context context) {
        clearPreference(context, TOKEN);
    }

    static void clearDonoToken(Context context) {
        clearPreference(context, DONO_TOKEN);
    }

    private static void clearPreference(Context context, String key) {
        prefs(context).edit().remove(key).apply();
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static SecretKey getKey(String alias) throws Exception {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        if (store.containsAlias(alias)) return (SecretKey) store.getKey(alias, null);
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(alias,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build());
        return generator.generateKey();
    }
}
