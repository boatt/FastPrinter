package com.zoro.mobileprinter.core.settings

import android.content.Context
import com.zoro.mobileprinter.core.i18n.AppLanguage
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** 打印偏好持久化：颜色、份数、网页打印与手机互传开关在重启 App / 手机后保持不变。 */
@Singleton
class PrintSettings @Inject constructor(
    @ApplicationContext context: Context,
) {

    // 注意：Application.attachBaseContext 阶段 applicationContext 尚未就绪，
    // 必须直接用传入的 Context 访问 SharedPreferences，否则启动即 NPE。
    private val prefs = context.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE,
    )

    var monochrome: Boolean
        get() = prefs.getBoolean(KEY_MONOCHROME, true)
        set(value) {
            prefs.edit().putBoolean(KEY_MONOCHROME, value).apply()
        }

    var copies: Int
        get() = prefs.getInt(KEY_COPIES, 1).coerceIn(1, MAX_COPIES)
        set(value) {
            prefs.edit().putInt(KEY_COPIES, value.coerceIn(1, MAX_COPIES)).apply()
        }

    /** 网页打印开关：开启后锁屏、重启都尽量自动恢复，用户主动关闭才清除。 */
    var webServerEnabled: Boolean
        get() = prefs.getBoolean(KEY_WEB_SERVER, false)
        set(value) {
            prefs.edit().putBoolean(KEY_WEB_SERVER, value).apply()
        }

    /** 手机互传开关：默认关闭避免无谓耗电；打开过一次后锁屏/开机自动恢复，可随时关闭。 */
    var peerShareEnabled: Boolean
        get() = prefs.getBoolean(KEY_PEER_SHARE, false)
        set(value) {
            prefs.edit().putBoolean(KEY_PEER_SHARE, value).apply()
        }

    /** 打印预览开关：默认开启，打印前先看 10 秒，无操作自动开始打印。 */
    var printPreviewEnabled: Boolean
        get() = prefs.getBoolean(KEY_PRINT_PREVIEW, true)
        set(value) {
            prefs.edit().putBoolean(KEY_PRINT_PREVIEW, value).apply()
        }

    /** 界面与网页打印语言：默认简体中文，切换后持久化保存。 */
    var language: String
        get() = prefs.getString(KEY_LANGUAGE, AppLanguage.ZH_CN.tag) ?: AppLanguage.ZH_CN.tag
        set(value) {
            prefs.edit().putString(KEY_LANGUAGE, AppLanguage.fromTag(value).tag).apply()
        }

    companion object {
        private const val PREFS_NAME = "kuaiyin_print_settings"
        private const val KEY_MONOCHROME = "monochrome"
        private const val KEY_COPIES = "copies"
        private const val KEY_WEB_SERVER = "web_server_enabled"
        private const val KEY_PEER_SHARE = "peer_share_enabled"
        private const val KEY_PRINT_PREVIEW = "print_preview_enabled"
        private const val KEY_LANGUAGE = "app_language"
        const val MAX_COPIES = 20
    }
}
