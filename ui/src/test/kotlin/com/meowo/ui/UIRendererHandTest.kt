package com.meowo.ui

import com.meowo.platform.MenuChrome
import com.meowo.platform.Messages
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
import org.bukkit.Material
import org.bukkit.inventory.ItemStack
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockbukkit.mockbukkit.MockBukkit
import org.mockbukkit.mockbukkit.ServerMock
import org.mockbukkit.mockbukkit.entity.PlayerMock

/**
 * The backpack's bottom-right corner shows what the player is holding.
 *
 * The **stack**, not a picture of one: the amount on the corner is the amount in the hand, and a
 * showcase that lied about it would be worse than no showcase.
 */
class UIRendererHandTest {

    open class TestPlugin : org.bukkit.plugin.java.JavaPlugin()

    private lateinit var server: ServerMock
    private lateinit var renderer: UIRenderer

    @BeforeEach fun setUp() {
        server = MockBukkit.mock()
        val plugin = MockBukkit.load(TestPlugin::class.java)
        renderer = UIRenderer(
            Messages(plugin), plugin, { _, _ -> true },
            UILoader.load(javaClass.getResourceAsStream("/ui.yml")!!, null),
        )
    }

    @AfterEach fun tearDown() { MockBukkit.unmock() }

    private fun player(): PlayerMock = server.addPlayer()

    private fun plain(component: Component): String =
        PlainTextComponentSerializer.plainText().serialize(component)

    @Test fun `the corner shows the stack in the player's hand`() {
        val player = player()
        player.inventory.setItemInMainHand(ItemStack(Material.TORCH, 42))

        val hand = renderer.handItem(player)

        assertEquals(Material.TORCH, hand?.type, "the corner must show the item itself")
        assertEquals(42, hand?.amount, "and the amount must be the one in the hand")
    }

    @Test fun `an empty hand shows nothing`() {
        assertNull(renderer.handItem(player()), "there is no item to show")
    }

    /**
     * The corner says what a click on it does.
     *
     * Without the line the cell is just a stack in a corner: the player has no reason to believe
     * that clicking it puts the item on the screen for everybody else.
     */
    @Test fun `the corner wears a line saying what clicking it does`() {
        val player = player()
        val torch = ItemStack(Material.TORCH, 42)
        val meta = torch.itemMeta!!
        meta.lore(listOf(Component.text("a line of lore")))
        torch.itemMeta = meta
        player.inventory.setItemInMainHand(torch)

        val shown = renderer.applyHint(renderer.handItem(player)!!, Component.text("click to show"))

        val lore = shown.itemMeta?.lore().orEmpty()
        assertEquals(2, lore.size, "the item keeps its own lore and gains one line: $lore")
        assertEquals("a line of lore", plain(lore.first()), "the item's own lore comes first")
        assertEquals("click to show", plain(lore.last()), "and the hint follows it")
    }

    /** The corner is the last cell of the hotbar row, so it is the one a player finds without looking. */
    @Test fun `the corner is the last cell of the backpack`() {
        assertEquals(MenuChrome.backpack().lastIndex, MenuChrome.BACKPACK_HAND_SLOT)
    }
}
