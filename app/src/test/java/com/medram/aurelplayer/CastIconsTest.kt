package com.medram.aurelplayer

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class CastIconsTest {
    @Test fun peopleAreOnlyForGroupViewingAndActors() {
        val sources = listOf(File("src/main/java"), File("../player/src/main/java"))
        val uses = sources.flatMap { root ->
            root.walkTopDown().filter { it.extension == "kt" }.flatMap { file ->
                file.readLines().filter { "PlayerIcons.People" in it }.map { file.name to it }
            }
        }
        assertTrue(uses.isNotEmpty())
        for ((file, line) in uses) {
            assertTrue("$file $line", "R.string.together" in line || "R.string.player_cast" in line ||
                file == "TogetherScreen.kt" && "onJoin" in line)
        }
    }
}
