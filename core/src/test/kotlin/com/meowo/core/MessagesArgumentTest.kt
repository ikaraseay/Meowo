package com.meowo.core

import com.meowo.platform.Messages
import org.bukkit.plugin.java.JavaPlugin
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockbukkit.mockbukkit.MockBukkit

/**
 * An argument is **data**, and data never carries a format code.
 *
 * The language bundle is deserialised with the legacy `§` reader, so a `§` inside an argument would
 * be read as a colour code. Arguments are usually something a player wrote — a nickname, a home name,
 * the body of a letter — so a player who typed `§c§lADMIN` would have seen their own words in the
 * server's own red bold, in a place that looks like the server said it.
 */
class MessagesArgumentTest {

    open class TestPlugin : JavaPlugin()

    private lateinit var plugin: TestPlugin

    @BeforeEach fun setUp() {
        MockBukkit.mock()
        plugin = MockBukkit.load(TestPlugin::class.java)
    }

    @AfterEach fun tearDown() = MockBukkit.unmock()

    private fun messages(): Messages = Messages(plugin).apply { load("zh_CN", "server") }

    @Test fun `a section sign in an argument is not a colour code`() {
        val rendered = messages().text(null, "chat-log-text", "§c§lADMIN")

        assertFalse(rendered.contains("§c"), "the argument's colour code must not survive: $rendered")
        assertTrue(rendered.contains("ADMIN"), "the words must survive: $rendered")
    }

    @Test fun `the template keeps its own colour codes`() {
        val rendered = messages().text(null, "chat-log-text", "hello")

        assertTrue(rendered.startsWith("§f"), "the template's code is part of the design: $rendered")
        assertTrue(rendered.endsWith("hello"), "the argument must still be there: $rendered")
    }
}
