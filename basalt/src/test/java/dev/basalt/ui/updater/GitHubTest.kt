package dev.basalt.ui.updater

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GitHubTest {
    private fun asset(name: String, size: Long = 100, digest: String? = null) =
        ReleaseAsset(name, size, "https://example.invalid/$name", digest)

    @Test fun parsesVersions() {
        assertEquals(listOf(1, 2, 3), GitHub.parseVersion("v1.2.3"))
        assertEquals(listOf(1, 2, 3), GitHub.parseVersion("1.2.3+4"))
        assertEquals(listOf(2, 0, 0), GitHub.parseVersion("2"))
        assertNull(GitHub.parseVersion("latest"))
    }

    @Test fun comparesVersions() {
        assertTrue(GitHub.isNewer("v1.0.1", "1.0.0"))
        assertTrue(GitHub.isNewer("1.10.0", "1.9.9"))
        assertEquals(0, GitHub.compareVersions("v1.0.0", "1.0.0"))
        assertEquals(-1, GitHub.compareVersions("0.9.0", "1.0.0"))
        assertEquals(0, GitHub.compareVersions("junk", "1.0.0"))
    }

    @Test fun picksTheApkForThisAbi() {
        val assets = listOf(
            asset("nearchat-1.1.0-armeabi-v7a.apk"),
            asset("nearchat-1.1.0-arm64-v8a.apk"),
            asset("nearchat-1.1.0-x86_64.apk"),
            asset("nearchat-1.1.0-arm64-v8a.apk.sha256"),
        )
        assertEquals("nearchat-1.1.0-arm64-v8a.apk", GitHub.pickApk(assets, listOf("arm64-v8a", "armeabi-v7a"))?.name)
        assertEquals("nearchat-1.1.0-x86_64.apk", GitHub.pickApk(assets, listOf("x86_64"))?.name)
        assertNull(GitHub.pickApk(assets, listOf("mips")))
        assertEquals("app.apk", GitHub.pickApk(listOf(asset("app.apk")), listOf("mips"))?.name)
    }

    @Test fun evaluatesReleases() {
        val sha = "a".repeat(64)
        val release = Release("v1.1.0", "Notes", "https://x", listOf(asset("n-1.1.0-arm64-v8a.apk", 5000)))
        val r = GitHub.evaluate(release, "1.0.0", sidecar = "$sha  n-1.1.0-arm64-v8a.apk\n", abis = listOf("arm64-v8a"))
        assertTrue(r is CheckResult.Available)
        val u = (r as CheckResult.Available).update
        assertEquals("1.1.0", u.version)
        assertEquals(5000L, u.sizeBytes)
        assertEquals(sha, u.sha256)
        assertEquals(CheckResult.UpToDate, GitHub.evaluate(release, "1.1.0", abis = listOf("arm64-v8a")))
        assertEquals(CheckResult.UpToDate, GitHub.evaluate(release.copy(prerelease = true), "1.0.0"))
        assertEquals(CheckResult.Unavailable(Reason.NoApk), GitHub.evaluate(release, "1.0.0", abis = listOf("x86")))
    }

    @Test fun apiDigestWinsAndBadDigestsAreIgnored() {
        val sha = "b".repeat(64)
        val withDigest = Release("v2.0.0", "", "", listOf(asset("n-arm64-v8a.apk", digest = "sha256:$sha")))
        assertEquals(sha, (GitHub.evaluate(withDigest, "1.0.0", "c".repeat(64), listOf("arm64-v8a")) as CheckResult.Available).update.sha256)
        val bad = Release("v2.0.0", "", "", listOf(asset("n-arm64-v8a.apk")))
        assertNull((GitHub.evaluate(bad, "1.0.0", "not-a-hash", listOf("arm64-v8a")) as CheckResult.Available).update.sha256)
    }

    @Test fun parsesGitHubJson() {
        val json = """{"tag_name":"v1.2.0","body":"Hello","html_url":"https://github.com/x","draft":false,"prerelease":false,
            "assets":[{"name":"a-arm64-v8a.apk","size":42,"browser_download_url":"https://d/a","digest":null}]}"""
        val r = GitHub.parseRelease(json)
        assertNotNull(r)
        assertEquals("v1.2.0", r!!.tag)
        assertEquals(42L, r.assets.single().size)
        assertNull(r.assets.single().digest)
        assertNull(GitHub.parseRelease("{}"))
        assertNull(GitHub.parseRelease("not json"))
    }

    @Test fun formatsBytes() {
        assertEquals("0 B", GitHub.formatBytes(0))
        assertEquals("512 B", GitHub.formatBytes(512))
        assertEquals("2 KB", GitHub.formatBytes(2048))
        assertEquals("1.5 MB", GitHub.formatBytes(1024 * 1024 * 3 / 2))
    }
}
