package com.template.iconpack.update;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class ReleaseInfo {
    private final long id;
    private final String tagName;
    private final boolean draft;
    private final boolean prerelease;
    private final String publishedAt;
    private final String updatedAt;
    private final String body;
    private final List<ReleaseAsset> assets;

    public ReleaseInfo(long id, String tagName, boolean draft, boolean prerelease,
                       String publishedAt, String updatedAt, String body,
                       List<ReleaseAsset> assets) {
        this.id = id;
        this.tagName = tagName == null ? "" : tagName;
        this.draft = draft;
        this.prerelease = prerelease;
        this.publishedAt = publishedAt == null ? "" : publishedAt;
        this.updatedAt = updatedAt == null ? "" : updatedAt;
        this.body = body == null ? "" : body;
        this.assets = Collections.unmodifiableList(new ArrayList<>(assets));
    }

    public long getId() { return id; }
    public String getTagName() { return tagName; }
    public boolean isDraft() { return draft; }
    public boolean isPrerelease() { return prerelease; }
    public String getPublishedAt() { return publishedAt; }
    public String getUpdatedAt() { return updatedAt; }
    public String getBody() { return body; }
    public List<ReleaseAsset> getAssets() { return assets; }
}
