package com.medram.aurelplayer.core

import com.medram.aurelplayer.core.PlayerParts.Size

/** How the app's own pages are drawn, piece by piece. A piece that is null goes along with the arrangement of the home page. */
data class AppParts(
    /** The colour the pages stand on. */
    val ground: Long? = null,
    /** How round the corners of pictures are, in dp. */
    val corner: Int? = null,
    /** The line that says how much of a title was watched. */
    val progress: Long = 0xFFFFFFFF,
    val bar: Bar = Bar.EDGE,
    val barGround: BarGround? = null,
    val barNames: Names? = null,
    val barMark: Mark = Mark.NONE,
    /** How large the bar is, in percent of its usual size. */
    val barScale: Int = 100,
    /** Whether a bar that floats ends in half circles. */
    val barRound: Boolean = true,
    val places: Places? = null,
    /** How far above the edge a bar that floats is, in dp. */
    val barLift: Int = 10,
    /** Where a bar that is no wider than its places stands. */
    val barAlign: Align = Align.CENTER,
    /** The side of a television's screen its places are on. */
    val barSide: Side = Side.START,
    /** How the libraries stand on their page. */
    val tiles: Tiles = Tiles.WIDE,
    val tileSize: Size = Size.MEDIUM,
    val tileName: TileName = TileName.BELOW,
    /** How the titles stand inside a library. */
    val titles: Titles = Titles.POSTERS,
    val cards: Size = Size.MEDIUM,
    val caption: Caption = Caption.FULL,
    /** The tick of a watched title and the number of episodes that are left. */
    val marks: Boolean = true,
    /** The index stands on the blurred picture of its title, as long as no [ground] is chosen. */
    val blur: Boolean = false,
    val blurAmount: Int = 50,
) {
    /** Along the whole edge of the screen, above it, or only as wide as its places. */
    enum class Bar { EDGE, FLOAT, ISLAND }

    /** The colour of the page, a lighter one, or white with dark signs. */
    enum class BarGround { PAGE, RAISED, WHITE }

    /** Which places have their name under the sign. */
    enum class Names { NONE, OPEN, ALL }

    /** What tells the open place besides its brighter sign. */
    enum class Mark { NONE, DOT, LINE, FILL }

    enum class Align { START, CENTER, END }

    enum class Side { START, END, TOP, BOTTOM }

    /** What stands between search and settings. */
    enum class Places { LIBRARY, FAVORITES, BOTH }

    enum class Tiles { WIDE, SQUARE, LIST }

    enum class TileName { BELOW, OVER, NONE }

    enum class Titles { POSTERS, STILLS, LIST }

    enum class Caption { FULL, NAME, NONE }

    /** The same with the usual pieces of the pages, of the bar, or of the libraries. */
    fun plainPages() = AppParts().let { copy(ground = it.ground, corner = it.corner, progress = it.progress, blur = it.blur, blurAmount = it.blurAmount) }

    fun plainBar() = AppParts().let { copy(bar = it.bar, barGround = it.barGround, barNames = it.barNames, barMark = it.barMark, barScale = it.barScale, barRound = it.barRound, places = it.places, barLift = it.barLift, barAlign = it.barAlign, barSide = it.barSide) }

    fun plainLibraries() = AppParts().let { copy(tiles = it.tiles, tileSize = it.tileSize, tileName = it.tileName, titles = it.titles, cards = it.cards, caption = it.caption, marks = it.marks) }

    fun encode(): String = listOf(
        "ground" to ground, "corner" to corner, "progress" to progress, "bar" to bar, "barGround" to barGround, "barNames" to barNames, "barMark" to barMark, "barScale" to barScale,
        "barRound" to barRound, "places" to places, "barLift" to barLift, "barAlign" to barAlign, "barSide" to barSide, "tiles" to tiles, "tileSize" to tileSize, "tileName" to tileName, "titles" to titles, "cards" to cards, "caption" to caption, "marks" to marks, "blur" to blur, "blurAmount" to blurAmount,
    ).filter { it.second != null }.joinToString(",") { (key, value) -> "$key=$value" }

    companion object {
        val CORNER = 0..24
        val SCALE = 70..150
        val LIFT = 0..80

        /** The three sizes the bar had before it could be set in steps. */
        private val oldSizes = mapOf("SMALL" to 90, "MEDIUM" to 100, "LARGE" to 120)

        /** What [encode] wrote. A piece that is missing or unknown is the usual one. */
        fun decode(text: String): AppParts {
            val saved = text.split(',').associate { it.substringBefore('=') to it.substringAfter('=', "") }
            val d = AppParts()
            return AppParts(
                saved["ground"]?.toLongOrNull(), saved["corner"]?.toIntOrNull()?.coerceIn(CORNER), saved["progress"]?.toLongOrNull() ?: d.progress, saved.one("bar") ?: d.bar, saved.one("barGround"),
                saved.one("barNames"), saved.one("barMark") ?: d.barMark, (saved["barScale"]?.toIntOrNull() ?: oldSizes[saved["barSize"]])?.coerceIn(SCALE) ?: d.barScale, saved["barRound"]?.toBooleanStrictOrNull() ?: d.barRound, saved.one("places"),
                saved["barLift"]?.toIntOrNull()?.coerceIn(LIFT) ?: d.barLift, saved.one("barAlign") ?: d.barAlign, saved.one("barSide") ?: d.barSide,
                saved.one("tiles") ?: d.tiles, saved.one("tileSize") ?: d.tileSize, saved.one("tileName") ?: d.tileName, saved.one("titles") ?: d.titles, saved.one("cards") ?: d.cards,
                saved.one("caption") ?: d.caption, saved["marks"]?.toBooleanStrictOrNull() ?: d.marks,
                saved["blur"]?.toBooleanStrictOrNull() ?: d.blur,
                saved["blurAmount"]?.toIntOrNull()?.coerceIn(0, 100) ?: d.blurAmount,
            )
        }

        private inline fun <reified T : Enum<T>> Map<String, String>.one(key: String): T? = enumValues<T>().firstOrNull { it.name == this[key] }
    }
}
