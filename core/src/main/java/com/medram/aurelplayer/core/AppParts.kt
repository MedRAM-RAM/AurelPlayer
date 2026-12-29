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
    /** An absent choice follows the layout. An explicit EDGE must stay at the edge. */
    val bar: Bar? = null,
    val barGround: BarGround? = null,
    val barNames: Names? = null,
    /** How large the bar is, in percent of its usual size. */
    val barScale: Int = 100,
    /** How far above the edge a bar that floats is, in dp. */
    val barLift: Int = 10,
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
    val topPlaces: TopPlaces = TopPlaces.LIBRARY,
    /** Null keeps the original per-look choice and any custom Classic rail. */
    val tvBar: TvBar? = null,
    val living: Boolean = true,
    /** Follow the existing library preference until a size is picked for Classic. */
    val classicCards: Size? = null,
    /** Without an override the current look keeps its own title page and navigation. */
    val details: TitleDesign? = null,
) {
    fun cardsFor(look: Look) = if (look == Look.CLASSIC) classicCards ?: cards else cards

    fun withCardSize(look: Look, size: Size) =
        if (look == Look.CLASSIC) copy(classicCards = size) else copy(cards = size)

    fun cornerFor(look: Look) = corner ?: if (look == Look.WALL) 0 else 8

    /** Along the whole edge of the screen, or above it. */
    enum class Bar { EDGE, FLOAT }

    /** The colour of the page, a lighter one, or white with dark signs. */
    enum class BarGround { PAGE, RAISED, WHITE }

    /** Which places have their name under the sign. */
    enum class Names { NONE, OPEN, ALL }



    enum class TvBar { TOP, SIDE, FLOATING }

    enum class TopPlaces { LIBRARY, FAVORITES, BOTH }

    enum class Side { START, END, TOP, BOTTOM }


    enum class Tiles { WIDE, SQUARE, LIST }

    enum class TileName { BELOW, OVER, NONE }

    enum class Titles { POSTERS, STILLS, LIST }

    enum class Caption { FULL, NAME, NONE }

    enum class TitleLayout { CINEMA, GLASS, PANORAMA }

    data class TitleDesign(
        val layout: TitleLayout,
        val cover: Size = Size.MEDIUM,
        val logo: Boolean = true,
        val pin: Boolean = false,
        val cards: Boolean = false,
    )

    /** The same with the usual pieces of the pages, of the bar, or of the libraries. */
    // Reset only the card preference for the arrangement being previewed.
    fun plainPages(look: Look? = null) = withPages(AppParts()).copy(
        living = living,
        cards = if (look == Look.CLASSIC) cards else Size.MEDIUM,
        classicCards = if (look == null || look == Look.CLASSIC) null else classicCards,
    )

    fun plainBar() = withBar(AppParts())

    fun plainLibraries() = withLibraries(AppParts())

    /** Merge one editor into the latest DataStore value. */
    fun withBar(b: AppParts) = copy(bar = b.bar, barGround = b.barGround, barNames = b.barNames,
        barScale = b.barScale, barLift = b.barLift, barSide = b.barSide, topPlaces = b.topPlaces, tvBar = b.tvBar)

    fun withLibraries(b: AppParts) = copy(tiles = b.tiles, tileSize = b.tileSize, tileName = b.tileName,
        titles = b.titles, caption = b.caption, marks = b.marks)

    fun withPages(b: AppParts) = copy(ground = b.ground, corner = b.corner, progress = b.progress,
        living = b.living, blur = b.blur, blurAmount = b.blurAmount, cards = b.cards, classicCards = b.classicCards)

    /** Leave future fields and unfamiliar values intact when another field changes. */
    internal fun patch(raw: String?, old: AppParts): String {
        fun fields(text: String) = text.split(',').filter { '=' in it }.associateBy { it.substringBefore('=') }
        val before = fields(old.encode())
        val after = fields(encode())
        val changed = (before.keys + after.keys).filter { before[it] != after[it] }.toSet()
        return (fields(raw.orEmpty()).filterKeys { it !in changed }.values +
            after.filterKeys { it in changed }.values).joinToString(",")
    }

    fun encode(): String = listOf(
        "ground" to ground, "corner" to corner, "progress" to progress, "bar" to bar, "barGround" to barGround, "barNames" to barNames, "barScale" to barScale,
        "barLift" to barLift, "barSide" to barSide, "tiles" to tiles, "tileSize" to tileSize, "tileName" to tileName, "titles" to titles, "cards" to cards, "caption" to caption, "marks" to marks, "blur" to blur, "blurAmount" to blurAmount, "topPlaces" to topPlaces, "tvBar" to tvBar, "living" to living, "classicCards" to classicCards,
        "detailLayout" to details?.layout, "detailCover" to details?.cover, "detailLogo" to details?.logo,
        "detailPin" to details?.pin, "detailCards" to details?.cards,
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
                saved["ground"]?.toLongOrNull(), saved["corner"]?.toIntOrNull()?.coerceIn(CORNER), saved["progress"]?.toLongOrNull() ?: d.progress, if (saved["bar"] == "ISLAND") Bar.FLOAT else saved.one<Bar>("bar"), saved.one("barGround"),
                saved.one("barNames"), (saved["barScale"]?.toIntOrNull() ?: oldSizes[saved["barSize"]])?.coerceIn(SCALE) ?: d.barScale,
                saved["barLift"]?.toIntOrNull()?.coerceIn(LIFT) ?: d.barLift, saved.one("barSide") ?: d.barSide,
                saved.one("tiles") ?: d.tiles, saved.one("tileSize") ?: d.tileSize, saved.one("tileName") ?: d.tileName, saved.one("titles") ?: d.titles, saved.one("cards") ?: d.cards,
                saved.one("caption") ?: d.caption, saved["marks"]?.toBooleanStrictOrNull() ?: d.marks,
                saved["blur"]?.toBooleanStrictOrNull() ?: d.blur,
                saved["blurAmount"]?.toIntOrNull()?.coerceIn(0, 100) ?: d.blurAmount,
                saved.one("topPlaces") ?: d.topPlaces, saved.one("tvBar"),
                saved["living"]?.toBooleanStrictOrNull() ?: d.living, saved.one("classicCards"),
                saved.one<TitleLayout>("detailLayout")?.let { layout ->
                    TitleDesign(
                        layout, saved.one("detailCover") ?: Size.MEDIUM,
                        saved["detailLogo"]?.toBooleanStrictOrNull() ?: true,
                        saved["detailPin"]?.toBooleanStrictOrNull() ?: false,
                        saved["detailCards"]?.toBooleanStrictOrNull() ?: false,
                    )
                },
            )
        }

        private inline fun <reified T : Enum<T>> Map<String, String>.one(key: String): T? = enumValues<T>().firstOrNull { it.name == this[key] }
    }
}
