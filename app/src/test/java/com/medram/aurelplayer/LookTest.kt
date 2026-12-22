package com.medram.aurelplayer

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.test.junit4.v2.createComposeRule
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.Look
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.BackStack
import com.medram.aurelplayer.ui.Route
import com.medram.aurelplayer.ui.looks.LookShell
import com.medram.aurelplayer.ui.rememberBackStack
import com.medram.aurelplayer.ui.theme.AurelTheme
import org.junit.Before
import org.junit.Rule

/** Opens one look with the sample library, on its home page, and records what is played. */
abstract class LookTest(private val look: Look) {
    @get:Rule val rule = createComposeRule()
    internal lateinit var stack: BackStack
    internal val played = mutableListOf<String>()

    @Before fun seed() = SampleLibrary.seed()

    internal fun open() = rule.setContent {
        AurelTheme(look) {
            // As in MainActivity: the surface gives every text without a colour of its own the light one.
            Surface(color = MaterialTheme.colorScheme.background, contentColor = MaterialTheme.colorScheme.onBackground) {
                stack = rememberBackStack()
                val actions = Actions({ stack.push(Route.Detail(it.id.toString())) }, { item, _ -> played += item.name }, { id, name -> stack.push(Route.Library(id, name)) }, stack::push)
                LookShell(stack, actions, rememberSaveableStateHolder(), false) {}
            }
        }
    }

    internal fun press(keys: String) = rule.press(keys)

    internal fun openPage(item: Item) {
        rule.runOnIdle { stack.push(Route.Detail(item.id.toString())) }
        rule.waitForIdle()
    }

    internal fun back() {
        rule.runOnIdle { stack.pop() }
        rule.waitForIdle()
    }

    internal fun shoot(name: String) = SampleLibrary.shoot(rule, name)
}

internal const val TV = "ar-w960dp-h540dp-land-television-xhdpi"
internal const val PHONE = "ar-w390dp-h844dp-xhdpi"
