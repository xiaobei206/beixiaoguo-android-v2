package com.beixiaoguo.mobile.v2.cast

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

/** The last outbound play-handoff result, persisted locally for the Mine screen. */
data class PhoneHandoffResultV2(
    val deviceName: String,
    val episode: Int,
    val seriesId: String,
    val success: Boolean,
    val outcomeUnknown: Boolean,
    val message: String,
    val updatedAtMs: Long,
)

object PhoneHandoffResultRecordV2 {
    private const val PREFS_NAME = "beixiaoguo-v2-handoff-result"
    private const val KEY_RESULT = "last_play_result"

    private val lock = Any()
    private val mutableResult = MutableStateFlow<PhoneHandoffResultV2?>(null)
    private var observedPreferences: SharedPreferences? = null

    private val preferenceListener = SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
        if (key == KEY_RESULT) mutableResult.value = readResult(prefs)
    }

    /** Observe the current saved result and keep it updated while the app is alive. */
    fun observe(context: Context): StateFlow<PhoneHandoffResultV2?> {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        synchronized(lock) {
            if (observedPreferences !== prefs) {
                observedPreferences?.unregisterOnSharedPreferenceChangeListener(preferenceListener)
                observedPreferences = prefs
                mutableResult.value = readResult(prefs)
                prefs.registerOnSharedPreferenceChangeListener(preferenceListener)
            }
        }
        return mutableResult.asStateFlow()
    }

    fun record(
        context: Context,
        deviceName: String,
        episode: Int,
        seriesId: String,
        success: Boolean,
        outcomeUnknown: Boolean,
        message: String,
    ) {
        val safe = PhoneHandoffResultV2(
            deviceName = deviceName.trim().take(120).ifBlank { "未知设备" },
            episode = episode.coerceIn(1, 100_000),
            seriesId = seriesId.trim().take(256),
            success = success,
            outcomeUnknown = outcomeUnknown && !success,
            message = message.trim().take(240),
            updatedAtMs = System.currentTimeMillis(),
        )
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val json = JSONObject()
            .put("deviceName", safe.deviceName)
            .put("episode", safe.episode)
            .put("seriesId", safe.seriesId)
            .put("success", safe.success)
            .put("outcomeUnknown", safe.outcomeUnknown)
            .put("message", safe.message)
            .put("updatedAtMs", safe.updatedAtMs)
        synchronized(lock) {
            if (observedPreferences !== prefs) {
                observedPreferences?.unregisterOnSharedPreferenceChangeListener(preferenceListener)
                observedPreferences = prefs
                prefs.registerOnSharedPreferenceChangeListener(preferenceListener)
            }
            mutableResult.value = safe
        }
        prefs.edit().putString(KEY_RESULT, json.toString()).apply()
    }

    fun clear(context: Context) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        synchronized(lock) { mutableResult.value = null }
        prefs.edit().remove(KEY_RESULT).apply()
    }

    private fun readResult(prefs: SharedPreferences): PhoneHandoffResultV2? {
        val raw = prefs.getString(KEY_RESULT, null)?.takeIf { it.isNotBlank() } ?: return null
        return runCatching {
            val json = JSONObject(raw)
            PhoneHandoffResultV2(
                deviceName = json.optString("deviceName").take(120),
                episode = json.optInt("episode").coerceIn(1, 100_000),
                seriesId = json.optString("seriesId").take(256),
                success = json.optBoolean("success"),
                outcomeUnknown = json.optBoolean("outcomeUnknown"),
                message = json.optString("message").take(240),
                updatedAtMs = json.optLong("updatedAtMs").coerceAtLeast(0L),
            )
        }.getOrNull()
    }
}
