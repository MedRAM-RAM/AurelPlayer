package com.medram.aurelplayer.player

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Typeface
import android.text.SpannableString
import android.text.Spanned
import android.text.style.StyleSpan
import android.util.TypedValue
import android.view.View
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.SubtitleView
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Lines that run from the right. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SubtitleLinesTest {
    private fun fixed(vararg lines: String) = SubtitleText.fromTheRight(lines.toList()).map { it.toString().replace('\u202B', '<').replace('\u202C', '>') }

    @Test
    fun arabicRunsFromTheRight() {
        assertEquals(listOf("<مرحبًا.>", "<- أين كنت؟>\n<- في البيت.>", "Hello."), fixed("مرحبًا.", "- أين كنت؟\n- في البيت.", "Hello."))
        assertEquals("a name in front stays in front", listOf("<John: مرحبًا!>", "<حسنًا.>"), fixed("John: مرحبًا!", "حسنًا."))
    }

    @Test
    fun whatIsAlreadyRightStays() {
        val english = listOf("Hello.", "He said سلام to me.", "Goodbye.")
        assertEquals(english, fixed(*english.toTypedArray()))
        val old = listOf(".مرحبًا", "؟أين كنت", "حسنًا", ".في البيت")
        assertEquals("typed for players that know no better", old, fixed(*old.toTypedArray()))
        assertEquals("marks of its own", listOf("<مرحبًا.>", "<حسنًا.>"), fixed("\u202Bمرحبًا.\u202C", "حسنًا."))
        assertEquals("both languages", listOf("<مرحبًا.>\nHello.", "He said سلام.", "Yes.\nNo."), fixed("مرحبًا.\nHello.", "He said سلام.", "Yes.\nNo."))
        val plain = listOf<CharSequence>("Hello.")
        assertSame(plain, SubtitleText.fromTheRight(plain))
    }

    @Test
    fun slantedWordsStaySlanted() {
        val line = SpannableString("قال نعم.").apply { setSpan(StyleSpan(Typeface.ITALIC), 4, 7, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }
        val out = SubtitleText.fromTheRight(listOf(line)).single() as Spanned
        val span = out.getSpans(0, out.length, StyleSpan::class.java).single()
        assertEquals("نعم", out.substring(out.getSpanStart(span), out.getSpanEnd(span)))
    }

    /** The library's own word on it, drawn: the end of the line is a small dot on the left, not a tall letter. */
    @Test
    @androidx.annotation.OptIn(UnstableApi::class)
    fun theFullStopEndsTheLineOnTheLeft() {
        val before = Locale.getDefault()
        // The library's marks depend on the language of the device.
        try { for (device in listOf("en", "ar")) { Locale.setDefault(Locale(device)); endsOnTheLeft() } } finally { Locale.setDefault(before) }
    }

    @androidx.annotation.OptIn(UnstableApi::class)
    private fun endsOnTheLeft() {
        val v = SubtitleView(ApplicationProvider.getApplicationContext())
        v.setStyle(CaptionStyleCompat(Color.WHITE, Color.TRANSPARENT, Color.TRANSPARENT, CaptionStyleCompat.EDGE_TYPE_NONE, Color.BLACK, null))
        v.setFixedTextSize(TypedValue.COMPLEX_UNIT_PX, 80f)
        v.setCues(listOf(sampleCue("كلا.")))
        v.measure(View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(300, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, 800, 300)
        val b = Bitmap.createBitmap(800, 300, Bitmap.Config.ARGB_8888).also { v.draw(Canvas(it)) }
        fun ink(x: Int) = (0 until 300).count { Color.alpha(b.getPixel(x, it)) > 120 }
        val columns = (0 until 800).filter { ink(it) > 0 }
        assertTrue("nothing drawn", columns.isNotEmpty())
        assertTrue("a dot at the left end: ${ink(columns.first() + 3)}", ink(columns.first() + 3) in 1..20)
        assertTrue("a letter at the right end: ${ink(columns.last() - 3)}", ink(columns.last() - 12) > 20 || ink(columns.last() - 3) > 20)
    }
}
