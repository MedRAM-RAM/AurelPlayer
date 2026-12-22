package com.medram.aurelplayer.player

import android.content.Context
import android.graphics.Typeface
import androidx.annotation.FontRes
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.core.content.res.ResourcesCompat
import com.medram.aurelplayer.core.Face

/**
 * What a font is called in its two scripts, and its files (made by tools/fonts/build_faces.py). All of them share one line height,
 * and their letters are about as large as each other's, so changing the font changes nothing else.
 */
private class Files(val arabic: String, val latin: String, @FontRes val both: Int, val family: FontFamily) {
    constructor(arabic: String, latin: String, @FontRes both: Int, @FontRes regular: Int, @FontRes bold: Int) :
        this(arabic, latin, both, FontFamily(Font(regular, FontWeight.Normal), Font(bold, FontWeight.Bold)))
}

private val files = mapOf(
    Face.NASKH to Files("نسخ", "Naskh", R.font.naskh, R.font.naskh_regular, R.font.naskh_bold),
    Face.AUREL to Files("أوريل", "Aurel", R.font.aurel, R.font.aurel_regular, R.font.aurel_bold),
    Face.CAIRO to Files("القاهرة", "Cairo", R.font.cairo, R.font.cairo_regular, R.font.cairo_bold),
    Face.TAJAWAL to Files("تجوال", "Tajawal", R.font.tajawal, R.font.tajawal_regular, R.font.tajawal_bold),
    Face.ALMARAI to Files("المراعي", "Almarai", R.font.almarai, R.font.almarai_regular, R.font.almarai_bold),
    Face.KUFI to Files("كوفي", "Kufi", R.font.kufi, R.font.kufi_regular, R.font.kufi_bold),
    Face.READEX to Files("ريدكس", "Readex", R.font.readex, R.font.readex_regular, R.font.readex_bold),
    Face.VAZIR to Files("وزير", "Vazir", R.font.vazir, R.font.vazir_regular, R.font.vazir_bold),
    Face.AMIRI to Files("أميري", "Amiri", R.font.amiri, R.font.amiri_regular, R.font.amiri_bold),
    Face.DEVICE to Files("الجهاز", "Device", 0, FontFamily.Default),
)

val Face.arabic: String get() = files.getValue(this).arabic
val Face.latin: String get() = files.getValue(this).latin
val Face.family: FontFamily get() = files.getValue(this).family

/** The font for a view, with its bold beside it; null is the device's. */
internal fun Face.typeface(ctx: Context): Typeface? = files.getValue(this).both.takeIf { it != 0 }?.let { runCatching { ResourcesCompat.getFont(ctx, it) }.getOrNull() }
