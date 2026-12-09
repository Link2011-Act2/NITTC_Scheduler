package jp.linkserver.nittcsc.update

import jp.linkserver.goldy.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class GoldyUpdatePolicyTest {
    private fun apk(id: Long, tag: String, name: String = "nittcsc_test.apk") = GitHubAsset(
        id = id,
        name = name,
        downloadUrl = "https://github.com/Link2011-Act2/NITTC_Scheduler/releases/download/$tag/$name",
        size = 1024L,
        digest = null
    )
    private fun release(id: Long, tag: String, prerelease: Boolean = false, assets: List<GitHubAsset> = listOf(apk(id * 10, tag))) =
        GitHubRelease(id, tag, url="https://github.com/Link2011-Act2/NITTC_Scheduler/releases/tag/$tag", prerelease=prerelease, assets=assets)
    private fun select(releases: List<GitHubRelease>, installed: String="1.0.0-Release", options: RuntimeOptions=RuntimeOptions()) =
        ReleaseSelector.select(ReleaseCatalog(releases),InstalledVersion(installed,1),ApkUpdateProfile.policy,options)

    @Test fun unifiedPolicyExcludesAiRuntimeUsesInstalledTrackAndPaginatedFeed() {
        assertEquals(ChannelPolicy.InstalledTrack, ApkUpdateProfile.policy.channels)
        assertEquals(ReleaseFeed.ListReleases(), ApkUpdateProfile.policy.feed)
        assertSame(VersionPolicies.Common, ApkUpdateProfile.policy.versions)
        assertSame(ApkUpdateProfile.selection, ApkUpdateProfile.policy.apkSelection)

        val releases = listOf(
            release(1, "ai-runtime-999.0"),
            release(2, "v1.0.1-Beta2", prerelease = true),
            release(3, "v1.0.1-RC6", prerelease = true),
            release(4, "v1.0.1-Release", prerelease = false),
            release(5, "v2.0.0-IntDev", prerelease = true)
        )
        // Release build never receives IntDev/Beta/RC and excludes ai-runtime.
        val releaseOutcome = select(releases, installed = "1.0.0-Release") as CheckOutcome.Available
        assertEquals("v1.0.1-Release", releaseOutcome.update.release.tag)
        assertTrue(releaseOutcome.update.intermediateReleases.isEmpty())

        // Beta build promotes to RC and Release, never IntDev.
        val betaOutcome = select(releases.filterNot { it.tag == "v1.0.1-Release" }, installed = "1.0.1-Beta1") as CheckOutcome.Available
        assertEquals("v1.0.1-RC6", betaOutcome.update.release.tag)

        // IntDev receives newer IntDev while still excluding ai-runtime.
        val intDevOutcome = select(releases, installed = "1.0.0-IntDev") as CheckOutcome.Available
        assertEquals("v2.0.0-IntDev", intDevOutcome.update.release.tag)
        assertFalse(intDevOutcome.update.intermediateReleases.any { it.tag.startsWith("ai-runtime-", true) })

        assertEquals(CheckOutcome.UpToDate, select(listOf(release(1, "v1.0.0-Release"))))
    }

    @Test fun missingOrAmbiguousApkReturnsNoCompatibleApkInsteadOfUpToDate() {
        val noApk = release(1, "v2.0.0-Release", assets = emptyList())
        assertEquals(CheckOutcome.NoCompatibleApk(noApk, ApkSelectionFailure.NoApkAsset), select(listOf(noApk)))

        val disambiguated = release(2, "v2.0.0-Release", assets = listOf(
            apk(1, "v2.0.0-Release", "other.apk"),
            apk(2, "v2.0.0-Release", "nittcsc_v200release.apk")
        ))
        assertEquals("nittcsc_v200release.apk", ApkUpdateProfile.selection.select(disambiguated)?.name)

        val ambiguous = release(3, "v2.0.0-Release", assets = listOf(
            apk(1, "v2.0.0-Release", "nittcsc_a.apk"),
            apk(2, "v2.0.0-Release", "nittcsc_b.apk")
        ))
        assertEquals(CheckOutcome.NoCompatibleApk(ambiguous, ApkSelectionFailure.AmbiguousApkAssets), select(listOf(ambiguous)))
    }

    @Test fun developerComparisonOverrideDoesNotApplyToInstalledReleaseBuild() {
        val options=RuntimeOptions(developer=DeveloperOptions(
            ignoreVersionComparison=true,
            ignoreCheckInterval=true,
            currentVersionOverride="0.0.0-IntDev",
            ignoreIgnoredVersions=true
        ))
        assertEquals(CheckOutcome.UpToDate,select(listOf(release(1, "v1.0.0-Release")),options=options))
        assertTrue(select(listOf(release(1, "v1.0.0-Release")),"9.0.0-IntDev",options) is CheckOutcome.Available)
    }
    @Test fun singleLegacyIgnoreMergesIdempotentlyAndDoesNotOverwriteCacheOrRetry() = runBlocking {
        val initial=StoredUpdateState(ignoredTags=setOf("v2.0.0-beta2"),retryAtMillis=1234)
        val store=InMemoryUpdateStateStore(initial)
        repeat(3) { migrateIgnoredTag(store,"v1.2.0-Release") }
        assertEquals(setOf("v2.0.0-beta2","v1.2.0-release"),store.read().ignoredTags)
        assertEquals(initial.retryAtMillis,store.read().retryAtMillis)
        assertNull(store.read().cache)
        migrateIgnoredTag(store, " ")
        assertEquals(2,store.read().ignoredTags.size)
    }
    @Test fun executionIdentifiersCannotCollideWithAiModelTransfers() {
        assertNotEquals(1001,ApkUpdateProfile.NOTIFICATION_ID)
        assertNotEquals(2001,ApkUpdateProfile.NOTIFICATION_ID)
        assertFalse(ApkUpdateProfile.WORK_NAME.contains("model"))
        assertNotEquals("model_download_channel_default",ApkUpdateProfile.CHANNEL)
    }
}
