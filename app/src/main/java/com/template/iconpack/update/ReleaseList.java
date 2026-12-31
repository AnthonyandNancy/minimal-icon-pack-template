package com.template.iconpack.update;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class ReleaseList {
    private final List<ReleaseInfo> releases;
    private final boolean complete;

    public ReleaseList(List<ReleaseInfo> releases, boolean complete) {
        this.releases = Collections.unmodifiableList(new ArrayList<>(releases));
        this.complete = complete;
    }

    public List<ReleaseInfo> getReleases() { return releases; }
    public boolean isComplete() { return complete; }
}
