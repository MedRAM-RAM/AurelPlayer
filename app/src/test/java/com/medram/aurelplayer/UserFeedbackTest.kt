package com.medram.aurelplayer

import android.content.res.Configuration
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.medram.aurelplayer.UserFeedback.Result
import com.medram.aurelplayer.core.Language
import java.util.Locale
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class UserFeedbackTest {
    private val app = ApplicationProvider.getApplicationContext<AurelApp>()

    @Test fun sendsOnlyTheDraftAndDisclosedFields() {
        assertFalse(UserFeedback.valid(" 123456789 "))
        assertTrue(UserFeedback.valid(" 1234567890 "))
        assertTrue(UserFeedback.valid("س".repeat(4000)))
        assertFalse(UserFeedback.valid("س".repeat(4001)))
        val text = "  Please add an option.  "
        UserFeedback(app).save(text, false)
        val draft = UserFeedback(app)
        assertEquals(text, draft.body)
        val payload = draft.prepare()
        assertEquals("player", payload.getString("app"))
        assertEquals("suggestion", payload.getString("type"))
        assertEquals(text.trim(), payload.getString("body"))
        assertEquals(setOf("app", "id", "body", "type", "device", "version", "version_code"), payload.keys().asSequence().toSet())
        assertEquals(setOf("brand", "model", "name", "android", "sdk", "abi", "language"), draft.device.keys().asSequence().toSet())
    }

    @Test fun onlyMatchingAcknowledgementClearsDraftAndUnchangedRetriesKeepId() {
        val text = "The video suddenly stopped."
        val draft = UserFeedback(app)
        draft.save(text, true)
        val payload = draft.prepare()
        assertEquals("bug", payload.getString("type"))
        val id = payload.getString("id")
        assertEquals(Result.RATE_LIMITED, draft.accept(id, 429, ""))
        assertEquals(Result.FAILED, draft.accept(id, 201, ""))
        assertEquals(Result.FAILED, draft.accept(id, 200, """{"ok":true,"id":"wrong"}"""))
        assertEquals(text, draft.body)
        assertEquals(id, UserFeedback(app).prepare().getString("id"))
        draft.save(text, false)
        val changed = draft.prepare().getString("id")
        assertNotEquals(id, changed)
        draft.save("$text Twice.", false)
        val current = draft.prepare().getString("id")
        assertNotEquals(changed, current)
        assertEquals(Result.SENT, draft.accept(current, 200, JSONObject().put("ok", true).put("id", current).toString()))
        assertEquals("", UserFeedback(app).body)
    }

    @Test fun serverLanguagesHaveLocalizedFeedbackAndPlayback() {
        val tags = Language.choices("System").map { it.first }
        assertEquals(listOf("", "en", "ar", "de", "es", "fr", "hi", "bn", "id", "ja", "pt", "ru", "zh"), tags)
        val titles = Language.supported.map { (tag, _) ->
            val config = Configuration(app.resources.configuration).apply { setLocale(Locale.forLanguageTag(tag)) }
            val ctx = app.createConfigurationContext(config)
            assertEquals(ctx.getString(R.string.play), ctx.getString(com.medram.aurelplayer.player.R.string.player_play))
            ctx.getString(R.string.feedback_title)
        }
        assertEquals(12, titles.distinct().size)
    }
}
