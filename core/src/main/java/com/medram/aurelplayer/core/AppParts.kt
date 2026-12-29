package com.medram.aurelplayer.core

import com.medram.aurelplayer.core.PlayerParts.Size

/** The few choices about the app's own pages. They mean the same in every [Look]; all the rest is decided by the design. */
data class AppParts(
    /** The colour the pages stand on; null leaves it to the design. */
    val ground: Long? = null,
    /** How large posters and wide cards are, everywhere. */
    val cards: Size = Size.MEDIUM,
    /** How the titles stand inside a library. */
    val titles: Titles = Titles.POSTERS,
    /** The bar at the foot of an upright screen. */
    val bar: Bar = Bar.WORDS,
    /** Where a television has the app's places. */
    val tvBar: TvBar = TvBar.WORDS,
    /** Movement; off is calmer and easier on a slow device. */
    val living: Boolean = true,
    /** How the pages of movies, series and episodes are arranged. */
    val layout: TitleLayout = TitleLayout.CINEMA,
    /** How the index shows its titles on the home page. */
    val index: Index = Index.LOGOS,
) {
    /** The open place written as its word over the page, a light that runs along the bar's edge, or the bar with what is being watched. */
    enum class Bar { WORDS, LIGHT, NOW }

    /** Words or pictures at the foot, or icons at the top, beside the page and floating at the foot. */
    enum class TvBar { WORDS, PICTURES, TOP, SIDE, FLOATING }

    /** A roll of logos over the picture, pictures that open one after the other, or two reels in one gear. */
    enum class Index { LOGOS, SLICES, REELS }

    enum class Titles { POSTERS, STILLS, LIST }

    enum class TitleLayout { CINEMA, PANORAMA }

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
        "ground" to ground, "cards" to cards, "titles" to titles, "bar" to bar, "tvBar" to tvBar, "living" to living, "layout" to layout, "index" to index,
    ).filter { it.second != null }.joinToString(",") { (key, value) -> "$key=$value" }

    companion object {
        /** What [encode] wrote. A piece that is missing or unknown is the usual one. */
        fun decode(text: String): AppParts {
            val saved = text.split(',').associate { it.substringBefore('=') to it.substringAfter('=', "") }
            val d = AppParts()
            return AppParts(
                ground = saved["ground"]?.toLongOrNull(),
                cards = saved.one("cards") ?: d.cards,
                titles = saved.one("titles") ?: d.titles,
                // Until 3.0.21 the bar was a plate over the page or a plain one along the edge.
                bar = saved.one("bar") ?: if (saved["bar"] == "EDGE") Bar.LIGHT else d.bar,
                tvBar = saved.one("tvBar") ?: d.tvBar,
                living = saved["living"]?.toBooleanStrictOrNull() ?: d.living,
                layout = saved.one("layout") ?: d.layout,
                index = saved.one("index") ?: d.index,
            )
        }

        private inline fun <reified T : Enum<T>> Map<String, String>.one(key: String): T? = enumValues<T>().firstOrNull { it.name == this[key] }
    }
}
