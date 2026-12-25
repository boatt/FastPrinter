package com.zoro.mobileprinter.core.peer

import android.content.Context
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** 局域网内识别本机的稳定身份与友好名称（同一 Wi-Fi 下两台快印互相发现）。 */
@Singleton
class PeerIdentity @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    private val prefs = context.getSharedPreferences("kuaiyin_peer_settings", Context.MODE_PRIVATE)

    val deviceId: String by lazy {
        val saved = prefs.getString(KEY_ID, null)
        if (!saved.isNullOrBlank()) {
            saved
        } else {
            val generated = UUID.randomUUID().toString().replace("-", "").take(16)
            prefs.edit().putString(KEY_ID, generated).apply()
            generated
        }
    }

    val displayName: String by lazy {
        val saved = prefs.getString(KEY_NAME, null)
        if (!saved.isNullOrBlank()) {
            saved
        } else {
            val model = Build.MODEL.ifBlank { "快印手机" }
            val suffix = deviceId.takeLast(4).uppercase(Locale.ROOT)
            "$model $suffix".also { prefs.edit().putString(KEY_NAME, it).apply() }
        }
    }

    companion object {
        private const val KEY_ID = "peer_device_id"
        private const val KEY_NAME = "peer_display_name"
    }
}
