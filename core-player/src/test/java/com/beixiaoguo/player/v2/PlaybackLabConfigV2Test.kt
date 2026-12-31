package com.beixiaoguo.player.v2

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackLabConfigV2Test {
    @Test
    fun cacheEngineIsPersistedAndStrictlyMutuallyExclusive() {
        val directRam = PlaybackLabConfig(
            cacheEngineId = CacheEngineMode.DIRECT_RAM.id,
            coreRangeCacheLimitMiB = 8,
            ramCacheEnabled = true,
            diskModeId = DiskCacheMode.ACTIVE.id,
        ).normalized()
        assertEquals(4, directRam.coreRangeCacheLimitMiB)
        assertEquals(256, directRam.coreNativeTotalCacheMiB)
        assertEquals(16, directRam.coreProxyMaxActiveStreams)
        assertTrue(directRam.ramCacheEnabled)
        assertEquals(CacheEngineMode.DIRECT_RAM.id, PlaybackLabConfig.fromJson(directRam.toJson()).cacheEngineId)

        val coreDirect = PlaybackLabConfig(
            cacheEngineId = CacheEngineMode.CORE_DIRECT.id,
            coreRangeCacheLimitMiB = 4,
            ramCacheEnabled = true,
            diskModeId = DiskCacheMode.ACTIVE.id,
            mediaPrefetchEnabled = true,
            homeColdStartCacheModeId = "metadata_and_starter",
        ).normalized()
        assertEquals(4, coreDirect.coreRangeCacheLimitMiB)
        assertEquals(false, coreDirect.ramCacheEnabled)
        assertEquals(DiskCacheMode.OFF.id, coreDirect.diskModeId)
        assertEquals(false, coreDirect.mediaPrefetchEnabled)
        assertEquals("metadata_only", coreDirect.homeColdStartCacheModeId)
        val restored = PlaybackLabConfig.fromJson(coreDirect.toJson())
        assertEquals(CacheEngineMode.CORE_DIRECT.id, restored.cacheEngineId)
        assertEquals(4, restored.coreRangeCacheLimitMiB)
        assertEquals(4L * 1024L * 1024L, directRam.effectiveCoreRangeCacheLimitBytes)
        assertEquals(4L * 1024L * 1024L, coreDirect.effectiveCoreRangeCacheLimitBytes)
        assertEquals(256L * 1024L * 1024L, directRam.effectiveCoreNativeTotalCacheBytes)
    }

    @Test
    fun flagshipPresetIsDirectRamDualRelayAndZeroDisk() {
        val flagship = PlaybackLabConfig.forPreset(PlaybackLabPreset.FLAGSHIP).normalized()
        assertEquals(CacheEngineMode.DIRECT_RAM, flagship.cacheEngine)
        assertEquals(6144, flagship.ramLimitMiB)
        assertEquals(4, flagship.coreRangeCacheLimitMiB)
        assertEquals(EpisodeTransitionMode.DUAL_RELAY.id, flagship.transitionModeId)
        assertEquals(20, flagship.mediaPrefetchDepth)
        assertTrue(flagship.mediaPrefetchEnabled)
        assertEquals(0, flagship.backCacheEpisodes)
        assertEquals(DiskCacheMode.OFF.id, flagship.diskModeId)
        assertEquals("metadata_and_starter", flagship.homeColdStartCacheModeId)
        assertEquals(128, flagship.homeColdStartStarterLimitMiB)
    }


    @Test
    fun coreDirectPresetsUseRequestedRangeAndGlobalCacheTiers() {
        val saver = PlaybackLabConfig.forCoreDirectPreset(PlaybackLabPreset.DEFAULT).normalized()
        val balanced = PlaybackLabConfig.forCoreDirectPreset(PlaybackLabPreset.OPTIMIZED).normalized()
        val flagship = PlaybackLabConfig.forCoreDirectPreset(PlaybackLabPreset.FLAGSHIP).normalized()

        assertEquals(16, saver.coreRangeCacheLimitMiB)
        assertEquals(128, saver.coreNativeTotalCacheMiB)
        assertEquals(16, saver.coreProxyMaxActiveStreams)
        assertEquals(16, balanced.coreRangeCacheLimitMiB)
        assertEquals(256, balanced.coreNativeTotalCacheMiB)
        assertEquals(64, flagship.coreRangeCacheLimitMiB)
        assertEquals(384, flagship.coreNativeTotalCacheMiB)
        assertEquals(64L * 1024L * 1024L, flagship.effectiveCoreRangeCacheLimitBytes)

        val manuallyTuned = PlaybackLabConfig(
            cacheEngineId = CacheEngineMode.CORE_DIRECT.id,
            coreRangeCacheLimitMiB = 64,
            coreNativeTotalCacheMiB = 1024,
        ).normalized()
        assertEquals(64, manuallyTuned.coreRangeCacheLimitMiB)
        assertEquals(1024, manuallyTuned.coreNativeTotalCacheMiB)
        assertEquals(1024L * 1024L * 1024L, manuallyTuned.effectiveCoreNativeTotalCacheBytes)
        val restoredManual = PlaybackLabConfig.fromJson(manuallyTuned.toJson())
        assertEquals(1024, restoredManual.coreNativeTotalCacheMiB)

        val restored = PlaybackLabConfig.fromJson(flagship.toJson())
        assertEquals(384, restored.coreNativeTotalCacheMiB)
        assertEquals(16, restored.coreProxyMaxActiveStreams)
    }

    @Test
    fun dualRelaySurvivesNormalizationAndJsonRoundTrip() {
        val config = PlaybackLabConfig(
            transitionModeId = EpisodeTransitionMode.DUAL_RELAY.id,
            relayLeadSeconds = 18,
            relayHandoffLeadMs = 180,
            relayPrerenderFirstFrame = true,
        ).normalized()

        val restored = PlaybackLabConfig.fromJson(config.toJson())

        assertEquals(EpisodeTransitionMode.DUAL_RELAY.id, restored.transitionModeId)
        assertEquals(18, restored.relayLeadSeconds)
        assertEquals(180, restored.relayHandoffLeadMs)
        assertTrue(restored.relayPrerenderFirstFrame)
    }

    @Test
    fun preferredQualityIsPersistedPerConfigAndBlankMeansAutomatic() {
        val wifi = PlaybackLabConfig(preferredVariantLabel = "1080p")
        val mobile = PlaybackLabConfig(preferredVariantLabel = "720p")
        val restoredWifi = PlaybackLabConfig.fromJson(wifi.toJson())
        val restoredMobile = PlaybackLabConfig.fromJson(mobile.toJson())
        val automatic = PlaybackLabConfig.fromJson(PlaybackLabConfig().toJson())

        assertEquals("1080p", restoredWifi.preferredVariantLabel)
        assertEquals("720p", restoredMobile.preferredVariantLabel)
        assertEquals("", automatic.preferredVariantLabel)
    }
    @Test
    fun crossSeasonQueueDefaultsOnAndPersists() {
        assertTrue(PlaybackLabConfig().queueCrossSeason)
        assertTrue(PlaybackLabConfig.fromJson(org.json.JSONObject("{}")).queueCrossSeason)

        // v1.0.12/v13 wrote false as an unexposed placeholder; migrate it to enabled.
        val legacyV13 = org.json.JSONObject()
            .put("schemaVersion", 13)
            .put("queueCrossSeason", false)
        assertTrue(PlaybackLabConfig.fromJson(legacyV13).queueCrossSeason)

        // v14 is the first version where false is a real user opt-out.
        val disabled = PlaybackLabConfig(queueCrossSeason = false)
        assertEquals(14, disabled.toJson().optInt("schemaVersion"))
        assertEquals(false, PlaybackLabConfig.fromJson(disabled.toJson()).queueCrossSeason)
    }

}
