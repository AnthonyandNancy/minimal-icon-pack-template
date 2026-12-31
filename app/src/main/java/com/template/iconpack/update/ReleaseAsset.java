package com.template.iconpack.update;

public final class ReleaseAsset {
    private final long id;
    private final String name;
    private final String downloadUrl;
    private final long size;
    private final String updatedAt;
    private final String digest;

    public ReleaseAsset(long id, String name, String downloadUrl, long size,
                        String updatedAt, String digest) {
        this.id = id;
        this.name = name;
        this.downloadUrl = downloadUrl;
        this.size = size;
        this.updatedAt = updatedAt == null ? "" : updatedAt;
        this.digest = digest == null ? "" : digest;
    }

    public long getId() { return id; }
    public String getName() { return name; }
    public String getDownloadUrl() { return downloadUrl; }
    public long getSize() { return size; }
    public String getUpdatedAt() { return updatedAt; }
    public String getDigest() { return digest; }
}
