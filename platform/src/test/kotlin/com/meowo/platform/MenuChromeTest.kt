package com.meowo.platform

import org.bukkit.Material
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.mockbukkit.mockbukkit.MockBukkit
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach

/**
 * The chrome is scenery, but its **geometry** is a contract: content lives in `10..43` and navigation
 * in `45..53`. Getting that wrong would not throw — it would silently paint over a button, and the
 * screen would look fine while one feature became unclickable. These assertions are that contract.
 *
 * The palette is asserted as well, because it is the whole point: **the decoration is glass**. A frame
 * made of amethyst and deepslate put a dozen items in the menu that did nothing and looked like buttons.
 */
class MenuChromeTest {

    @BeforeEach
    fun mock() {
        MockBukkit.mock()
    }

    @AfterEach
    fun unmock() {
        MockBukkit.unmock()
    }

    private val contentGrid = (10..43).filter { it % 9 in 1..7 }

    @Test fun `the frame never paints the content grid`() {
        val frame = MenuChrome.frame(6)
        contentGrid.forEach { assertFalse(frame.containsKey(it), "slot $it is content and must stay free") }
    }

    @Test fun `the frame keeps the navigation slots usable`() {
        // 45..53 are set by the caller (page turns, back, close); the chrome must place nothing
        // there that a caller could fail to override.
        val frame = MenuChrome.frame(6)
        listOf(45, 46, 47, 48, 49, 50, 51, 52, 53).forEach {
            assertTrue(frame.containsKey(it), "the rail should dress slot $it so it is not a hole")
        }
    }

    @Test fun `the border covers exactly the ring around the grid`() {
        val frame = MenuChrome.frame(6)
        val expected = (0..53).filter { it < 9 || it >= 45 || it % 9 == 0 || it % 9 == 8 }
        assertEquals(expected.toSet(), frame.keys)
    }

    @Test fun `the frame is glass, and only glass`() {
        val style = GlassStyle.DEFAULT
        val frame = MenuChrome.frame(6)
        frame.values.forEach { item ->
            assertTrue(
                item.type.name.endsWith("STAINED_GLASS_PANE"),
                "the frame is glass, found ${item.type}",
            )
        }
        assertEquals(style.corner, frame[0]!!.type, "the corners are the corner glass")
        assertEquals(style.corner, frame[53]!!.type)
        assertEquals(style.frame, frame[46]!!.type, "the rail is the frame's own glass")
        assertEquals(frame[1]!!.type, frame[46]!!.type, "top and bottom rails match")
    }

    @Test fun `the flanking columns alternate so a column reads as a column`() {
        val style = GlassStyle.DEFAULT
        val frame = MenuChrome.frame(6)
        for (col in listOf(0, 8)) {
            assertEquals(style.frame, frame[col + 9]!!.type, "the first pane of the pillar")
            assertEquals(style.facet, frame[col + 18]!!.type, "the second pane is the other facet")
            assertEquals(style.frame, frame[col + 27]!!.type)
        }
    }

    @Test fun `the rail tile is that glass with a tooltip`() {
        val style = GlassStyle.DEFAULT
        val tile = MenuChrome.railTile(
            net.kyori.adventure.text.Component.text("back"),
            listOf(net.kyori.adventure.text.Component.text("goes up")),
        )
        assertEquals(style.frame, tile.type, "a rail tile is the rail's own material")
        assertNotNull(tile.itemMeta?.displayName(), "but unlike the scenery it is named")
        assertEquals(1, tile.itemMeta?.lore()?.size, "and explained")
    }

    @Test fun `an empty cell is a quiet grey socket`() {
        assertEquals(Material.GRAY_STAINED_GLASS_PANE, MenuChrome.socket().type)
    }

    @Test fun `the map's content area is the grid between the title column and the frame`() {
        assertEquals(28, MenuChrome.ATLAS_GRID.size, "four rows of seven")
        assertEquals(MenuChrome.ATLAS_GRID.distinct().size, MenuChrome.ATLAS_GRID.size, "no cell twice")
        MenuChrome.ATLAS_GRID.forEach { slot ->
            assertTrue(slot in 10..43, "the content area lives inside the grid rows, found $slot")
            assertTrue(slot % 9 in 1..7, "the title column and the frame are not content, found $slot")
        }
        assertEquals((10..43).filter { it % 9 in 1..7 }.toSet(), MenuChrome.ATLAS_GRID.toSet())
    }

    @Test fun `every chrome item hides its name so tooltips stay about the button`() {
        val items = MenuChrome.frame(6).values + MenuChrome.socket()
        items.forEach { item ->
            val name = item.itemMeta?.displayName()
            assertTrue(name == null || name == net.kyori.adventure.text.Component.empty()) {
                "chrome must not name its own scenery: $name"
            }
        }
    }
}
