package com.template.iconpack.update;

import java.net.MalformedURLException;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class GitHubUpdateSource implements UpdateSource {
    private static final String WEB = "https://github.com";
    private static final int MAX_PAGES = 20;
    private static final int PAGE_MAX_BYTES = 4 * 1024 * 1024;
    private static final Pattern SECTION_START = Pattern.compile(
            "(?is)<section[^>]*\\s+id=\"release-[^\"]+\"[^>]*>"
    );
    private static final Pattern TAG_LINK = Pattern.compile(
            "(?is)href=\"[^\"]*/releases/tag/([^\"?#]+)\""
    );
    private static final Pattern PRE_RELEASE_LABEL = Pattern.compile(
            "(?is)<span[^>]*\\bLabel--warning\\b[^>]*>\\s*Pre-release\\s*</span>"
    );
    private static final Pattern ANCHOR = Pattern.compile("(?is)<a\\b[^>]*>");
    private static final Pattern HREF = Pattern.compile("(?is)\\bhref=\"([^\"]+)\"");
    private static final Pattern REL_NEXT = Pattern.compile("(?is)\\brel=\"next\"");

    private final UpdateHttpClient http;

    public GitHubUpdateSource(UpdateHttpClient http) {
        this.http = http;
    }

    @Override
    public String platform() {
        return "github";
    }

    @Override
    public ReleaseList listStableReleases(UpdateSourceConfig config) throws UpdateException {
        List<ReleaseInfo> releases = new ArrayList<>();
        Set<String> seenTags = new HashSet<>();
        Set<String> visitedUrls = new HashSet<>();
        String url = WEB + "/" + encode(config.getOwner()) + "/" +
                encode(config.getRepo()) + "/releases?page=1";

        for (int page = 0; page < MAX_PAGES && url != null && visitedUrls.add(url); page++) {
            UpdateHttpClient.Response response = http.get(
                    url,
                    Collections.singletonMap("Accept", "text/html"),
                    PAGE_MAX_BYTES
            );
            if (response.getStatus() == 403 || response.getStatus() == 429) {
                throw new UpdateException(
                        "github",
                        "GitHub 发布页访问受限（HTTP " + response.getStatus() + "），请稍后重试"
                );
            }
            if (response.getStatus() == 404) {
                throw new UpdateException("github", "GitHub 发行仓库不存在或不是公开仓库");
            }
            if (response.getStatus() != 200) {
                throw new UpdateException(
                        "github",
                        "GitHub Release 页面查询失败: " + response.getStatus()
                );
            }
            Page parsed = parsePage(response.getBodyText(), config, url);
            for (ReleaseInfo release : parsed.releases) {
                if (seenTags.add(release.getTagName())) releases.add(release);
            }
            url = parsed.nextUrl;
            if (url == null) return new ReleaseList(releases, true);
        }
        return new ReleaseList(releases, false);
    }

    @Override
    public byte[] downloadSmallAsset(ReleaseAsset asset, int maxBytes) throws UpdateException {
        UpdateHttpClient.Response response = http.get(
                asset.getDownloadUrl(),
                Collections.singletonMap("Accept", "application/octet-stream"),
                maxBytes
        );
        if (response.getStatus() == 403 || response.getStatus() == 429) {
            throw new UpdateException(
                    "github",
                    "GitHub 附件下载受限（HTTP " + response.getStatus() + "），请稍后重试"
            );
        }
        if (response.getStatus() != 200) {
            throw new UpdateException("asset", "GitHub 附件下载失败: " + response.getStatus());
        }
        return response.getBody();
    }

    @Override
    public boolean assetExists(ReleaseAsset asset) throws UpdateException {
        if (asset == null || asset.getDownloadUrl() == null ||
                asset.getDownloadUrl().isEmpty()) {
            return false;
        }
        UpdateHttpClient.Response response = http.head(
                asset.getDownloadUrl(),
                Collections.singletonMap("Accept", "application/octet-stream")
        );
        if (response.getStatus() >= 200 && response.getStatus() < 300) return true;
        if (response.getStatus() == 403 || response.getStatus() == 429) {
            throw new UpdateException(
                    "github",
                    "GitHub 附件访问受限（HTTP " + response.getStatus() + "），请稍后重试"
            );
        }
        return false;
    }

    static Page parsePage(String html, UpdateSourceConfig config, String pageUrl) {
        List<ReleaseInfo> releases = new ArrayList<>();
        List<Integer> starts = new ArrayList<>();
        Matcher sections = SECTION_START.matcher(html);
        while (sections.find()) starts.add(sections.start());

        for (int index = 0; index < starts.size(); index++) {
            int end = index + 1 < starts.size() ? starts.get(index + 1) : html.length();
            String block = html.substring(starts.get(index), end);
            Matcher tagMatcher = TAG_LINK.matcher(block);
            if (!tagMatcher.find()) continue;
            String tag = htmlUnescape(tagMatcher.group(1));
            if (tag.isEmpty()) continue;
            boolean prerelease = PRE_RELEASE_LABEL.matcher(block).find();
            releases.add(new ReleaseInfo(
                    0,
                    tag,
                    false,
                    prerelease,
                    "",
                    "",
                    "",
                    assetsFor(config, tag)
            ));
        }
        return new Page(releases, parseNextUrl(html, pageUrl));
    }

    private static String parseNextUrl(String html, String pageUrl) {
        Matcher anchors = ANCHOR.matcher(html);
        while (anchors.find()) {
            String anchor = anchors.group();
            if (!REL_NEXT.matcher(anchor).find()) continue;
            Matcher href = HREF.matcher(anchor);
            if (!href.find()) continue;
            String value = htmlUnescape(href.group(1));
            try {
                return new URL(new URL(pageUrl), value).toString();
            } catch (MalformedURLException ignored) {
                return null;
            }
        }
        return null;
    }

    private static List<ReleaseAsset> assetsFor(UpdateSourceConfig config, String tag) {
        String base = WEB + "/" + encode(config.getOwner()) + "/" +
                encode(config.getRepo()) + "/releases/download/" + encode(tag) + "/";
        return Arrays.asList(
                new ReleaseAsset(
                        0,
                        UpdateManifest.FILE_NAME,
                        base + UpdateManifest.FILE_NAME,
                        0,
                        "",
                        ""
                ),
                new ReleaseAsset(0, "update.json", base + "update.json", 0, "", "")
        );
    }

    private static String htmlUnescape(String value) {
        return value
                .replace("&amp;", "&")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace("&lt;", "<")
                .replace("&gt;", ">");
    }

    private static String encode(String value) {
        try {
            return URLEncoder.encode(value, "UTF-8");
        } catch (java.io.UnsupportedEncodingException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    static final class Page {
        final List<ReleaseInfo> releases;
        final String nextUrl;

        Page(List<ReleaseInfo> releases, String nextUrl) {
            this.releases = Collections.unmodifiableList(new ArrayList<>(releases));
            this.nextUrl = nextUrl;
        }
    }
}
