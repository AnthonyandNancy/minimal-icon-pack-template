package com.template.iconpack.update;

import java.math.BigDecimal;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

public final class GiteeUpdateSource implements UpdateSource {
    private static final String API = "https://gitee.com/api/v5";
    private final UpdateHttpClient http;

    public GiteeUpdateSource(UpdateHttpClient http) {
        this.http = http;
    }

    @Override
    public String platform() {
        return "gitee";
    }

    @Override
    public ReleaseList listStableReleases(UpdateSourceConfig config) throws UpdateException {
        List<ReleaseInfo> releases = new ArrayList<>();
        String base = API + "/repos/" + encode(config.getOwner()) + "/" +
                encode(config.getRepo());
        for (int page = 1; page <= 10; page++) {
            UpdateHttpClient.Response response = http.get(
                    base + "/releases?per_page=100&page=" + page,
                    Collections.singletonMap("Accept", "application/json"),
                    2 * 1024 * 1024
            );
            if (response.getStatus() != 200) {
                throw new UpdateException("gitee", "Gitee Release 查询失败: " + response.getStatus());
            }
            List<Object> items = array(StrictJson.parse(response.getBodyText()));
            if (items.isEmpty()) return new ReleaseList(releases, true);
            for (Object item : items) {
                ReleaseInfo release = parseRelease(object(item));
                if (release.getAssets().isEmpty()) {
                    release = withAttachments(base, release);
                }
                releases.add(release);
            }
            if (items.size() < 100) return new ReleaseList(releases, true);
        }
        return new ReleaseList(releases, false);
    }

    private ReleaseInfo withAttachments(String base, ReleaseInfo release) {
        try {
            UpdateHttpClient.Response response = http.get(
                    base + "/releases/" + release.getId() + "/attach_files",
                    Collections.singletonMap("Accept", "application/json"),
                    1024 * 1024
            );
            if (response.getStatus() != 200) return release;
            List<ReleaseAsset> assets = new ArrayList<>();
            for (Object value : array(StrictJson.parse(response.getBodyText()))) {
                Map<String, Object> asset = object(value);
                assets.add(new ReleaseAsset(
                        number(asset.get("id")),
                        string(asset.get("name")),
                        firstString(asset, "browser_download_url", "download_url", "url"),
                        number(asset.get("size")),
                        firstString(asset, "updated_at", "created_at"),
                        ""
                ));
            }
            return new ReleaseInfo(
                    release.getId(), release.getTagName(), release.isDraft(),
                    release.isPrerelease(), release.getPublishedAt(),
                    release.getUpdatedAt(), release.getBody(), assets
            );
        } catch (Exception ignored) {
            return release;
        }
    }

    @Override
    public byte[] downloadSmallAsset(ReleaseAsset asset, int maxBytes) throws UpdateException {
        UpdateHttpClient.Response response = http.get(
                asset.getDownloadUrl(),
                Collections.emptyMap(),
                maxBytes
        );
        if (response.getStatus() != 200) {
            throw new UpdateException("asset", "Gitee 附件下载失败: " + response.getStatus());
        }
        return response.getBody();
    }

    @Override
    public boolean assetExists(ReleaseAsset asset) throws UpdateException {
        return asset != null && asset.getDownloadUrl() != null &&
                !asset.getDownloadUrl().isEmpty();
    }

    private ReleaseInfo parseRelease(Map<String, Object> item) {
        List<ReleaseAsset> assets = new ArrayList<>();
        Object embedded = item.get("assets");
        if (embedded instanceof List) {
            for (Object value : (List<?>) embedded) {
                Map<String, Object> asset = object(value);
                assets.add(new ReleaseAsset(
                        number(asset.get("id")),
                        string(asset.get("name")),
                        firstString(asset, "browser_download_url", "download_url", "url"),
                        number(asset.get("size")),
                        firstString(asset, "updated_at", "created_at"),
                        ""
                ));
            }
        }
        return new ReleaseInfo(
                number(item.get("id")),
                firstString(item, "tag_name", "tag"),
                false,
                bool(item.get("prerelease")),
                firstString(item, "published_at", "created_at"),
                firstString(item, "updated_at", "created_at"),
                string(item.get("body")),
                assets
        );
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> object(Object value) {
        return value instanceof Map ? (Map<String, Object>) value : Collections.emptyMap();
    }

    @SuppressWarnings("unchecked")
    private static List<Object> array(Object value) {
        return value instanceof List ? (List<Object>) value : Collections.emptyList();
    }

    private static String string(Object value) {
        return value instanceof String ? (String) value : "";
    }

    private static String firstString(Map<String, Object> object, String... keys) {
        for (String key : keys) {
            String value = string(object.get(key));
            if (!value.isEmpty()) return value;
        }
        return "";
    }

    private static long number(Object value) {
        if (!(value instanceof BigDecimal)) return 0;
        try { return ((BigDecimal) value).longValueExact(); }
        catch (ArithmeticException ignored) { return 0; }
    }

    private static boolean bool(Object value) {
        return value instanceof Boolean && (Boolean) value;
    }

    private static String encode(String value) {
        try {
            return URLEncoder.encode(value, "UTF-8");
        } catch (java.io.UnsupportedEncodingException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
