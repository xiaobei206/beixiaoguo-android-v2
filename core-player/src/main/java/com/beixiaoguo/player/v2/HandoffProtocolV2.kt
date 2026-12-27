package com.beixiaoguo.player.v2

import java.io.ByteArrayOutputStream
import java.io.InputStream
import org.json.JSONObject

/** Small protocol primitives kept independent from Android so boundary cases can be unit-tested. */
internal object HandoffProtocolV2 {
    const val VERSION = 1
    const val MAX_LINE_BYTES = 8 * 1024
    const val MAX_POSITION_MS = 7L * 24L * 60L * 60L * 1000L

    fun readLineBounded(input: InputStream, maximumBytes: Int = MAX_LINE_BYTES): String? {
        require(maximumBytes in 1..MAX_LINE_BYTES)
        val buffer = ByteArrayOutputStream(minOf(512, maximumBytes))
        while (true) {
            val next = input.read()
            if (next < 0) return if (buffer.size() == 0) null else buffer.toByteArray().toString(Charsets.UTF_8).trimEnd('\r')
            if (next == '\n'.code) return buffer.toByteArray().toString(Charsets.UTF_8).trimEnd('\r')
            if (buffer.size() >= maximumBytes) throw IllegalArgumentException("Handoff request exceeds 8 KiB.")
            buffer.write(next)
        }
    }

    fun validatePlayRequest(
        protocol: Int,
        type: String,
        transferId: String,
        targetDeviceId: String,
        ownDeviceId: String,
        seriesId: String,
        episode: Int,
        positionMs: Long,
    ): String? {
        if (protocol != VERSION || transferId.isBlank() || transferId.length > 80) return "协议版本或编号无效"
        if (type != "play" || targetDeviceId.isBlank() || targetDeviceId != ownDeviceId) return "目标设备不匹配"
        if (seriesId.isBlank() || seriesId.length > 256 || episode !in 1..100_000 ||
            positionMs !in 0L..MAX_POSITION_MS
        ) return "剧集或进度参数无效"
        return null
    }

    fun acceptedPlaying(accepted: Boolean, state: String): Boolean = accepted && state == "playing"

    fun matchesPlayAckIdentity(response: JSONObject, transferId: String, expectedDeviceId: String): Boolean {
        val returnedTransferId = response.optString("transferId").ifBlank { response.optString("transfer_id") }
        val returnedDeviceId = response.optString("deviceId").ifBlank { response.optString("device_id") }
        return transferId.isNotBlank() && expectedDeviceId.isNotBlank() &&
            returnedTransferId == transferId && returnedDeviceId == expectedDeviceId
    }
}
