package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.media.AdaptiveImagePolicy
import com.example.data.media.AssetSlotKind
import com.example.data.media.DiskCacheCap
import com.example.data.media.ImageQualityMode
import com.example.data.remote.NovaHttpPool
import com.example.domain.PosterUrlUpgrader
import com.example.ui.design.NovaImagePipeline
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HomePosterPipelineRegressionTest {

    @Test
    fun `updateDiskCacheCap never shuts down shared NovaHttpPool dispatcher and keeps live vaultImageLoader`() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        NovaImagePipeline.install(ctx, DiskCacheCap.MB_300)
        val initialLoader = NovaImagePipeline.vaultImageLoader(ctx)
        val initialEpoch = NovaImagePipeline.loaderEpoch.value

        NovaImagePipeline.updateDiskCacheCap(ctx, DiskCacheCap.MB_500)
        NovaImagePipeline.updateDiskCacheCap(ctx, DiskCacheCap.MB_150)
        NovaImagePipeline.updateDiskCacheCap(ctx, DiskCacheCap.GB_1)

        val afterLoader = NovaImagePipeline.vaultImageLoader(ctx)
        assertSame(initialLoader, afterLoader)
        assertEquals(DiskCacheCap.GB_1.mb, NovaImagePipeline.currentConfiguredCapMb())
        assertTrue(NovaImagePipeline.loaderEpoch.value >= initialEpoch + 3L)
        assertFalse(
            "NovaHttpPool baseClient dispatcher must never be shut down by image cap changes",
            NovaHttpPool.baseClient.dispatcher.executorService.isShutdown
        )
        assertFalse(
            "NovaHttpPool baseClient dispatcher must never be terminated",
            NovaHttpPool.baseClient.dispatcher.executorService.isTerminated
        )
    }

    @Test
    fun `repeated install and updateDiskCacheCap keep a single DiskCache instance per directory`() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        NovaImagePipeline.install(ctx, DiskCacheCap.MB_300)
        val vaultDisk1 = NovaImagePipeline.currentVaultDiskCacheRef()
        val ephDisk1 = NovaImagePipeline.currentEphemeralDiskCacheRef()
        assertNotNull(vaultDisk1)
        assertNotNull(ephDisk1)

        // Calling install/updateDiskCacheCap with different caps must NOT open a second colliding DiskCache
        NovaImagePipeline.install(ctx, DiskCacheCap.MB_150)
        NovaImagePipeline.updateDiskCacheCap(ctx, DiskCacheCap.MB_500)
        NovaImagePipeline.updateDiskCacheCap(ctx, DiskCacheCap.MB_300)

        assertSame(
            "filesDir/vault_art/ must have exactly ONE active DiskCache instance",
            vaultDisk1,
            NovaImagePipeline.currentVaultDiskCacheRef()
        )
        assertSame(
            "cacheDir/nova_image_cache/ must have exactly ONE active DiskCache instance",
            ephDisk1,
            NovaImagePipeline.currentEphemeralDiskCacheRef()
        )
    }

    @Test
    fun `Home stacked and unstacked poster URL resolution produces valid HTTPS URLs across all 4 ImageQualityMode options`() {
        val sampleUrls = listOf(
            "https://s4.anilist.co/file/anilistcdn/media/anime/cover/large/bx101922-PEn1CTc93blC.png",
            "https://s4.anilist.co/file/anilistcdn/media/anime/cover/medium/bx101922-PEn1CTc93blC.png",
            "https://s4.anilist.co/file/anilistcdn/media/anime/cover/extraLarge/bx101922-PEn1CTc93blC.png",
            "https://image.tmdb.org/t/p/w500/wrFpXMNBRj2PBiN4Z5kix51XaIZ.jpg",
            "https://image.tmdb.org/t/p/w342/wrFpXMNBRj2PBiN4Z5kix51XaIZ.jpg",
            "https://image.tmdb.org/t/p/original/wrFpXMNBRj2PBiN4Z5kix51XaIZ.jpg"
        )
        val homeSlotWidths = listOf(180, 520, 1080) // Stack Drawer, Stacked/Unstacked cards, Crown Hero
        val validTmdbPosterTokens = setOf("w342", "w500", "w780", "original")
        val validAniListCoverTokens = setOf("/cover/large/", "/cover/medium/", "/cover/small/")

        for (mode in ImageQualityMode.entries) {
            val tier = AdaptiveImagePolicy.resolveTierPolicy(
                mode = mode,
                isEcoVault = false,
                isDataSaver = false,
                isHighRam = true,
                isMetered = false
            )
            for (raw in sampleUrls) {
                for (widthPx in homeSlotWidths) {
                    val resolved = PosterUrlUpgrader.resolveForTier(
                        url = raw,
                        tier = tier,
                        slotKind = AssetSlotKind.POSTER,
                        targetWidthPx = widthPx,
                        imageBaseUrl = "https://image.tmdb.org/t/p"
                    )
                    assertNotNull("Null URL for mode=$mode width=$widthPx raw=$raw", resolved)
                    assertTrue("Must remain HTTPS: $resolved", resolved!!.startsWith("https://"))
                    val afterScheme = resolved.removePrefix("https://")
                    assertFalse("Malformed double slash in URL: $resolved", afterScheme.contains("//"))
                    if (resolved.contains("anilistcdn/")) {
                        assertFalse("AniList URL must never rewrite to /cover/extraLarge/: $resolved", resolved.contains("/cover/extraLarge/"))
                        assertTrue(
                            "AniList cover must use valid CDN size token: $resolved",
                            validAniListCoverTokens.any { resolved.contains(it) }
                        )
                    }
                    if (resolved.contains("image.tmdb.org/t/p/")) {
                        val token = resolved.substringAfter("image.tmdb.org/t/p/").substringBefore("/")
                        assertTrue("Invalid TMDB poster token '$token' in $resolved", token in validTmdbPosterTokens)
                    }
                }
            }
        }
    }

    @Test
    fun `upgradeForWidth heals any stored AniList cover extraLarge URL back to valid cover large`() {
        val broken = "https://s4.anilist.co/file/anilistcdn/media/anime/cover/extraLarge/bx101922-PEn1CTc93blC.png"
        val fixed = PosterUrlUpgrader.upgradeForWidth(broken, targetWidthPx = 1080, preferExtraLarge = true)
        assertEquals(
            "https://s4.anilist.co/file/anilistcdn/media/anime/cover/large/bx101922-PEn1CTc93blC.png",
            fixed
        )
    }
}
