package com.medram.aurelplayer.core

import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.content.res.Resources
import android.os.LocaleList
import java.util.Locale

/**
 * The language of the app. A phone speaks its owner's language, so the app follows it. Few televisions were ever set to
 * Arabic, so there the app starts with it, the way it looks on the phone. Whoever wants another language picks it.
 */
object Language {
    /** Follow the device. */
    const val SYSTEM = ""
    const val ARABIC = "ar"
    const val ENGLISH = "en"

    // Use native names so the picker remains readable in an unfamiliar language.
    val supported = listOf(
        ENGLISH to "English", ARABIC to "العربية", "de" to "Deutsch", "es" to "Español",
        "fr" to "Français", "hi" to "हिन्दी", "bn" to "বাংলা", "id" to "Bahasa Indonesia",
        "ja" to "日本語", "pt" to "Português", "ru" to "Русский", "zh" to "简体中文",
    )

    fun choices(device: String) = listOf(SYSTEM to device) + supported

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("language", Context.MODE_PRIVATE)

    /** The language in use, [SYSTEM] for the device's own. */
    fun of(ctx: Context): String = prefs(ctx).getString("tag", null) ?: if (ctx.isTelevisionSet()) ARABIC else SYSTEM

    fun choose(ctx: Context, tag: String) {
        prefs(ctx).edit().putString("tag", tag).apply()
        apply(ctx.applicationContext)
    }

    /** What an activity adds to the device's configuration, null when that is the one to follow. Everything not said stays the device's. */
    fun override(base: Context): Configuration? = of(base).takeIf { it != SYSTEM }?.let { tag ->
        Configuration().apply { fontScale = 0f; setLocale(Locale.forLanguageTag(tag)) }
    }

    /** For what speaks without a window: notes, the names of languages, dates. */
    fun apply(app: Context) {
        val tag = of(app)
        val config = app.resources.configuration
        val own = Resources.getSystem().configuration.locales
        val next = if (tag == SYSTEM) own else LocaleList(Locale.forLanguageTag(tag))
        if (config.locales[0] == next[0]) return
        LocaleList.setDefault(next)
        @Suppress("DEPRECATION")
        app.resources.updateConfiguration(Configuration(config).apply { setLocales(next) }, app.resources.displayMetrics)
    }

    private fun Context.isTelevisionSet(): Boolean =
        (resources.configuration.uiMode and Configuration.UI_MODE_TYPE_MASK) == Configuration.UI_MODE_TYPE_TELEVISION ||
            packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
}
