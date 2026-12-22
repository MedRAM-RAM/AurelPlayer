package com.medram.aurelplayer.core

/** What a file offers, for the quiet line on a title page: "4K", "Dolby Vision", "5.1" and its subtitle languages. */
data class MediaTech(
    val quality: String?,
    val range: String?,
    val sound: String?,
    /** ISO 639-2 codes in the file's order, each once. */
    val subtitles: List<String>,
) {
    val isEmpty: Boolean get() = quality == null && range == null && sound == null && subtitles.isEmpty()

    companion object {
        /** Wide films lose height to their black bars, so the width decides as well. */
        fun quality(width: Int, height: Int): String? = when {
            width <= 0 || height <= 0 -> null
            width >= 3000 || height >= 1700 -> "4K"
            width >= 2400 || height >= 1300 -> "1440p"
            width >= 1800 || height >= 1000 -> "1080p"
            width >= 1200 || height >= 700 -> "720p"
            else -> "${height}p"
        }

        /** Jellyfin's range type (DOVIWithHDR10, HDR10Plus, HLG, SDR ...) as printed on a box; nothing for SDR. */
        fun range(type: String?): String? {
            val t = type?.uppercase()?.replace("_", "") ?: return null
            return when {
                t.startsWith("DOVI") && t != "DOVIINVALID" -> "Dolby Vision"
                t.startsWith("HDR10PLUS") || t.startsWith("HDR10+") -> "HDR10+"
                t.startsWith("HDR10") -> "HDR10"
                t.startsWith("HLG") -> "HLG"
                else -> null
            }
        }

        fun sound(channels: Int?, spatial: String?): String? = when {
            spatial.equals("DolbyAtmos", true) -> "Dolby Atmos"
            spatial.equals("DTSX", true) -> "DTS:X"
            channels == null || channels <= 0 -> null
            channels >= 8 -> "7.1"
            channels >= 6 -> "5.1"
            channels == 1 -> "1.0"
            else -> "2.0"
        }
    }
}
