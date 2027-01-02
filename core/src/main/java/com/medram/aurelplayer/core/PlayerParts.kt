package com.medram.aurelplayer.core

/** How the player's controls are drawn, piece by piece. Each piece is chosen by itself. */
data class PlayerParts(
    /** Where the title is: its logo, or its name when that stands alone. */
    val title: Title = Title.MIDDLE,
    val titleSize: Size = Size.MEDIUM,
    /** What the title is written with. Where the server has no logo it is always the name. */
    val sign: Sign = Sign.LOGO,
    /** Where the name goes when the logo is there too; null is right below it. */
    val name: Title? = null,
    val nameSize: Size = Size.SMALL,
    /** The episode's number and name. */
    val episode: Boolean = true,
    /** The font of the title; null leaves it to the design of the app. */
    val titleFace: Face? = null,
    /** How high the timeline is on a screen held sideways, in dp. */
    val bar: Int = 6,
    val round: Boolean = true,
    val barColor: Long = 0xFFFFFFFF,
    val knob: Knob = Knob.DOT,
    val knobSize: Size = Size.MEDIUM,
    val time: Time = Time.TOTAL,
    val timeAbove: Boolean = true,
    val ends: Ends = Ends.SMALL,
    /** Large pause and seek buttons on a touch screen. */
    val largeButtons: Boolean = true,
    /** The pause and seek buttons on a television too, where the remote then starts instead of on the timeline. */
    val tvButtons: Boolean = false,
    val toolsAbove: Boolean = false,
    /** The languages in use beside the sound and subtitle buttons. */
    val words: Boolean = true,
    val shade: Shade = Shade.NORMAL,
    /** What the page of playback is built around. */
    val form: Form = Form.PLAIN,
    /** Where sound, subtitles, quality and speed are chosen. */
    val menu: Menu = Menu.PANEL,
) {
    /**
     * PLAIN puts the title at the top. LOGOS puts it at the foot beside the next title on phones.
     */
    enum class Form { PLAIN, LOGOS }

    /** PANEL stands beside the film; REELS turn over its foot. */
    enum class Menu { PANEL, REELS }

    enum class Title { MIDDLE, SIDE, FOOT, NONE }

    enum class Sign { LOGO, NAME, BOTH }

    enum class Size { SMALL, MEDIUM, LARGE }

    /** What stands at the head of the timeline, where the title is now. */
    enum class Knob { DOT, RING, PILL, LINE, SQUARE, DIAMOND, NONE }

    /** What stands beside the timeline: with the whole length, with what is left, or alone. */
    enum class Time { TOTAL, LEFT, PLAIN }

    /** The time of day at which the title ends. */
    enum class Ends { SMALL, NONE }

    enum class Shade { LIGHT, NORMAL, DARK }

    fun encode(): String = listOf(
        "title" to title, "titleSize" to titleSize, "sign" to sign, "name" to (name ?: ""), "nameSize" to nameSize, "episode" to episode, "titleFace" to (titleFace ?: ""), "bar" to bar, "round" to round, "barColor" to barColor, "knob" to knob, "knobSize" to knobSize,
        "time" to time, "timeAbove" to timeAbove, "ends" to ends, "largeButtons" to largeButtons, "tvButtons" to tvButtons, "toolsAbove" to toolsAbove,
        "words" to words, "shade" to shade, "form" to form, "menu" to menu,
    ).joinToString(",") { (key, value) -> "$key=$value" }

    companion object {
        val BAR = 2..14

        /** What [encode] wrote. A piece that is missing or unknown is the usual one. */
        fun decode(text: String): PlayerParts {
            val saved = text.split(',').associate { it.substringBefore('=') to it.substringAfter('=', "") }
            val d = PlayerParts()
            fun flag(key: String, usual: Boolean) = saved[key]?.toBooleanStrictOrNull() ?: usual
            // Until 3.0.22 there were also posters, a strip of the film and names of chapters. Their pieces suited only them.
            if (saved["form"] in listOf("POSTERS", "FILM", "CHAPTERS")) return of(Form.LOGOS).copy(
                menu = saved.one("menu", d.menu), barColor = saved["barColor"]?.toLongOrNull() ?: d.barColor,
                titleFace = Face.entries.firstOrNull { it.name == saved["titleFace"] }, shade = saved.one("shade", d.shade),
            )
            return PlayerParts(
                saved.one("title", d.title), saved.one("titleSize", d.titleSize),
                // 2.14.01 knew only the logo in place of the name, or not.
                saved.one("sign", if (flag("logo", true)) Sign.LOGO else Sign.NAME), Title.entries.firstOrNull { it.name == saved["name"] && it != Title.NONE }, saved.one("nameSize", d.nameSize), flag("episode", d.episode),
                Face.entries.firstOrNull { it.name == saved["titleFace"] },
                saved["bar"]?.toIntOrNull()?.coerceIn(BAR) ?: d.bar, flag("round", d.round), saved["barColor"]?.toLongOrNull() ?: d.barColor, saved.one("knob", d.knob), saved.one("knobSize", d.knobSize),
                saved.one("time", d.time), flag("timeAbove", d.timeAbove), saved.one("ends", d.ends), flag("largeButtons", d.largeButtons),
                flag("tvButtons", d.tvButtons), flag("toolsAbove", d.toolsAbove), flag("words", d.words), saved.one("shade", d.shade),
                saved.one("form", d.form), saved.one("menu", d.menu),
            )
        }

        private inline fun <reified T : Enum<T>> Map<String, String>.one(key: String, usual: T): T = enumValues<T>().firstOrNull { it.name == this[key] } ?: usual

        /** The player that goes with a design of the app, until a piece of it is chosen. */
        fun of(look: Look): PlayerParts = of(if (look == Look.CLASSIC) Form.PLAIN else Form.LOGOS)

        /** Every form with the pieces that suit it. */
        fun of(form: Form): PlayerParts = when (form) {
            Form.PLAIN -> PlayerParts(
                title = Title.SIDE, bar = 5, time = Time.LEFT, timeAbove = false, largeButtons = false, tvButtons = false, toolsAbove = false, words = false,
            )
            Form.LOGOS -> PlayerParts(title = Title.FOOT, titleSize = Size.LARGE, bar = 4, round = false, knob = Knob.LINE, time = Time.LEFT, timeAbove = false, words = false)
        }.copy(form = form)
    }
}
