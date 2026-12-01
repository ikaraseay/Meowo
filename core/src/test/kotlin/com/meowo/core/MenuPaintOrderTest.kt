package com.meowo.core

import org.bukkit.Material
import org.bukkit.inventory.ItemStack
import org.bukkit.plugin.java.JavaPlugin
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockbukkit.mockbukkit.MockBukkit
import org.mockbukkit.mockbukkit.ServerMock
import taboolib.module.ui.type.impl.ChestImpl

/**
 * The one rule that decides whether a menu is usable: **what wins when two things claim the same slot**.
 *
 * `UIRenderer` draws glass scenery over the whole frame, and its buttons live in cells of that frame. On a
 * real server the main menu came up as nothing but glass panes: the scenery had been registered with
 * `set()` first, and TabooLib composes build callbacks **newest-first**, so the frame ran last and covered
 * every button. The layout tests were green because they read the config, not the painted inventory.
 *
 * So the renderer paints scenery in `onInventoryCreate`, which is the only point guaranteed to run before
 * any build callback, and registers buttons with `set()`. These tests pin that ordering, not the cosmetic
 * result — a menu that looks right and cannot be clicked is the failure this file exists to catch.
 */
class MenuPaintOrderTest {

    open class TestPlugin : JavaPlugin()

    private lateinit var server: ServerMock

    @BeforeEach fun setUp() {
        server = MockBukkit.mock()
        MockBukkit.load(TestPlugin::class.java)
    }

    @AfterEach fun tearDown() = MockBukkit.unmock()

    private fun paint(build: ChestImpl.() -> Unit): ItemStack? {
        val chest = ChestImpl("paint-order")
        chest.rows(6)
        chest.build()
        chest.apply(build)
        val inventory = chest.build()
        // Exactly what TabooLib does when the menu opens.
        chest.buildCallback?.invoke(server.addPlayer(), inventory)
        return inventory.getItem(0)
    }

    @Test fun `scenery painted at creation never covers a button`() {
        val top = paint {
            onInventoryCreate { inventory -> inventory.setItem(0, ItemStack(Material.PURPLE_STAINED_GLASS_PANE)) }
            set(0, ItemStack(Material.DIAMOND))
        }

        assertEquals(Material.DIAMOND, top?.type, "the button is painted after the scenery and must win")
    }

    @Test fun `a later set on the same slot loses to an earlier one, which is why order matters`() {
        // Not a wish — a measurement. It is the reason the scenery cannot be a `set()` callback: the
        // frame is registered before the buttons, so it would be painted after them.
        val top = paint {
            set(0, ItemStack(Material.PURPLE_STAINED_GLASS_PANE))
            set(0, ItemStack(Material.DIAMOND))
        }

        assertEquals(
            Material.PURPLE_STAINED_GLASS_PANE, top?.type,
            "TabooLib runs the newest build callback first; if this ever flips, re-read UIRenderer's paint order",
        )
    }
}
