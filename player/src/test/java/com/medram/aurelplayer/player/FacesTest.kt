package com.medram.aurelplayer.player

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.ui.SubtitleView
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.medram.aurelplayer.core.Face
import com.medram.aurelplayer.core.PlayerSettings
import java.awt.Font
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ar-w844dp-h1200dp-xhdpi")
class FacesTest {
    @get:Rule val rule = createComposeRule()
    private val ctx = ApplicationProvider.getApplicationContext<Context>()
    private val own = Face.entries - Face.DEVICE

    /** Letters of Arabic, Persian, Kurdish and Urdu, and of the languages written in Latin letters, from Turkish to Vietnamese. */
    private val letters = ('ء'..'غ') + ('ف'..'ي') + "،؛؟".toList() + (' '..'~') + ('À'..'ÿ') + ('Ā'..'ĺ') + ('Ń'..'ň') + ('Ō'..'ž') + "ȘșȚțƏəẞ".toList() + ('Ạ'..'ỹ') + "ƠơƯư–—‘’“”…€".toList()

    @Test
    fun everyFontHasEveryLetterItself() {
        val missing = File("src/main/res/font").listFiles { f -> f.extension == "ttf" }!!.sorted().also { assertEquals(own.size * 2, it.size) }.associate { file ->
            val font = Font.createFont(Font.TRUETYPE_FONT, file)
            file.name to letters.filterNot(font::canDisplay).joinToString("")
        }.filterValues { it.isNotEmpty() }
        assertEquals(emptyMap<String, String>(), missing)
    }

    @Test
    fun allFontsHaveTheSameLineAndARealBold() {
        val lines = own.map { face ->
            val regular = checkNotNull(face.typeface(ctx)) { "$face" }
            val bold = Typeface.create(regular, Typeface.BOLD)
            val p = Paint().apply { textSize = 1000f }
            fun line(t: Typeface) = p.apply { typeface = t }.fontMetricsInt.let { listOf(it.top, it.ascent, it.descent, it.bottom) }
            fun width(t: Typeface) = p.apply { typeface = t }.measureText("سأعود Tomorrow")
            assertTrue("$face is bold", bold.isBold)
            assertNotEquals("$face has its own bold", width(regular), width(bold))
            assertEquals("$face", line(regular), line(bold))
            line(regular)
        }
        assertEquals("one line height for all", 1, lines.toSet().size)
        assertNull("the device's own is not ours to name", Face.DEVICE.typeface(ctx))
    }

    @Test
    fun everyFontOnAPicture() {
        rule.setContent {
            Column(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF6D7F92), Color(0xFF39424F), Color(0xFF8A7256))))) {
                Face.entries.forEach { face ->
                    AndroidView({ SubtitleView(it) }, Modifier.fillMaxWidth().height(112.dp).padding(4.dp), update = {
                        applySubtitleStyle(it, PlayerSettings(subtitleFace = face, subtitleBold = face.ordinal % 2 == 1), 900)
                        it.setCues(listOf(sampleCue("لن أتركك هنا وحدك، سأعود قبل شروق الشمس (${face.arabic})!\nŞimdi gidiyoruz – Walter à la gare, Łódź 1984?")))
                    })
                }
            }
        }
        val out = System.getenv("SHOT_DIR")?.let { File(it).resolve("out") }?.apply { mkdirs() } ?: return
        out.resolve("faces.png").outputStream().use { rule.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
