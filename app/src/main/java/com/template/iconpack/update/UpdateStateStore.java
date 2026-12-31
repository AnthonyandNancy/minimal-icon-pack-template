package com.template.iconpack.update;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;

public final class UpdateStateStore {
    public static final class HttpCacheEntry {
        final String etag;
        final String lastModified;
        final byte[] body;

        HttpCacheEntry(String etag, String lastModified, byte[] body) {
            this.etag = etag == null ? "" : etag;
            this.lastModified = lastModified == null ? "" : lastModified;
            this.body = body;
        }
    }

    private final SharedPreferences preferences;
    private final File cacheDir;

    public UpdateStateStore(Context context) {
        Context app = context.getApplicationContext();
        preferences = app.getSharedPreferences("iconpack_update_state", Context.MODE_PRIVATE);
        cacheDir = new File(app.getFilesDir(), "updates/cache");
        if (!cacheDir.exists()) cacheDir.mkdirs();
    }

    public String getString(String key, String fallback) {
        return preferences.getString(key, fallback);
    }

    public void putString(String key, String value) {
        preferences.edit().putString(key, value == null ? "" : value).apply();
    }

    public void putLong(String key, long value) {
        preferences.edit().putLong(key, value).apply();
    }

    public long getLong(String key, long fallback) {
        return preferences.getLong(key, fallback);
    }

    public void putBoolean(String key, boolean value) {
        preferences.edit().putBoolean(key, value).apply();
    }

    public boolean getBoolean(String key, boolean fallback) {
        return preferences.getBoolean(key, fallback);
    }

    public void remove(String key) {
        preferences.edit().remove(key).apply();
    }

    public HttpCacheEntry getHttpCache(String url) {
        try {
            File metadata = cacheFile(url, ".meta");
            File body = cacheFile(url, ".body");
            if (!metadata.exists() || !body.exists()) return null;
            String[] lines = new String(readFile(metadata), StandardCharsets.UTF_8).split("\n", -1);
            if (lines.length < 2) return null;
            return new HttpCacheEntry(lines[0], lines[1], readFile(body));
        } catch (Exception ignored) {
            return null;
        }
    }

    public void saveHttpCache(String url, String etag, String lastModified, byte[] body) {
        try {
            writeFile(cacheFile(url, ".meta"),
                    ((etag == null ? "" : etag) + "\n" +
                            (lastModified == null ? "" : lastModified)).getBytes(StandardCharsets.UTF_8));
            writeFile(cacheFile(url, ".body"), body);
        } catch (Exception ignored) {}
    }

    private File cacheFile(String url, String suffix) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256")
                .digest(url.getBytes(StandardCharsets.UTF_8));
        StringBuilder name = new StringBuilder();
        for (byte value : digest) name.append(String.format("%02x", value));
        return new File(cacheDir, name + suffix);
    }

    private static byte[] readFile(File file) throws IOException {
        try (FileInputStream input = new FileInputStream(file)) {
            return UpdateHttpClient.readLimited(input, 4 * 1024 * 1024);
        } catch (UpdateException error) {
            throw new IOException(error);
        }
    }

    private static void writeFile(File file, byte[] data) throws IOException {
        try (FileOutputStream output = new FileOutputStream(file, false)) {
            output.write(data);
        }
    }
}
