package dev.link06.carcontrol;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.util.Base64;

import org.json.JSONArray;

import java.security.KeyStore;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

final class KeyVault {
    private static final String ALIAS = "dev.link06.carcontrol.vault.v1";

    private static SecretKey key() throws Exception {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        SecretKey key = (SecretKey) store.getKey(ALIAS, null);
        if (key != null) return key;
        KeyGenerator generator = KeyGenerator.getInstance("AES", "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(ALIAS,
                android.security.keystore.KeyProperties.PURPOSE_ENCRYPT
                        | android.security.keystore.KeyProperties.PURPOSE_DECRYPT)
                .setKeySize(256).setBlockModes(android.security.keystore.KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(android.security.keystore.KeyProperties.ENCRYPTION_PADDING_NONE)
                .build());
        return generator.generateKey();
    }

    static String seal(String value) {
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key());
            byte[] iv = cipher.getIV();
            byte[] encrypted = cipher.doFinal(value.getBytes("UTF-8"));
            byte[] result = new byte[iv.length + encrypted.length];
            System.arraycopy(iv, 0, result, 0, iv.length);
            System.arraycopy(encrypted, 0, result, iv.length, encrypted.length);
            return Base64.encodeToString(result, Base64.NO_WRAP);
        } catch (Exception e) {
            throw new IllegalStateException("本机密钥库不可用", e);
        }
    }

    static String open(String value) {
        try {
            byte[] data = Base64.decode(value, Base64.NO_WRAP);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, data, 0, 12));
            return new String(cipher.doFinal(data, 12, data.length - 12), "UTF-8");
        } catch (Exception e) {
            throw new IllegalStateException("无法解密本机凭证，请重新登录或导入钥匙", e);
        }
    }

    static SharedPreferences preferences(Context context, String name) {
        return new EncryptedPreferences(context.getApplicationContext()
                .getSharedPreferences(name + "_encrypted", Context.MODE_PRIVATE));
    }

    private static final class EncryptedPreferences implements SharedPreferences {
        private final SharedPreferences store;

        EncryptedPreferences(SharedPreferences store) {
            this.store = store;
        }

        @Override public Map<String, ?> getAll() {
            Map<String, Object> values = new HashMap<>();
            for (Map.Entry<String, ?> entry : store.getAll().entrySet()) {
                if (entry.getValue() instanceof String) values.put(entry.getKey(), open((String) entry.getValue()));
            }
            return values;
        }

        @Override public String getString(String key, String fallback) {
            String value = store.getString(key, null);
            return value == null ? fallback : open(value);
        }

        @Override public Set<String> getStringSet(String key, Set<String> fallback) {
            try {
                String value = getString(key, null);
                if (value == null) return fallback;
                Set<String> result = new LinkedHashSet<>();
                JSONArray array = new JSONArray(value);
                for (int i = 0; i < array.length(); i++) result.add(array.getString(i));
                return result;
            } catch (Exception e) {
                return fallback;
            }
        }

        @Override public int getInt(String key, int fallback) {
            String value = getString(key, null);
            return value == null ? fallback : Integer.parseInt(value);
        }

        @Override public long getLong(String key, long fallback) {
            String value = getString(key, null);
            return value == null ? fallback : Long.parseLong(value);
        }

        @Override public float getFloat(String key, float fallback) {
            String value = getString(key, null);
            return value == null ? fallback : Float.parseFloat(value);
        }

        @Override public boolean getBoolean(String key, boolean fallback) {
            String value = getString(key, null);
            return value == null ? fallback : Boolean.parseBoolean(value);
        }

        @Override public boolean contains(String key) { return store.contains(key); }
        @Override public Editor edit() { return new EncryptedEditor(store.edit()); }
        @Override public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener listener) { store.registerOnSharedPreferenceChangeListener(listener); }
        @Override public void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener listener) { store.unregisterOnSharedPreferenceChangeListener(listener); }
    }

    private static final class EncryptedEditor implements SharedPreferences.Editor {
        private final SharedPreferences.Editor editor;

        EncryptedEditor(SharedPreferences.Editor editor) { this.editor = editor; }

        @Override public SharedPreferences.Editor putString(String key, String value) {
            if (value == null) editor.remove(key); else editor.putString(key, seal(value));
            return this;
        }

        @Override public SharedPreferences.Editor putStringSet(String key, Set<String> values) {
            return putString(key, values == null ? null : new JSONArray(values).toString());
        }

        @Override public SharedPreferences.Editor putInt(String key, int value) { return putString(key, String.valueOf(value)); }
        @Override public SharedPreferences.Editor putLong(String key, long value) { return putString(key, String.valueOf(value)); }
        @Override public SharedPreferences.Editor putFloat(String key, float value) { return putString(key, String.valueOf(value)); }
        @Override public SharedPreferences.Editor putBoolean(String key, boolean value) { return putString(key, String.valueOf(value)); }
        @Override public SharedPreferences.Editor remove(String key) { editor.remove(key); return this; }
        @Override public SharedPreferences.Editor clear() { editor.clear(); return this; }
        @Override public boolean commit() { return editor.commit(); }
        @Override public void apply() { editor.apply(); }
    }
}
