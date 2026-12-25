package com.zoro.mobileprinter.core.i18n

import android.content.Context
import android.content.res.Configuration
import java.util.Locale

/** 快印内置支持的 17 种界面与网页打印语言。 */
enum class AppLanguage(val tag: String, val displayName: String) {
    ZH_CN("zh-CN", "简体中文"),
    ZH_TW("zh-TW", "繁體中文"),
    EN("en", "English"),
    JA("ja", "日本語"),
    KO("ko", "한국어"),
    ID("id", "Bahasa Indonesia"),
    VI("vi", "Tiếng Việt"),
    TH("th", "ภาษาไทย"),
    MS("ms", "Bahasa Melayu"),
    ES("es", "Español"),
    PT("pt", "Português"),
    FR("fr", "Français"),
    DE("de", "Deutsch"),
    RU("ru", "Русский"),
    IT("it", "Italiano"),
    HI("hi", "हिन्दी"),
    NL("nl", "Nederlands");

    fun locale(): Locale = when (this) {
        ZH_CN -> Locale("zh", "CN")
        ZH_TW -> Locale("zh", "TW")
        else -> Locale(tag)
    }

    companion object {
        fun fromTag(tag: String?): AppLanguage =
            entries.firstOrNull { it.tag.equals(tag, ignoreCase = true) } ?: ZH_CN
    }
}

/** 在 Application / Activity 附加阶段应用持久化语言，确保 Compose 与系统服务文案一致。 */
object LocaleHelper {
    fun apply(context: Context, tag: String?): Context {
        val config = Configuration(context.resources.configuration)
        config.setLocale(AppLanguage.fromTag(tag).locale())
        return context.createConfigurationContext(config)
    }
}
