package com.medram.aurelplayer

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The house with the play button, wherever Android shows it. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "xxxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class IconTest {
    private val ctx = ApplicationProvider.getApplicationContext<AurelApp>()

    private fun draw(name: String, d: Drawable, w: Int, h: Int = w): Bitmap {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        d.setBounds(0, 0, w, h)
        d.draw(Canvas(b))
        System.getenv("SHOT_DIR")?.let { dir -> File(dir, "out").apply { mkdirs() }.resolve("$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        return b
    }

    @Test fun theLauncherShowsTheHouse() {
        val icon = ctx.getDrawable(R.drawable.ic_launcher) as AdaptiveIconDrawable
        assertNotNull(icon.monochrome)
        val b = draw("icon-launcher", icon, 432)
        // Gold on the roof, the night through the play button.
        assertEquals(true, Color.red(b.getPixel(250, 160)) > 220)
        assertEquals(true, Color.red(b.getPixel(212, 232)) < 60)
        assertEquals(0, Color.alpha(draw("icon-mono", icon.monochrome!!, 432).getPixel(212, 232)))
        draw("icon-notification", ctx.getDrawable(R.drawable.ic_notification)!!, 96)
        draw("icon-banner", ctx.getDrawable(R.drawable.tv_banner)!!, 640, 360)
    }
}
