package com.template.iconpack.update;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.Arrays;

public class UpdateSelectorTest {
    private static final String A = new String(new char[64]).replace('\0', 'a');
    private static final String B = new String(new char[64]).replace('\0', 'b');

    @Test
    public void selectsHighestVersionRegardlessOfInputOrder() throws Exception {
        UpdateSelector.Result result = UpdateSelector.select(
                Arrays.asList(candidate("github", 120, A), candidate("gitee", 130, A)),
                110
        );
        assertEquals(UpdateSelector.Status.UPDATE, result.getStatus());
        assertEquals(130, result.getPrimary().getManifest().getVersionCode());
    }

    @Test
    public void sameVersionSameDigestIsMirror() throws Exception {
        UpdateSelector.Result result = UpdateSelector.select(
                Arrays.asList(candidate("github", 120, A), candidate("gitee", 120, A)),
                110
        );
        assertEquals(UpdateSelector.Status.UPDATE, result.getStatus());
        assertEquals(2, result.getMirrors().size());
    }

    @Test
    public void sameVersionDifferentDigestIsRejected() throws Exception {
        UpdateSelector.Result result = UpdateSelector.select(
                Arrays.asList(candidate("github", 120, A), candidate("gitee", 120, B)),
                110
        );
        assertEquals(UpdateSelector.Status.CONFLICT, result.getStatus());
    }

    @Test
    public void equalOrLowerVersionDoesNotDowngrade() throws Exception {
        UpdateSelector.Result result = UpdateSelector.select(
                Arrays.asList(candidate("github", 120, A)),
                120
        );
        assertEquals(UpdateSelector.Status.UP_TO_DATE, result.getStatus());
    }

    private UpdateCandidate candidate(String platform, int version, String sha) throws Exception {
        UpdateSourceConfig source = new UpdateSourceConfig(platform, "owner", "repo");
        UpdateManifest manifest = UpdateManifest.fromJson(
                "{\"schemaVersion\":1,\"packageName\":\"com.example.iconpack\"," +
                        "\"versionCode\":" + version + ",\"versionName\":\"" + version + "\"," +
                        "\"fileName\":\"app-release.apk\",\"size\":100," +
                        "\"sha256\":\"" + sha + "\",\"changelog\":\"更新\"}"
        );
        ReleaseAsset apk = new ReleaseAsset(1, "app-release.apk",
                "https://example.test/apk", 100, "", "");
        ReleaseAsset update = new ReleaseAsset(2, "update.json",
                "https://example.test/update", 100, "", "");
        return new UpdateCandidate(
                source,
                new ReleaseInfo(1, "v" + version, false, false, "", "", "", Arrays.asList(apk, update)),
                manifest,
                update,
                apk
        );
    }
}
