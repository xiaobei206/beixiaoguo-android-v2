@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.beixiaoguo.mobile.v2.playback

import android.app.PendingIntent
import android.content.Intent
import android.os.Handler
import android.os.Looper
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.beixiaoguo.mobile.v2.BeixiaoguoMobileApp
import com.beixiaoguo.mobile.v2.MainActivity
import com.beixiaoguo.player.v2.MediaSessionBridgeV2
import com.beixiaoguo.player.v2.MediaSessionForwardingPlayerV2

/**
 * Media3 MediaSessionService for Beixiaoguo Android V2.
 * Keeps fullscreen playback alive when the screen turns off, exposes lock-screen/notification
 * controls, follows DualPlayerPool active-slot swaps during dual-core relay, and never exposes
 * loopback proxy capability URLs through MediaSession.
 */
class PlaybackServiceV2 : MediaSessionService() {
    private var session: MediaSession? = null
    private var bridge: MediaSessionBridgeV2? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private var pendingNavNotify: Runnable? = null

    override fun onCreate() {
        super.onCreate()
        val app = application as BeixiaoguoMobileApp
        val navProvider = { app.mediaNavigationDelegate }
        val initialWrapper = MediaSessionForwardingPlayerV2(app.playerPool.activeSlot.player, navProvider)
        val openActivity = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val createdSession = MediaSession.Builder(this, initialWrapper)
            .setSessionActivity(openActivity)
            .build()
        val createdBridge = MediaSessionBridgeV2(createdSession, initialWrapper, navProvider)
        session = createdSession
        bridge = createdBridge
        app.playerPool.onActivePlayerChanged = { nextPlayer ->
            pendingNavNotify?.let(mainHandler::removeCallbacks)
            pendingNavNotify = null
            createdBridge.rebindActivePlayer(nextPlayer)
        }
        app.onMediaNavigationStateChanged = {
            pendingNavNotify?.let(mainHandler::removeCallbacks)
            val task = Runnable {
                pendingNavNotify = null
                createdBridge.notifyNavigationChanged()
            }
            pendingNavNotify = task
            mainHandler.post(task)
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    /**
     * Product policy (aligned with V1 Kaixinguo):
     * - Locking / turning off the screen does NOT invoke onTaskRemoved(), so screen-off audio keeps playing.
     * - Swiping the app away from Recents explicitly stops playback and tears down the service.
     * If background playback after swiping from Recents is desired later, replace this body with:
     *   if (session?.player?.playWhenReady != true) stopSelf()
     */
    override fun onTaskRemoved(rootIntent: Intent?) {
        // The MediaSession wrapper intentionally ignores external controls when no fullscreen
        // delegate is active. Pause the real pool as a final safety net if Activity teardown
        // has already cleared that delegate.
        runCatching { (application as? BeixiaoguoMobileApp)?.playerPool?.pauseAll() }
        session?.player?.pause()
        stopSelf()
    }

    override fun onDestroy() {
        pendingNavNotify?.let(mainHandler::removeCallbacks)
        pendingNavNotify = null
        (application as? BeixiaoguoMobileApp)?.let { app ->
            app.playerPool.onActivePlayerChanged = null
            app.onMediaNavigationStateChanged = null
        }
        bridge = null
        session?.release()
        session = null
        super.onDestroy()
    }
}
