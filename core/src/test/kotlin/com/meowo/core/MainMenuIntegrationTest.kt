package com.meowo.core

import com.meowo.api.PlayerGender
import com.meowo.api.PlayerGenderAPI
import com.meowo.api.chat.ChatModerationAPI
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.event.ClickEvent
import net.kyori.adventure.text.format.NamedTextColor
import net.kyori.adventure.text.format.TextColor
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
import org.bukkit.Bukkit
import org.bukkit.Material
import org.bukkit.configuration.file.YamlConfiguration
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockbukkit.mockbukkit.MockBukkit
import org.mockbukkit.mockbukkit.ServerMock
import java.io.File
import java.util.Locale

class MainMenuIntegrationTest {
    private lateinit var server: ServerMock
    private lateinit var plugin: TestPlugin
    private lateinit var runtime: MeowoRuntime
    private lateinit var ui: FakeUI
    private val plain = PlainTextComponentSerializer.plainText()

    @BeforeEach fun start() {
        server = MockBukkit.mock()
        plugin = MockBukkit.loadWith(TestPlugin::class.java, File("build/resources/main/plugin.yml"))
        plugin.description.permissions.forEach { server.pluginManager.addPermission(it) }
        plugin.saveDefaultConfig()
        runtime = MeowoRuntime(plugin) { ui }
        ui = FakeUI(runtime.messages)
        ui.dispatch = { viewer, line -> Bukkit.getPlayer(viewer)?.let { server.dispatchCommand(it, line) } }
        runtime.start()
    }

    @AfterEach fun stop() {
        try { runtime.close() } finally { MockBukkit.unmock() }
    }

    @Test fun `navigation swaps content and keeps the pink divider exit fixed`() {
        val viewer = server.addPlayer("Viewer")
        server.dispatchCommand(viewer, "meowo menu")
        assertEquals(Material.WHITE_BED, ui.page!!.buttons[21]?.item?.type)
        assertEquals(Material.MAP, ui.page!!.buttons[9]?.item?.type)
        assertEquals(Material.CLOCK, ui.page!!.buttons[23]?.item?.type)
        // Empty feature cells are white glass, not holes and not buttons.
        assertEquals(Material.WHITE_STAINED_GLASS_PANE, ui.page!!.buttons[22]?.item?.type)
        assertEquals("", ui.page!!.buttons[22]?.action)
        assertEquals("meowo eco daily", ui.page!!.buttons[34]?.action)
        ui.click(27)
        assertEquals("menu-help", ui.lastScreen)
        assertEquals(Material.WRITTEN_BOOK, ui.page!!.buttons[14]?.item?.type)
        assertEquals(
            listOf(Material.WRITABLE_BOOK, Material.CHEST, Material.SHIELD, Material.SPYGLASS, Material.EMERALD, Material.LANTERN),
            listOf(21, 23, 25, 30, 32, 34).map { ui.page!!.buttons[it]?.item?.type },
        )
        assertEquals(Material.WHITE_STAINED_GLASS_PANE, ui.page!!.buttons[10]?.item?.type)
        assertEquals(Material.WHITE_STAINED_GLASS_PANE, ui.page!!.buttons[36]?.item?.type)
        assertEquals("@close", ui.page!!.buttons[47]?.action)
    }

    @Test fun `sharing sends a localized link to this page and respects cooldown and mute`() {
        val sender = server.addPlayer("Meoff")
        val reader = server.addPlayer("Reader")
        reader.setLocale(Locale.SIMPLIFIED_CHINESE)
        while (reader.nextMessage() != null) { }
        server.dispatchCommand(sender, "meowo menu help")
        server.dispatchCommand(sender, "meowo menu share help")

        val line = requireNotNull(reader.nextComponentMessage())
        assertTrue(plain.serialize(line).contains("Meoff 分享了 帮助与规章 [打开来看]"))
        assertEquals(ClickEvent.runCommand("/meowo menu help"), clickAction(line))
        server.dispatchCommand(reader, "meowo menu help")
        assertEquals("menu-help", ui.lastScreen)
        assertTrue(ui.page!!.title.contains("帮助与规章"))

        server.dispatchCommand(sender, "meowo menu share overview")
        assertNull(reader.nextComponentMessage())
        Bukkit.getServicesManager().load(ChatModerationAPI::class.java)!!
            .muteUntil(sender.uniqueId, System.currentTimeMillis() + 60_000)
        while (sender.nextMessage() != null) { }
        server.dispatchCommand(sender, "meowo menu share help")
        assertNull(reader.nextComponentMessage())
        assertTrue(sender.nextMessage()!!.contains("muted"))
    }

    @Test fun `TAB stars retain their color after reload and use lavender when gender is hidden`() {
        val viewer = server.addPlayer("Viewer")
        val customName = Component.text("Nickname")
        viewer.playerListName(customName)
        server.dispatchCommand(viewer, "meowo menu settings")
        assertEquals(Material.PURPLE_DYE, ui.page!!.buttons[21]!!.item.type)
        ui.click(21)
        assertEquals(" ☆ Nickname", plain.serialize(viewer.playerListName()))
        assertEquals(TextColor.color(0x67B7FF), viewer.playerListName().children().first().color())
        assertEquals(PlayerGender.MALE, gender().genderOf(viewer.uniqueId))
        assertEquals(Material.LIGHT_BLUE_DYE, ui.page!!.buttons[21]!!.item.type)
        assertTrue(ui.page!!.buttons[21]!!.item.itemMeta!!.lore()!!.any { plain.serialize(it).contains("Click to toggle") })
        assertEquals(Material.WHITE_STAINED_GLASS_PANE, ui.page!!.buttons[23]!!.item.type)
        ui.click(21)
        assertEquals(TextColor.color(0xFF91C6), viewer.playerListName().children().first().color())
        assertEquals(PlayerGender.FEMALE, gender().genderOf(viewer.uniqueId))

        enableNametag(false)
        assertEquals(customName, viewer.playerListName())
        enableNametag(true)
        assertEquals(" ☆ Nickname", plain.serialize(viewer.playerListName()))
        assertEquals(TextColor.color(0xFF91C6), viewer.playerListName().children().first().color())
        server.dispatchCommand(viewer, "meowo menu settings")
        ui.click(21)
        assertEquals(" ☆ Nickname", plain.serialize(viewer.playerListName()))
        assertEquals(TextColor.color(0xC9ADF5), viewer.playerListName().children().first().color())
        assertEquals(PlayerGender.NONE, gender().genderOf(viewer.uniqueId))
    }

    @Test fun `a star keeps the existing scoreboard status suffix`() {
        val viewer = server.addPlayer("Viewer")
        server.dispatchCommand(viewer, "meowo menu settings")
        ui.click(21)
        assertEquals(" ☆ Viewer '", plain.serialize(viewer.playerListName()))
        server.dispatchCommand(viewer, "meowo afk")
        assertEquals(" ☆ Viewer '", plain.serialize(viewer.playerListName()))
        val team = viewer.scoreboard.getEntryTeam(viewer.name)!!
        assertTrue(viewer.playerListName().children().last().children().contains(team.suffix()))
    }

    @Test fun `chat nickname keeps name and reply identity and is restored across context reload`() {
        val viewer = server.addPlayer("Viewer")
        val reader = server.addPlayer("Reader")
        server.dispatchCommand(viewer, "meowo menu settings")
        assertEquals("meowo nickname", ui.page!!.buttons[34]?.action)
        val tenCharacters = "春风吹过漫山遍野花开"
        server.dispatchCommand(viewer, "meowo nickname set $tenCharacters")
        server.dispatchCommand(viewer, "meowo nickname set ${tenCharacters}了")
        server.dispatchCommand(viewer, "meowo nickname set bad§cname")
        enableContext("chat", false)
        enableContext("chat", true)

        while (reader.nextMessage() != null) { }
        server.dispatchCommand(viewer, "meowo msg Reader hello")
        val line = requireNotNull(reader.nextComponentMessage())
        assertTrue(plain.serialize(line).startsWith("#$tenCharacters ✉ Viewer"))
        assertEquals(NamedTextColor.DARK_GRAY, line.children().first().color())
        val hover = requireNotNull(line.children().first().hoverEvent()?.value() as? Component)
        val code = requireNotNull(Regex("#[a-z0-9]{4}\\b").find(plain.serialize(hover))).value
        server.dispatchCommand(reader, "meowo msg Viewer $code back")
        assertTrue(generateSequence { viewer.nextComponentMessage() }.map(plain::serialize).any { it.contains("$code back") })

        server.dispatchCommand(viewer, "meowo nickname reset")
        while (reader.nextMessage() != null) { }
        server.dispatchCommand(viewer, "meowo msg Reader reset")
        assertTrue(plain.serialize(requireNotNull(reader.nextComponentMessage())).startsWith("#Viewer ✉ Viewer"))
    }

    private fun enableNametag(enabled: Boolean) = enableContext("nametag", enabled)

    private fun enableContext(context: String, enabled: Boolean) {
        val file = plugin.dataFolder.resolve("config.yml")
        val config = YamlConfiguration.loadConfiguration(file)
        config.set("contexts.$context", enabled)
        config.save(file)
        server.dispatchCommand(server.consoleSender, "meowo reload")
    }

    private fun gender() = requireNotNull(Bukkit.getServicesManager().load(PlayerGenderAPI::class.java))

    private fun clickAction(component: Component): ClickEvent<*>? =
        component.clickEvent() ?: component.children().firstNotNullOfOrNull(::clickAction)
}
