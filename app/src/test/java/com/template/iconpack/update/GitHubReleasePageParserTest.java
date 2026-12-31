package com.template.iconpack.update;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.List;

public class GitHubReleasePageParserTest {
    @Test
    public void parsesReleasesPrereleaseAndNextPage() {
        String html = "<section id=\"release-v46\" data-release-anchor=\"release-v46\">" +
                "<span class=\"Label Label--success\">Latest</span>" +
                "<a href=\"/owner/repo/releases/tag/v46\">v46</a>" +
                "</section>" +
                "<section id=\"release-v47-beta\" data-release-anchor=\"release-v47-beta\">" +
                "<span class=\"Label Label--warning Label--large\">Pre-release</span>" +
                "<a href=\"/owner/repo/releases/tag/v47-beta\">v47-beta</a>" +
                "</section>" +
                "<a rel=\"next\" href=\"/owner/repo/releases?page=2\">Next</a>";

        GitHubUpdateSource.Page page = GitHubUpdateSource.parsePage(
                html,
                new UpdateSourceConfig("github", "owner", "repo"),
                "https://github.com/owner/repo/releases?page=1"
        );

        assertEquals(2, page.releases.size());
        ReleaseInfo stable = page.releases.get(0);
        ReleaseInfo prerelease = page.releases.get(1);
        assertEquals("v46", stable.getTagName());
        assertFalse(stable.isPrerelease());
        assertEquals("v47-beta", prerelease.getTagName());
        assertTrue(prerelease.isPrerelease());
        assertEquals(
                "https://github.com/owner/repo/releases/download/v46/app-release.apk",
                stable.getAssets().get(0).getDownloadUrl()
        );
        assertEquals(
                "https://github.com/owner/repo/releases/download/v46/update.json",
                stable.getAssets().get(1).getDownloadUrl()
        );
        assertEquals(
                "https://github.com/owner/repo/releases?page=2",
                page.nextUrl
        );
    }

    @Test
    public void returnsNullWhenNoNextPageExists() {
        String html = "<section id=\"release-v46\">" +
                "<a href=\"/owner/repo/releases/tag/v46\">v46</a>" +
                "</section>";

        GitHubUpdateSource.Page page = GitHubUpdateSource.parsePage(
                html,
                new UpdateSourceConfig("github", "owner", "repo"),
                "https://github.com/owner/repo/releases?page=1"
        );

        List<ReleaseInfo> releases = page.releases;
        assertEquals(1, releases.size());
        assertNull(page.nextUrl);
    }
}
