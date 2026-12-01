package com.meowo.platform

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * A template is filled in **one pass**, and the rule is worth a test of its own.
 *
 * The bug it prevents has been made twice in this repository: a value that came out of the template and
 * contained a placeholder of its own was scanned again by the next replacement, so the sentence a player
 * read was not the sentence that was written. A player's own name is exactly the kind of value that can
 * contain a brace.
 */
class TemplatesTest {

    @Test fun `a placeholder is replaced by its value`() {
        assertEquals("home 7", Templates.fill("home {slot}", mapOf("slot" to "7")))
    }

    @Test fun `a value that looks like a placeholder is left alone`() {
        // The value would be scanned again by a naive implementation, and the sentence would change.
        assertEquals("home {other}", Templates.fill("home {slot}", mapOf("slot" to "{other}")))
    }

    @Test fun `a placeholder with no value is left alone rather than blanked`() {
        // A visible typo is better than a silently missing argument.
        assertEquals("home {slot}", Templates.fill("home {slot}", mapOf("other" to "7")))
        assertEquals("home {slot}", Templates.fill("home {slot}", emptyMap()))
    }

    @Test fun `several placeholders are all filled`() {
        assertEquals(
            "edit #3 of 樱花之家",
            Templates.fill("edit #{slot} of {name}", mapOf("slot" to "3", "name" to "樱花之家")),
        )
    }
}
