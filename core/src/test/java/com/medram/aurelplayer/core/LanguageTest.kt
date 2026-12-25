package com.medram.aurelplayer.core

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.Locale
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class LanguageTest {
    private val app: Context get() = ApplicationProvider.getApplicationContext()

    @After
    fun reset() {
        app.getSharedPreferences("language", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test
    @Config(qualifiers = "w390dp-h844dp-port-xhdpi")
    fun phoneDefaultsToDeviceLanguage() {
        assertEquals(Language.SYSTEM, Language.of(app))
    }

    @Test
    @Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
    fun televisionDefaultsToDeviceLanguage() {
        assertEquals(Language.SYSTEM, Language.of(app))
    }

    @Test
    fun supportedLocalesAreRecognized() {
        assertTrue(Language.isSupported(Locale.forLanguageTag("en-US")))
        assertTrue(Language.isSupported(Locale.forLanguageTag("ar-MA")))
        assertTrue(Language.isSupported(Locale.forLanguageTag("fr-FR")))
        assertTrue(Language.isSupported(Locale.forLanguageTag("id-ID")))
        assertTrue(Language.isSupported(Locale.forLanguageTag("in-ID")))
        assertFalse(Language.isSupported(Locale.forLanguageTag("tr-TR")))
        assertFalse(Language.isSupported(Locale.forLanguageTag("ko-KR")))
    }

    @Test
    @Config(qualifiers = "fr-rFR-w960dp-h540dp-land-television-xhdpi")
    fun supportedDeviceLocaleHasNoOverride() {
        assertNull(Language.override(app))
    }

    @Test
    @Config(qualifiers = "tr-rTR-w960dp-h540dp-land-television-xhdpi")
    fun unsupportedDeviceLocaleFallsBackToEnglish() {
        val override = Language.override(app)
        assertNotNull(override)
        assertEquals("en", override!!.locales[0].language)
    }

    @Test
    @Config(qualifiers = "tr-rTR")
    fun explicitChoiceOverridesUnsupportedDeviceLocale() {
        Language.choose(app, Language.ARABIC)
        val override = Language.override(app)
        assertNotNull(override)
        assertEquals("ar", override!!.locales[0].language)
    }
}
