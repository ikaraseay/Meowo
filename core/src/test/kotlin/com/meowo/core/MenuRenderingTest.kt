package com.meowo.core

import com.meowo.api.UIAPI
import com.meowo.platform.MenuChrome
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
import org.bukkit.Material
import org.bukkit.NamespacedKey
import org.bukkit.event.inventory.ClickType
import org.bukkit.event.inventory.InventoryAction
import org.bukkit.event.inventory.InventoryClickEvent
import org.bukkit.event.inventory.InventoryType
import org.bukkit.inventory.ItemStack
import org.bukkit.persistence.PersistentDataType
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockbukkit.mockbukkit.MockBukkit
import org.mockbukkit.mockbukkit.ServerMock
import org.mockbukkit.mockbukkit.entity.PlayerMock
import java.io.File

class MenuRenderingTest {
    private lateinit var server: ServerMock
    private lateinit var plugin: TestPlugin
    private lateinit var runtime: MeowoRuntime
    private lateinit var player: PlayerMock

    @BeforeEach fun start() {
        server = MockBukkit.mock()
        plugin = MockBukkit.loadWith(TestPlugin::class.java, File("build/resources/main/plugin.yml"))
        plugin.description.permissions.forEach { server.pluginManager.addPermission(it) }
        runtime = MeowoRuntime(plugin)
        runtime.start()
        player = server.addPlayer("Viewer")
    }

    @AfterEach fun stop() {
        try { runtime.close() } finally { MockBukkit.unmock() }
    }

    private fun open(section: String = "") {
        server.dispatchCommand(player, "meowo menu $section".trimEnd())
    }

    private fun click(slot: Int, type: ClickType = ClickType.LEFT) {
        val event = InventoryClickEvent(player.openInventory, InventoryType.SlotType.CONTAINER, slot, type, InventoryAction.NOTHING)
        server.pluginManager.callEvent(event)
        assertTrue(event.isCancelled)
        server.scheduler.performTicks(1)
    }

    private fun material(slot: Int) = player.openInventory.topInventory.getItem(slot)?.type

    private fun awaitMaterial(slot: Int, expected: Material) {
        val deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(5)
        while (material(slot) != expected) {
            assertTrue(System.nanoTime() < deadline, "slot $slot did not show $expected")
            server.scheduler.performTicks(1)
            Thread.sleep(2)
        }
    }

    @Test fun `static and list items fill the white area symmetrically`() {
        open()
        // Six entries: two rows of three, each centred on the middle column.
        assertEquals(Material.WHITE_BED, material(23))
        assertEquals(Material.CLOCK, material(32))
        assertEquals(Material.GOLD_NUGGET, material(22))
        assertEquals(Material.LODESTONE, material(24))
        assertEquals(Material.COPPER_INGOT, material(31))
        assertEquals(Material.HONEY_BOTTLE, material(33))
        assertEquals(Material.WHITE_STAINED_GLASS_PANE, material(36))
        assertEquals(Material.GRAY_STAINED_GLASS_PANE, material(11))
        assertEquals(Material.PINK_STAINED_GLASS_PANE, material(47))
        assertTrue(player.openInventory.topInventory.getItem(47)!!.itemMeta.isHideTooltip)

        open("explore")
        // Two entries stack, because a row of two cannot be centred on the middle column.
        assertEquals(Material.WHITE_BED, material(23))
        assertEquals(Material.LODESTONE, material(32))
        assertEquals(Material.WHITE_STAINED_GLASS_PANE, material(24))

        open("homes 1")
        assertEquals(Material.LIGHT_GRAY_DYE, material(MenuChrome.centeredSlots(1, MenuChrome.CONTENT_SLOTS).first()))
        // The readout sits on the axis, between the two page arrows.
        assertEquals(Material.PAPER, material(MenuChrome.PAGE_STATUS_SLOT))
        // The one function key the page has cannot be paired, so it takes the axis in the header.
        assertEquals(Material.COMPASS, material(MenuChrome.TOP_CENTER_SLOT))
        assertTrue(MenuChrome.CONTENT_SLOTS.none { material(it) == Material.COMPASS })
        assertEquals(Material.GRAY_STAINED_GLASS_PANE, material(38))
        assertTrue(MenuChrome.FUNCTION_COLUMN.all { material(it) == Material.WHITE_STAINED_GLASS_PANE })
    }

    @Test fun `bottom right shares the current page or closes when sharing is unavailable`() {
        val reader = server.addPlayer("Reader")
        open("help")
        assertEquals(Material.ENDER_EYE, material(MenuChrome.SHARE_SLOT))
        click(MenuChrome.SHARE_SLOT)
        assertTrue(reader.nextMessage()!!.contains("Help"))

        player.addAttachment(plugin, "meowo.chat.use", false)
        open("help")
        assertEquals(Material.PINK_STAINED_GLASS_PANE, material(MenuChrome.SHARE_SLOT))
        click(MenuChrome.SHARE_SLOT)
        assertTrue(player.openInventory.topInventory?.type != InventoryType.CHEST)
    }

    /**
     * The corner of the backpack shows what the player is holding, and clicking it puts the item
     * and its lore in the chat — the same way sharing a page does, so everyone can read it.
     */
    @Test fun `the item in the hand is shown to everyone when the corner is clicked`() {
        val watcher = server.addPlayer("Watcher")
        val torch = ItemStack(Material.TORCH, 42)
        val meta = torch.itemMeta!!
        meta.displayName(Component.text("Hand torch"))
        meta.lore(listOf(Component.text("a line of lore")))
        torch.itemMeta = meta
        player.inventory.setItemInMainHand(torch)

        server.dispatchCommand(player, "meowo menu hand")

        val said = generateSequence { watcher.nextMessage() }.joinToString("\n")
        assertTrue(said.contains("Hand torch"), "the item's name must reach the chat: $said")
        assertTrue(said.contains("a line of lore"), "and its lore: $said")
        assertTrue(said.contains("42"), "and the amount: $said")
    }

    /**
     * The chat line carries the **item itself**, not a sentence about it.
     *
     * The reader hovers the name and the client renders the genuine tooltip — the real name, the
     * real lore, the enchantments. A line that only says "torch" is a description; a line with the
     * item on it is the item.
     */
    @Test fun `the shared item carries the real item as a hover card`() {
        val watcher = server.addPlayer("Watcher")
        val torch = ItemStack(Material.DIAMOND_SWORD)
        val meta = torch.itemMeta!!
        meta.displayName(Component.text("Old Sword"))
        meta.lore(listOf(Component.text("a line of lore")))
        torch.itemMeta = meta
        player.inventory.setItemInMainHand(torch)

        server.dispatchCommand(player, "meowo menu hand")

        val wire = generateSequence { watcher.nextComponentMessage() }
            .map { GsonComponentSerializer.gson().serialize(it) }
            .joinToString("\n")
        assertTrue(wire.contains("show_item"), "the item must hang on the name: $wire")
        assertTrue(wire.contains("minecraft:diamond_sword"), "and it must be the real item: $wire")
    }

    /** An empty hand has nothing to show, so the clicker is told rather than the whole server. */
    @Test fun `an empty hand is reported to the clicker`() {
        server.dispatchCommand(player, "meowo menu hand")
        val said = generateSequence { player.nextMessage() }.joinToString("\n")
        assertTrue(said.contains("Your hand is empty"), "the clicker must be told: $said")
    }
    @Test fun `page arrows stay symmetric as a list goes from full to sparse`() {
        val ui = server.servicesManager.load(UIAPI::class.java)!!
        val items = List(43) { UIAPI.UIElement("DIAMOND", "Entry ${it + 1}", action = "@none") }
        ui.openList(player.uniqueId, "menu-homes", items, page = 0)

        assertTrue(MenuChrome.CONTENT_SLOTS.all { material(it) == Material.DIAMOND })
        assertTrue(MenuChrome.FUNCTION_COLUMN.all { material(it) == Material.WHITE_STAINED_GLASS_PANE })
        assertEquals(Material.WHITE_STAINED_GLASS_PANE, material(MenuChrome.PREVIOUS_PAGE_SLOT))
        assertEquals(Material.PAPER, material(MenuChrome.PAGE_STATUS_SLOT))
        click(MenuChrome.NEXT_PAGE_SLOT)
        assertEquals(Material.ARROW, material(MenuChrome.PREVIOUS_PAGE_SLOT))
        assertEquals(Material.PAPER, material(MenuChrome.PAGE_STATUS_SLOT))
        assertEquals(Material.COMPASS, material(MenuChrome.TOP_CENTER_SLOT))
        assertEquals(Material.ARROW, material(MenuChrome.NEXT_PAGE_SLOT))
        click(MenuChrome.NEXT_PAGE_SLOT)
        assertEquals(setOf(22, 23, 24), MenuChrome.CONTENT_SLOTS.filter { material(it) == Material.DIAMOND }.toSet())
        assertEquals(Material.WHITE_STAINED_GLASS_PANE, material(MenuChrome.NEXT_PAGE_SLOT))
        click(MenuChrome.PREVIOUS_PAGE_SLOT)
        assertTrue(MenuChrome.CONTENT_SLOTS.all { material(it) == Material.DIAMOND })
    }

    @Test fun `dense shop fills the center rows and keeps its sell control on the gray rail`() {
        val ui = server.servicesManager.load(UIAPI::class.java)!!
        val items = List(17) { UIAPI.UIElement("DIAMOND", "Entry ${it + 1}", action = "@none") }
        ui.openList(player.uniqueId, "shop", items)

        val occupied = MenuChrome.CONTENT_SLOTS.filter { material(it) == Material.DIAMOND }
        assertEquals(listOf(3, 5, 5, 4), (1..4).map { row -> occupied.count { it / 9 == row } })
        assertEquals(17, occupied.size)
        assertTrue(occupied.all { it % 9 in 3..7 })
        assertEquals(Material.PAPER, material(MenuChrome.PAGE_STATUS_SLOT))
        assertEquals(Material.PAPER, material(MenuChrome.TOP_CENTER_SLOT))
    }

    @Test fun `timer opens with custom presets centered and actions on the frame`() {
        server.dispatchCommand(player, "pomodoro create")
        server.dispatchCommand(player, "pomodoro editor save")
        // The create entry is the first element of the recipe list, so it lands in the middle of
        // the white area rather than on a gray rail.
        awaitMaterial(23, Material.WRITABLE_BOOK)
        server.dispatchCommand(player, "pomodoro gui")
        assertEquals(Material.PAPER, material(MenuChrome.PAGE_STATUS_SLOT))
        // The create entry, the built-in recipes and the custom one: centred in the white area.
        assertEquals(setOf(22, 23, 24, 32), MenuChrome.CONTENT_SLOTS.filter {
            material(it) != Material.WHITE_STAINED_GLASS_PANE
        }.toSet())
        val firstPreset = player.openInventory.topInventory.getItem(24)!!.itemMeta.displayName()!!
        assertTrue(PlainTextComponentSerializer.plainText().serialize(firstPreset).contains("Custom"))
        // Three actions: one mirror pair and the spare key on the axis, none in the white area.
        listOf(11, 17, MenuChrome.TOP_CENTER_SLOT).forEach { slot ->
            assertTrue(material(slot) != Material.WHITE_STAINED_GLASS_PANE, "the action at $slot is missing")
        }
        assertTrue(MenuChrome.CONTENT_SLOTS.none { it in setOf(11, 17, MenuChrome.TOP_CENTER_SLOT) })

        // The editor holds six fields in the white area behind the same three-verb rail.
        server.dispatchCommand(player, "pomodoro presets")
        click(24, ClickType.RIGHT)
        awaitMaterial(MenuChrome.PAGE_STATUS_SLOT, Material.CLOCK)
        assertEquals(Material.NAME_TAG, material(23))
    }

    @Test fun `shift right favorites an icon without activating it or editing the inventory`() {
        player.inventory.setItem(9, ItemStack(Material.DIAMOND, 3))
        open()
        val key = NamespacedKey(plugin, "menu-favorites")
        click(MenuChrome.CONTENT_SLOTS.first(), ClickType.SHIFT_RIGHT)
        assertEquals("homes", player.persistentDataContainer.get(key, PersistentDataType.STRING))
        assertEquals(Material.WHITE_BED, material(MenuChrome.CONTENT_SLOTS.first()))
        player.closeInventory()
        open()
        assertTrue(player.openInventory.topInventory.getItem(MenuChrome.CONTENT_SLOTS.first())!!.itemMeta.enchantmentGlintOverride)
        click(MenuChrome.CONTENT_SLOTS.first(), ClickType.SHIFT_RIGHT)
        assertEquals("", player.persistentDataContainer.get(key, PersistentDataType.STRING))
        assertEquals(ItemStack(Material.DIAMOND, 3), player.inventory.getItem(9))
    }

    @Test fun `return can revisit exactly three previous screens`() {
        open()
        open("explore")
        open("help")
        open("settings")
        open("economy")
        listOf(Material.PURPLE_DYE, Material.WRITTEN_BOOK, Material.WHITE_BED).forEach { icon ->
            click(3)
            assertEquals(icon, material(MenuChrome.CONTENT_SLOTS.first()))
        }
        click(3)
        assertTrue(player.openInventory.topInventory?.type != InventoryType.CHEST)
    }
}
