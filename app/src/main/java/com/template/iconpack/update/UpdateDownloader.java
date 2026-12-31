package com.template.iconpack.update;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;

public final class UpdateDownloader {
    public interface Progress {
        void onProgress(long downloaded, long total, String status);
    }

    private volatile boolean cancelled;
    private volatile HttpURLConnection activeConnection;

    public void cancel() {
        cancelled = true;
        HttpURLConnection connection = activeConnection;
        if (connection != null) connection.disconnect();
    }

    public File download(UpdateManifest manifest, List<UpdateCandidate> mirrors,
                         File directory, Progress progress) throws UpdateException {
        cancelled = false;
        if (!directory.exists() && !directory.mkdirs()) {
            throw new UpdateException("storage", "无法创建更新下载目录");
        }
        File target = new File(directory, "update-" + manifest.getVersionCode() + ".apk");
        File part = new File(directory, target.getName() + ".part");
        if (target.exists()) {
            try {
                if (target.length() == manifest.getSize() &&
                        manifest.getSha256().equals(sha256(target))) {
                    return target;
                }
            } catch (Exception ignored) {}
            target.delete();
        }

        UpdateException last = null;
        for (UpdateCandidate mirror : mirrors) {
            if (cancelled) throw new UpdateException("cancelled", "已取消下载");
            try {
                downloadOne(
                        mirror.getApkAsset().getDownloadUrl(),
                        part,
                        manifest,
                        progress
                );
                if (!part.renameTo(target)) {
                    throw new UpdateException("storage", "无法完成 APK 原子改名");
                }
                return target;
            } catch (UpdateException error) {
                part.delete();
                last = error;
                if (cancelled) throw error;
            } catch (Exception error) {
                part.delete();
                last = new UpdateException("download", "APK 下载失败", error);
            }
        }
        throw last == null ? new UpdateException("download", "没有可用下载源") : last;
    }

    private void downloadOne(String initialUrl, File part, UpdateManifest manifest,
                             Progress progress) throws Exception {
        String current = UpdateHttpClient.requireHttps(initialUrl);
        for (int redirect = 0; redirect <= 5; redirect++) {
            if (cancelled) throw new UpdateException("cancelled", "已取消下载");
            HttpURLConnection connection = (HttpURLConnection) new URL(current).openConnection();
            activeConnection = connection;
            try {
                connection.setInstanceFollowRedirects(false);
                connection.setConnectTimeout(15000);
                connection.setReadTimeout(30000);
                connection.setRequestMethod("GET");
                connection.setRequestProperty("User-Agent", "IconPackTemplate");
                int status = connection.getResponseCode();
                if (status == 301 || status == 302 || status == 303 ||
                        status == 307 || status == 308) {
                    String location = connection.getHeaderField("Location");
                    if (location == null || redirect == 5) {
                        throw new UpdateException("https", "下载重定向无效");
                    }
                    current = new URL(new URL(current), location).toString();
                    current = UpdateHttpClient.requireHttps(current);
                    continue;
                }
                if (status != 200) {
                    throw new UpdateException("download", "APK 下载失败: HTTP " + status);
                }
                long contentLength = connection.getContentLength();
                if (contentLength > manifest.getSize()) {
                    throw new UpdateException("size", "APK 响应大小超过清单");
                }
                MessageDigest digest = MessageDigest.getInstance("SHA-256");
                long total = 0;
                long lastReport = 0;
                try (InputStream input = connection.getInputStream();
                     FileOutputStream output = new FileOutputStream(part, false)) {
                    byte[] buffer = new byte[16 * 1024];
                    int count;
                    while ((count = input.read(buffer)) != -1) {
                        if (cancelled) throw new UpdateException("cancelled", "已取消下载");
                        total += count;
                        if (total > manifest.getSize()) {
                            throw new UpdateException("size", "APK 大小超过清单");
                        }
                        output.write(buffer, 0, count);
                        digest.update(buffer, 0, count);
                        long now = System.currentTimeMillis();
                        if (progress != null && (now - lastReport >= 250 ||
                                total * 100 / manifest.getSize() >
                                        lastReport * 100 / Math.max(1, manifest.getSize()))) {
                            progress.onProgress(total, manifest.getSize(), "下载中");
                            lastReport = now;
                        }
                    }
                    output.getFD().sync();
                }
                if (total != manifest.getSize()) {
                    throw new UpdateException("size", "APK 大小与清单不一致");
                }
                if (!hex(digest.digest()).equals(manifest.getSha256())) {
                    throw new UpdateException("sha256", "APK SHA-256 与清单不一致");
                }
                if (progress != null) {
                    progress.onProgress(total, manifest.getSize(), "下载完成");
                }
                return;
            } finally {
                activeConnection = null;
                connection.disconnect();
            }
        }
        throw new UpdateException("https", "下载重定向过多");
    }

    private static String sha256(File file) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (FileInputStream input = new FileInputStream(file)) {
            byte[] buffer = new byte[16 * 1024];
            int count;
            while ((count = input.read(buffer)) != -1) digest.update(buffer, 0, count);
        }
        return hex(digest.digest());
    }

    private static String hex(byte[] bytes) {
        StringBuilder result = new StringBuilder();
        for (byte value : bytes) result.append(String.format("%02x", value));
        return result.toString();
    }
}
