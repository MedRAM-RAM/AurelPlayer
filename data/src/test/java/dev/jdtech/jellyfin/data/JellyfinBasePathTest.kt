package dev.jdtech.jellyfin.data

import org.jellyfin.sdk.api.client.util.UrlBuilder
import org.junit.Assert.assertEquals
import org.junit.Test

class JellyfinBasePathTest {
    @Test
    fun preservesGatewayPrefixWithOrWithoutTrailingSlash() {
        for (base in listOf("http://example.invalid:8097/k/example", "http://example.invalid:8097/k/example/")) {
            assertEquals(
                "http://example.invalid:8097/k/example/Users/Me",
                UrlBuilder.buildUrl(base, "/Users/Me"),
            )
        }
    }

    @Test
    fun preservesEscapedPrefixWhenBuildingImageUrl() {
        assertEquals(
            "http://example.invalid:8097/k/key%20example/Items/123/Images/Primary",
            UrlBuilder.buildUrl(
                "http://example.invalid:8097/k/key%20example",
                "/Items/{itemId}/Images/Primary",
                mapOf("itemId" to "123"),
            ),
        )
    }
}
