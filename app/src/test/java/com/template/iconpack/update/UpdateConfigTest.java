package com.template.iconpack.update;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class UpdateConfigTest {
    @Test
    public void acceptsGithubAndGiteeSources() throws Exception {
        UpdateConfig config = UpdateConfig.fromJson(
                "{\"schemaVersion\":1,\"sources\":[" +
                        "{\"platform\":\"github\",\"owner\":\"owner\",\"repo\":\"releases\"}," +
                        "{\"platform\":\"gitee\",\"owner\":\"owner\",\"repo\":\"releases\"}]}"
        );

        assertTrue(config.hasSources());
        assertEquals(2, config.getSources().size());
        assertEquals("github", config.getSources().get(0).getPlatform());
    }

    @Test
    public void acceptsEmptyConfiguration() throws Exception {
        UpdateConfig config = UpdateConfig.fromJson(
                "{\"schemaVersion\":1,\"sources\":[]}"
        );
        assertFalse(config.hasSources());
    }

    @Test(expected = UpdateException.class)
    public void rejectsDuplicateJsonKeys() throws Exception {
        UpdateConfig.fromJson(
                "{\"schemaVersion\":1,\"schemaVersion\":1,\"sources\":[]}"
        );
    }

    @Test(expected = UpdateException.class)
    public void rejectsPathInOwner() throws Exception {
        UpdateConfig.fromJson(
                "{\"schemaVersion\":1,\"sources\":[" +
                        "{\"platform\":\"github\",\"owner\":\"../owner\",\"repo\":\"releases\"}]}"
        );
    }

    @Test(expected = UpdateException.class)
    public void rejectsTwoRepositoriesForOnePlatform() throws Exception {
        UpdateConfig.fromJson(
                "{\"schemaVersion\":1,\"sources\":[" +
                        "{\"platform\":\"github\",\"owner\":\"a\",\"repo\":\"one\"}," +
                        "{\"platform\":\"github\",\"owner\":\"a\",\"repo\":\"two\"}]}"
        );
    }
}
