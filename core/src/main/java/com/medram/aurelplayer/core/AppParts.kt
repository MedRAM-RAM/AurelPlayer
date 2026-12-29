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
    val bar: Bar = Bar.FLOAT,
    /** Where a television has the app's places. */
    val tvBar: TvBar = TvBar.TOP,
    /** Movement and glass; off is calmer and easier on a slow device. */
    val living: Boolean = true,
    /** How the pages of movies, series and episodes are arranged. */
    val layout: TitleLayout = TitleLayout.CINEMA,
) {
    /** Along the whole edge of the screen, or above it. */
    enum class Bar { EDGE, FLOAT }

    enum class TvBar { TOP, SIDE, FLOATING }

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
        "ground" to ground, "cards" to cards, "titles" to titles, "bar" to bar, "tvBar" to tvBar, "living" to living, "layout" to layout,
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
                bar = saved.one("bar") ?: d.bar,
                tvBar = saved.one("tvBar") ?: d.tvBar,
                living = saved["living"]?.toBooleanStrictOrNull() ?: d.living,
                layout = saved.one("layout") ?: d.layout,
            )
        }

        private inline fun <reified T : Enum<T>> Map<String, String>.one(key: String): T? = enumValues<T>().firstOrNull { it.name == this[key] }
    }
}
