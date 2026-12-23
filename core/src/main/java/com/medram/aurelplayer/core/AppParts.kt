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
    val barSize: Size = Size.MEDIUM,
    /** Whether a bar that floats ends in half circles. */
    val barRound: Boolean = true,
    val places: Places? = null,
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
) {
    /** Along the whole edge of the screen, above it, or only as wide as its places. */
    enum class Bar { EDGE, FLOAT, ISLAND }

    /** The colour of the page, a lighter one, or white with dark signs. */
    enum class BarGround { PAGE, RAISED, WHITE }

    /** Which places have their name under the sign. */
    enum class Names { NONE, OPEN, ALL }

    /** What tells the open place besides its brighter sign. */
    enum class Mark { NONE, DOT, LINE, FILL }

    /** What stands between search and settings. */
    enum class Places { LIBRARY, FAVORITES, BOTH }

    enum class Tiles { WIDE, SQUARE, LIST }

    enum class TileName { BELOW, OVER, NONE }

    enum class Titles { POSTERS, STILLS, LIST }

    enum class Caption { FULL, NAME, NONE }

    /** The same with the usual pieces of the pages, of the bar, or of the libraries. */
    fun plainPages() = AppParts().let { copy(ground = it.ground, corner = it.corner, progress = it.progress, blur = it.blur) }

    fun plainBar() = AppParts().let { copy(bar = it.bar, barGround = it.barGround, barNames = it.barNames, barMark = it.barMark, barSize = it.barSize, barRound = it.barRound, places = it.places) }

    fun plainLibraries() = AppParts().let { copy(tiles = it.tiles, tileSize = it.tileSize, tileName = it.tileName, titles = it.titles, cards = it.cards, caption = it.caption, marks = it.marks) }

    fun encode(): String = listOf(
        "ground" to ground, "corner" to corner, "progress" to progress, "bar" to bar, "barGround" to barGround, "barNames" to barNames, "barMark" to barMark, "barSize" to barSize,
        "barRound" to barRound, "places" to places, "tiles" to tiles, "tileSize" to tileSize, "tileName" to tileName, "titles" to titles, "cards" to cards, "caption" to caption, "marks" to marks, "blur" to blur,
    ).filter { it.second != null }.joinToString(",") { (key, value) -> "$key=$value" }

    companion object {
        val CORNER = 0..24

        /** What [encode] wrote. A piece that is missing or unknown is the usual one. */
        fun decode(text: String): AppParts {
            val saved = text.split(',').associate { it.substringBefore('=') to it.substringAfter('=', "") }
            val d = AppParts()
            return AppParts(
                saved["ground"]?.toLongOrNull(), saved["corner"]?.toIntOrNull()?.coerceIn(CORNER), saved["progress"]?.toLongOrNull() ?: d.progress, saved.one("bar") ?: d.bar, saved.one("barGround"),
                saved.one("barNames"), saved.one("barMark") ?: d.barMark, saved.one("barSize") ?: d.barSize, saved["barRound"]?.toBooleanStrictOrNull() ?: d.barRound, saved.one("places"),
                saved.one("tiles") ?: d.tiles, saved.one("tileSize") ?: d.tileSize, saved.one("tileName") ?: d.tileName, saved.one("titles") ?: d.titles, saved.one("cards") ?: d.cards,
                saved.one("caption") ?: d.caption, saved["marks"]?.toBooleanStrictOrNull() ?: d.marks,
                saved["blur"]?.toBooleanStrictOrNull() ?: d.blur,
            )
        }

        private inline fun <reified T : Enum<T>> Map<String, String>.one(key: String): T? = enumValues<T>().firstOrNull { it.name == this[key] }
    }
}
