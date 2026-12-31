package com.template.iconpack.update;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

public final class UpdateManifest {
    public static final String FILE_NAME = "app-release.apk";
    private static final int MAX_VERSION_CODE = Integer.MAX_VALUE;
    private static final String SHA256 = "^[a-f0-9]{64}$";

    private final String packageName;
    private final int versionCode;
    private final String versionName;
    private final String fileName;
    private final long size;
    private final String sha256;
    private final String changelog;
    private final Integer minSdkVersion;
    private final String signerSha256;

    private UpdateManifest(
            String packageName,
            int versionCode,
            String versionName,
            String fileName,
            long size,
            String sha256,
            String changelog,
            Integer minSdkVersion,
            String signerSha256
    ) {
        this.packageName = packageName;
        this.versionCode = versionCode;
        this.versionName = versionName;
        this.fileName = fileName;
        this.size = size;
        this.sha256 = sha256;
        this.changelog = changelog;
        this.minSdkVersion = minSdkVersion;
        this.signerSha256 = signerSha256;
    }

    public static UpdateManifest fromJson(String json) throws UpdateException {
        try {
            Object root = StrictJson.parse(json);
            if (!(root instanceof Map)) {
                throw new UpdateException("manifest", "版本清单必须是对象");
            }
            @SuppressWarnings("unchecked")
            Map<String, Object> object = (Map<String, Object>) root;
            requireKeys(object, setOf(
                    "schemaVersion", "packageName", "versionCode", "versionName",
                    "fileName", "size", "sha256", "changelog",
                    "minSdkVersion", "signerSha256"
            ));
            int schemaVersion = integer(object.get("schemaVersion"), "schemaVersion");
            if (schemaVersion != 1) {
                throw new UpdateException("schema", "不支持的版本清单 schema");
            }

            String packageName = string(object.get("packageName"), "packageName").trim();
            if (!packageName.matches("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+$")) {
                throw new UpdateException("manifest", "packageName 无效");
            }
            int versionCode = integer(object.get("versionCode"), "versionCode");
            if (versionCode <= 0) throw new UpdateException("manifest", "versionCode 无效");
            String versionName = string(object.get("versionName"), "versionName");
            if (versionName.isEmpty()) throw new UpdateException("manifest", "versionName 为空");
            String fileName = string(object.get("fileName"), "fileName");
            if (!FILE_NAME.equals(fileName)) {
                throw new UpdateException("manifest", "fileName 不符合协议");
            }
            long size = longInteger(object.get("size"), "size");
            if (size <= 0) throw new UpdateException("manifest", "size 无效");
            String sha256 = string(object.get("sha256"), "sha256");
            if (!sha256.matches(SHA256)) {
                throw new UpdateException("manifest", "sha256 无效");
            }
            String changelog = string(object.get("changelog"), "changelog");

            Integer minSdkVersion = null;
            if (object.containsKey("minSdkVersion")) {
                minSdkVersion = integer(object.get("minSdkVersion"), "minSdkVersion");
                if (minSdkVersion <= 0) {
                    throw new UpdateException("manifest", "minSdkVersion 无效");
                }
            }
            String signerSha256 = null;
            if (object.containsKey("signerSha256")) {
                signerSha256 = string(object.get("signerSha256"), "signerSha256");
                if (!signerSha256.matches(SHA256)) {
                    throw new UpdateException("manifest", "signerSha256 无效");
                }
            }
            return new UpdateManifest(
                    packageName, versionCode, versionName, fileName, size, sha256,
                    changelog, minSdkVersion, signerSha256
            );
        } catch (UpdateException error) {
            throw error;
        } catch (RuntimeException error) {
            throw new UpdateException("manifest", "版本清单无效", error);
        }
    }

    private static void requireKeys(Map<String, Object> object, Set<String> allowed)
            throws UpdateException {
        for (String key : object.keySet()) {
            if (!allowed.contains(key)) {
                throw new UpdateException("manifest", "版本清单包含未知字段: " + key);
            }
        }
    }

    private static String string(Object value, String field) throws UpdateException {
        if (!(value instanceof String)) {
            throw new UpdateException("manifest", field + " 必须是字符串");
        }
        return (String) value;
    }

    private static int integer(Object value, String field) throws UpdateException {
        long result = longInteger(value, field);
        if (result < Integer.MIN_VALUE || result > MAX_VERSION_CODE) {
            throw new UpdateException("manifest", field + " 超出整数范围");
        }
        return (int) result;
    }

    private static long longInteger(Object value, String field) throws UpdateException {
        if (!(value instanceof BigDecimal)) {
            throw new UpdateException("manifest", field + " 必须是整数");
        }
        try {
            return ((BigDecimal) value).longValueExact();
        } catch (ArithmeticException error) {
            throw new UpdateException("manifest", field + " 超出整数范围", error);
        }
    }

    private static Set<String> setOf(String... values) {
        Set<String> result = new HashSet<>();
        Collections.addAll(result, values);
        return result;
    }

    public String getPackageName() { return packageName; }
    public int getVersionCode() { return versionCode; }
    public String getVersionName() { return versionName; }
    public String getFileName() { return fileName; }
    public long getSize() { return size; }
    public String getSha256() { return sha256; }
    public String getChangelog() { return changelog; }
    public Integer getMinSdkVersion() { return minSdkVersion; }
    public String getSignerSha256() { return signerSha256; }
}
