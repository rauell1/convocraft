package com.convocraft.app.updater

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GitHubReleaseUpdaterTest {

    @Test
    fun normalizeVersion_stripsLeadingVAndWhitespace() {
        assertEquals("1.0.0", GitHubReleaseUpdater.normalizeVersion("v1.0.0"))
        assertEquals("1.2.3", GitHubReleaseUpdater.normalizeVersion(" V1.2.3 "))
        assertEquals("2.0.0-beta.1", GitHubReleaseUpdater.normalizeVersion("v2.0.0-beta.1"))
    }

    @Test
    fun compareSemVer_ordersVersionsCorrectly() {
        assertTrue(GitHubReleaseUpdater.compareSemVer("1.0.1", "1.0.0") > 0)
        assertTrue(GitHubReleaseUpdater.compareSemVer("1.1.0", "1.0.9") > 0)
        assertTrue(GitHubReleaseUpdater.compareSemVer("2.0.0", "1.9.9") > 0)
        assertEquals(0, GitHubReleaseUpdater.compareSemVer("v1.0.0", "1.0.0"))
        assertTrue(GitHubReleaseUpdater.compareSemVer("1.0.0", "1.0.0-debug") > 0)
        assertTrue(GitHubReleaseUpdater.compareSemVer("1.0.0", "1.0.0-beta.1") > 0)
        assertTrue(GitHubReleaseUpdater.compareSemVer("1.0.0", "1.0.1") < 0)
    }
}
