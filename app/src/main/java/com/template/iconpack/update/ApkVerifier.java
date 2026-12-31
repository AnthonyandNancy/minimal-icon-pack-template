package com.template.iconpack.update;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.content.pm.SigningInfo;
import android.os.Build;

import java.io.File;
import java.io.FileInputStream;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

public final class ApkVerifier {
    private final Context context;

    public ApkVerifier(Context context) {
        this.context = context.getApplicationContext();
    }

    public void verify(File apk, UpdateManifest manifest) throws UpdateException {
        if (!apk.isFile() || apk.length() != manifest.getSize()) {
            throw new UpdateException("size", "APK 文件大小与清单不一致");
        }
        try {
            if (!sha256(apk).equals(manifest.getSha256())) {
                throw new UpdateException("sha256", "APK SHA-256 与清单不一致");
            }
        } catch (UpdateException error) {
            throw error;
        } catch (Exception error) {
            throw new UpdateException("sha256", "无法计算 APK 摘要", error);
        }
        if (manifest.getMinSdkVersion() != null &&
                Build.VERSION.SDK_INT < manifest.getMinSdkVersion()) {
            throw new UpdateException("sdk", "当前系统版本低于更新要求");
        }

        PackageManager manager = context.getPackageManager();
        PackageInfo archive = getArchiveInfo(manager, apk.getAbsolutePath());
        if (archive == null || archive.packageName == null) {
            throw new UpdateException("apk", "无法解析下载的 APK");
        }
        if (!context.getPackageName().equals(archive.packageName) ||
                !context.getPackageName().equals(manifest.getPackageName())) {
            throw new UpdateException("package", "APK 包名与当前应用不一致");
        }
        int archiveVersion = versionCode(archive);
        if (archiveVersion != manifest.getVersionCode()) {
            throw new UpdateException("version", "APK versionCode 与清单不一致");
        }
        String archiveVersionName = archive.versionName == null ? "" : archive.versionName;
        if (!archiveVersionName.equals(manifest.getVersionName())) {
            throw new UpdateException("version", "APK versionName 与清单不一致");
        }
        if (archiveVersion <= installedVersionCode(manager)) {
            throw new UpdateException("version", "更新版本必须高于当前已安装版本");
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N &&
                archive.applicationInfo != null &&
                archive.applicationInfo.minSdkVersion > Build.VERSION.SDK_INT) {
            throw new UpdateException("sdk", "APK 最低系统版本高于当前设备");
        }
        verifySignerContinuity(manager, archive);
    }

    private PackageInfo getArchiveInfo(PackageManager manager, String path) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            return manager.getPackageArchiveInfo(
                    path, PackageManager.GET_SIGNING_CERTIFICATES);
        }
        return manager.getPackageArchiveInfo(path, PackageManager.GET_SIGNATURES);
    }

    private void verifySignerContinuity(PackageManager manager, PackageInfo archive)
            throws UpdateException {
        PackageInfo installed;
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                installed = manager.getPackageInfo(
                        context.getPackageName(),
                        PackageManager.GET_SIGNING_CERTIFICATES
                );
            } else {
                installed = manager.getPackageInfo(
                        context.getPackageName(),
                        PackageManager.GET_SIGNATURES
                );
            }
        } catch (Exception error) {
            throw new UpdateException("signature", "无法读取当前应用签名", error);
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            SigningInfo oldInfo = installed.signingInfo;
            SigningInfo newInfo = archive.signingInfo;
            if (oldInfo == null || newInfo == null) {
                throw new UpdateException("signature", "APK 缺少签名信息");
            }
            Set<String> oldSigners = digestSet(oldInfo.getApkContentsSigners());
            Set<String> newSigners = digestSet(newInfo.getApkContentsSigners());
            if (oldSigners.isEmpty() || newSigners.isEmpty()) {
                throw new UpdateException("signature", "APK 签名集合为空");
            }
            if (oldSigners.equals(newSigners)) return;
            Signature[] history = newInfo.getSigningCertificateHistory();
            Set<String> historySet = digestSet(history);
            if (history == null || history.length <= oldSigners.size() ||
                    !historySet.containsAll(oldSigners)) {
                throw new UpdateException("signature", "APK 签名与当前应用不连续");
            }
        } else {
            Set<String> oldSigners = digestSet(installed.signatures);
            Set<String> newSigners = digestSet(archive.signatures);
            if (oldSigners.isEmpty() || !oldSigners.equals(newSigners)) {
                throw new UpdateException("signature", "APK 签名与当前应用不一致");
            }
        }
    }

    private static Set<String> digestSet(Signature[] signatures) {
        Set<String> result = new HashSet<>();
        if (signatures == null) return result;
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            for (Signature signature : signatures) {
                if (signature == null || signature.toByteArray().length == 0) continue;
                result.add(hex(digest.digest(signature.toByteArray())));
            }
        } catch (Exception ignored) {}
        return result;
    }

    private static int versionCode(PackageInfo info) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            return (int) Math.min(Integer.MAX_VALUE, info.getLongVersionCode());
        }
        return info.versionCode;
    }

    private int installedVersionCode(PackageManager manager) throws UpdateException {
        try {
            PackageInfo info = manager.getPackageInfo(context.getPackageName(), 0);
            return versionCode(info);
        } catch (Exception error) {
            throw new UpdateException("version", "无法读取当前安装版本", error);
        }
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
