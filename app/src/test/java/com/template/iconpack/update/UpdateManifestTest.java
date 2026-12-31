package com.template.iconpack.update;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class UpdateManifestTest {
    private static final String SHA =
            "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";

    @Test
    public void acceptsOptionalDiagnosticFieldsWhenMissing() throws Exception {
        UpdateManifest manifest = UpdateManifest.fromJson(
                baseJson()
        );

        assertEquals(120, manifest.getVersionCode());
        assertNull(manifest.getMinSdkVersion());
        assertNull(manifest.getSignerSha256());
    }

    @Test
    public void acceptsOptionalFields() throws Exception {
        UpdateManifest manifest = UpdateManifest.fromJson(
                "{\"schemaVersion\":1,\"packageName\":\"com.example.iconpack\"," +
                        "\"versionCode\":120,\"versionName\":\"1.2.0\"," +
                        "\"fileName\":\"app-release.apk\",\"size\":123," +
                        "\"sha256\":\"" + SHA + "\",\"changelog\":\"更新\"," +
                        "\"minSdkVersion\":23,\"signerSha256\":\"" + SHA + "\"}"
        );

        assertEquals(Integer.valueOf(23), manifest.getMinSdkVersion());
        assertEquals(SHA, manifest.getSignerSha256());
    }

    @Test(expected = UpdateException.class)
    public void rejectsUnknownField() throws Exception {
        UpdateManifest.fromJson(
                baseJson().replace("}", ",\"downloadUrl\":\"https://example.test/a\"}")
        );
    }

    @Test(expected = UpdateException.class)
    public void rejectsUnsafeFileName() throws Exception {
        UpdateManifest.fromJson(
                baseJson().replace("app-release.apk", "../app-release.apk")
        );
    }

    @Test(expected = UpdateException.class)
    public void rejectsDuplicateKeys() throws Exception {
        UpdateManifest.fromJson(
                baseJson().replace(
                        "\"versionCode\":120",
                        "\"versionCode\":120,\"versionCode\":121"
                )
        );
    }

    private String baseJson() {
        return "{\"schemaVersion\":1,\"packageName\":\"com.example.iconpack\"," +
                "\"versionCode\":120,\"versionName\":\"1.2.0\"," +
                "\"fileName\":\"app-release.apk\",\"size\":123," +
                "\"sha256\":\"" + SHA + "\",\"changelog\":\"更新\"}";
    }
}
