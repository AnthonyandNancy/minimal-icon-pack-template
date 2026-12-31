package com.template.iconpack.update;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

public final class UpdateSelector {
    public enum Status {
        UPDATE,
        UP_TO_DATE,
        CONFLICT,
        NONE
    }

    public static final class Result {
        private final Status status;
        private final List<UpdateCandidate> mirrors;
        private final String error;

        Result(Status status, List<UpdateCandidate> mirrors, String error) {
            this.status = status;
            this.mirrors = Collections.unmodifiableList(new ArrayList<>(mirrors));
            this.error = error == null ? "" : error;
        }

        public Status getStatus() { return status; }
        public List<UpdateCandidate> getMirrors() { return mirrors; }
        public UpdateCandidate getPrimary() {
            return mirrors.isEmpty() ? null : mirrors.get(0);
        }
        public String getError() { return error; }
    }

    private UpdateSelector() {}

    public static Result select(List<UpdateCandidate> candidates, int installedVersionCode) {
        if (candidates == null || candidates.isEmpty()) {
            return new Result(Status.NONE, Collections.emptyList(), "");
        }
        List<UpdateCandidate> sorted = new ArrayList<>(candidates);
        Collections.sort(sorted, new Comparator<UpdateCandidate>() {
            @Override
            public int compare(UpdateCandidate left, UpdateCandidate right) {
                return Integer.compare(
                        right.getManifest().getVersionCode(),
                        left.getManifest().getVersionCode()
                );
            }
        });
        int highest = sorted.get(0).getManifest().getVersionCode();
        if (highest <= installedVersionCode) {
            return new Result(Status.UP_TO_DATE, Collections.emptyList(), "");
        }
        List<UpdateCandidate> mirrors = new ArrayList<>();
        UpdateCandidate reference = null;
        for (UpdateCandidate candidate : sorted) {
            if (candidate.getManifest().getVersionCode() != highest) break;
            if (reference == null) {
                reference = candidate;
                mirrors.add(candidate);
                continue;
            }
            if (!sameArtifact(reference.getManifest(), candidate.getManifest())) {
                return new Result(
                        Status.CONFLICT,
                        Collections.emptyList(),
                        "双源同一版本存在不同摘要或清单声明"
                );
            }
            mirrors.add(candidate);
        }
        return new Result(Status.UPDATE, mirrors, "");
    }

    private static boolean sameArtifact(UpdateManifest left, UpdateManifest right) {
        return left.getSha256().equals(right.getSha256()) &&
                left.getSize() == right.getSize() &&
                left.getPackageName().equals(right.getPackageName()) &&
                left.getVersionName().equals(right.getVersionName()) &&
                left.getChangelog().equals(right.getChangelog());
    }
}
