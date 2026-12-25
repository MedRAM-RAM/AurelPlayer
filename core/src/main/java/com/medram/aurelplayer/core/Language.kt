package com.medram.aurelplayer.core

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.LocaleList
import java.util.Locale

/**
 * The language of the app. Both phones and televisions follow the device's language by default,
 * falling back to English when the device language is not supported. Whoever wants another language picks it.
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
    fun of(ctx: Context): String = prefs(ctx).getString("tag", null) ?: SYSTEM

    fun choose(ctx: Context, tag: String) {
        prefs(ctx).edit().putString("tag", tag).apply()
        apply(ctx.applicationContext)
    }

    /** Whether [locale] maps to one of [supported] (accounting for Android's legacy "in" tag for Indonesian). */
    fun isSupported(locale: Locale): Boolean {
        val lang = locale.language.let { if (it == "in") "id" else it }
        return supported.any { it.first == lang }
    }

    private fun resolvedTag(tag: String, system: Locale): String? = when {
        tag != SYSTEM -> tag
        isSupported(system) -> null
        else -> ENGLISH
    }

    /** What an activity adds to the device's configuration, null when that is the one to follow. Everything not said stays the device's. */
    fun override(base: Context): Configuration? =
        resolvedTag(of(base), base.resources.configuration.locales[0])?.let { tag ->
            Configuration().apply { fontScale = 0f; setLocale(Locale.forLanguageTag(tag)) }
        }

    /** For what speaks without a window: notes, the names of languages, dates. */
    fun apply(app: Context) {
        val own = Resources.getSystem().configuration.locales
        val tag = resolvedTag(of(app), own[0])
        val next = if (tag == null) own else LocaleList(Locale.forLanguageTag(tag))
        val config = app.resources.configuration
        if (config.locales[0] == next[0]) return
        LocaleList.setDefault(next)
        @Suppress("DEPRECATION")
        app.resources.updateConfiguration(Configuration(config).apply { setLocales(next) }, app.resources.displayMetrics)
    }
}
