package com.template.iconpack.update;

import java.util.Objects;
import java.util.regex.Pattern;

public final class UpdateSourceConfig {
    private static final Pattern SEGMENT =
            Pattern.compile("^[A-Za-z0-9][A-Za-z0-9._-]{0,99}$");

    private final String platform;
    private final String owner;
    private final String repo;

    public UpdateSourceConfig(String platform, String owner, String repo) {
        this.platform = platform;
        this.owner = owner;
        this.repo = repo;
    }

    public String getPlatform() {
        return platform;
    }

    public String getOwner() {
        return owner;
    }

    public String getRepo() {
        return repo;
    }

    public boolean isValid() {
        return ("github".equals(platform) || "gitee".equals(platform)) &&
                SEGMENT.matcher(owner == null ? "" : owner).matches() &&
                SEGMENT.matcher(repo == null ? "" : repo).matches();
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof UpdateSourceConfig)) return false;
        UpdateSourceConfig that = (UpdateSourceConfig) other;
        return Objects.equals(platform, that.platform) &&
                Objects.equals(owner, that.owner) &&
                Objects.equals(repo, that.repo);
    }

    @Override
    public int hashCode() {
        return Objects.hash(platform, owner, repo);
    }
}
