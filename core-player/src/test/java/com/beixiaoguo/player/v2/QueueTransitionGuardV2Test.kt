package com.beixiaoguo.player.v2

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QueueTransitionGuardV2Test {
    @Test
    fun acceptsQueuedTransitionOnlyWhenTheActivePlayerOwnsThatItem() {
        assertTrue(QueueTransitionGuardV2.shouldAdopt("queued-ep:2", "queued-ep:2"))
        assertFalse(QueueTransitionGuardV2.shouldAdopt("episode-1", "queued-ep:2"))
        assertFalse(QueueTransitionGuardV2.shouldAdopt(null, "queued-ep:2"))
        assertFalse(QueueTransitionGuardV2.shouldAdopt("queued-ep:2", null))
    }
}
