package com.beixiaoguo.domain.v2

import org.junit.Assert.assertEquals
import org.junit.Test

class CatalogMetadataV2Test {
    @Test
    fun parsesNewReleaseMetadataWithoutDroppingIt() {
        val page = CatalogPayloadParserV2.parseCatalogPage(
            """{"items":[{"id":"series-7","title":"New show","episode_count":12,"online":"online","publish_at":"20261227","heat":923}]}"""
        )
        val card = page.items.single()
        assertEquals("online", card.online)
        assertEquals("20261227", card.publishAt)
        assertEquals("923", card.heat)
    }
}
