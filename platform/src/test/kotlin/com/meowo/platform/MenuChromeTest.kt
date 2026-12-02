package com.meowo.platform

import org.bukkit.Material
import org.mockbukkit.mockbukkit.MockBukkit
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * The glass shell's geometry and material roles are a contract: a wrong slot silently paints over a
 * feature, and the player cannot tell whether a pane is decoration or an exit.
 *
 * The latest layout deliberately fills **every** cell: the frame is dark grey and clicks back, the
 * feature area is white, and the corners are the only coloured accents.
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

    @Test fun `the six row shell fills every cell`() {
        assertEquals((0..53).toSet(), MenuChrome.frame(6).keys)
    }

    @Test fun `the feature area is white glass and the frame is dark glass`() {
        val style = GlassStyle.DEFAULT
        val frame = MenuChrome.frame(6)

        MenuChrome.CONTENT_SLOTS.forEach { slot ->
            assertEquals(style.fill, frame[slot]!!.type, "content slot $slot")
        }
        MenuChrome.BACK_SLOTS.forEach { slot ->
            assertEquals(style.frame, frame[slot]!!.type, "back slot $slot")
        }
    }

    @Test fun `the corners follow the screenshot rhythm`() {
        val style = GlassStyle.DEFAULT
        val frame = MenuChrome.frame(6)

        assertEquals(style.corner, frame[0]!!.type)
        assertEquals(style.corner, frame[45]!!.type)
        assertEquals(style.accent, frame[2]!!.type)
        assertEquals(style.accent, frame[8]!!.type)
        assertEquals(style.accent, frame[47]!!.type)
        assertEquals(style.accent, frame[MenuChrome.SHARE_SLOT]!!.type)
        assertEquals(style.fill, frame[1]!!.type)
        assertEquals(style.fill, frame[46]!!.type)
    }

    @Test fun `the left columns start as white filler`() {
        val frame = MenuChrome.frame(6)
        (MenuChrome.NAV_SLOTS + MenuChrome.FUNCTION_COLUMN).forEach { slot ->
            assertEquals(GlassStyle.DEFAULT.fill, frame[slot]!!.type, "slot $slot starts as white filler")
        }
    }

    @Test fun `backpack alignment follows the white rectangle and keeps shortcuts in column one`() {
        val panes = MenuChrome.backpack()
        val slots = MenuChrome.FAVORITE_SLOTS
        assertEquals(listOf(14), MenuChrome.centeredSlots(1, MenuChrome.BACKPACK_CONTENT_SLOTS))
        assertEquals(listOf(5, 14), MenuChrome.centeredSlots(2, MenuChrome.BACKPACK_CONTENT_SLOTS))
        assertEquals(setOf(13, 14, 15), MenuChrome.centeredSlots(3, MenuChrome.BACKPACK_CONTENT_SLOTS).toSet())
        assertEquals(listOf(0, 9, 18), listOf(
            MenuChrome.BACKPACK_FAVORITES_SLOT, MenuChrome.BACKPACK_PROFILE_SLOT, MenuChrome.BACKPACK_SETTINGS_SLOT,
        ))
        assertEquals(slots.size, slots.toSet().size)
        assertEquals((0..2).flatMap { row -> (3..7).map { row * 9 + it } }.toSet(), MenuChrome.BACKPACK_CONTENT_SLOTS.toSet())
        assertTrue(slots.drop(15).all { panes[it].type == Material.GRAY_STAINED_GLASS_PANE })
        assertTrue(MenuChrome.BACKPACK_CLOSE_SLOTS.all { panes[it].type == Material.PINK_STAINED_GLASS_PANE })
    }

    @Test fun `two items stack and three items spread sideways`() {
        // The two rules the player asked for by name, and they fall out of one rule: a row may only be
        // odd if it is to stand on its own, and an odd row is centred on the middle column.
        assertEquals(listOf(23, 32), MenuChrome.centeredSlots(2, MenuChrome.CONTENT_SLOTS))
        assertEquals(setOf(22, 23, 24), MenuChrome.centeredSlots(3, MenuChrome.CONTENT_SLOTS).toSet())
    }

    @Test fun `every row of a filled area is symmetric about the middle column`() {
        (1..20).forEach { count ->
            val slots = MenuChrome.centeredSlots(count, MenuChrome.CONTENT_SLOTS)
            assertEquals(count, slots.size, "$count items must fill exactly $count cells")
            assertEquals(slots.size, slots.toSet().size, "$count items must not share a cell")
            slots.groupBy { it / 9 }.forEach { (row, cells) ->
                val columns = cells.map { it % 9 }
                // A row is symmetric when every cell has a mirror on the other side of column five.
                columns.forEach { column ->
                    assertTrue(columns.contains(10 - column), "row $row is not symmetric: $columns")
                }
                // An even row may leave the middle empty, but it may never repeat a column.
                assertEquals(columns.size, columns.distinct().size, "row $row repeats a column: $columns")
            }
        }
    }

    @Test fun `a nearly full area keeps its shape balanced`() {
        // Seventeen items in a 5×4 area cannot be perfectly symmetric: an odd number cannot be split
        // into rows of odd width. The block stays balanced and only the outer row carries the gap.
        val slots = MenuChrome.centeredSlots(17, MenuChrome.CONTENT_SLOTS)
        assertEquals(listOf(3, 5, 5, 4), (1..4).map { row -> slots.count { it / 9 == row } })
        assertTrue(slots.all { it % 9 in 3..7 })
    }

    @Test fun `function keys come in mirror pairs and the odd one lands on the axis`() {
        assertEquals(listOf(11, 17), MenuChrome.controlSlots(2, paged = true))
        assertEquals(listOf(11, 17, MenuChrome.TOP_CENTER_SLOT), MenuChrome.controlSlots(3, paged = true))
        assertEquals(
            listOf(11, 17, 20, 26, 29, 35, 38, 44, 49, 51),
            MenuChrome.controlSlots(10, paged = true),
        )
        // A paged panel keeps its bottom corners for the page arrows.
        assertTrue(MenuChrome.controlSlots(12, paged = true).none { it == MenuChrome.PREVIOUS_PAGE_SLOT })
        assertTrue(MenuChrome.controlSlots(12, paged = false).contains(MenuChrome.PREVIOUS_PAGE_SLOT))
        // Nothing but the readout may sit on the axis.
        assertTrue(MenuChrome.controlSlots(11, paged = true).none { it == MenuChrome.PAGE_STATUS_SLOT })
    }

    @Test fun `an empty utility cell is dark glass and goes back`() {
        val frame = MenuChrome.frame(6)
        MenuChrome.UTILITY_SLOTS.forEach { slot ->
            assertEquals(GlassStyle.DEFAULT.frame, frame[slot]!!.type, "utility slot $slot")
            assertTrue(slot in MenuChrome.BACK_CANDIDATES, "utility slot $slot must answer a click with back")
            assertEquals(GlassStyle.DEFAULT.frame, MenuChrome.background(slot).type)
        }
        assertEquals(GlassStyle.DEFAULT.fill, MenuChrome.background(12).type)
    }

    @Test fun `an empty list cell is white glass`() {
        assertEquals(Material.WHITE_STAINED_GLASS_PANE, MenuChrome.socket().type)
    }

    @Test fun `every glass cell hides its tooltip completely`() {
        val items = MenuChrome.frame(6).values + MenuChrome.socket()
        items.forEach { item ->
            assertTrue(item.itemMeta?.isHideTooltip == true, "a pane must not show even an empty tooltip")
            assertTrue(item.itemMeta?.lore().isNullOrEmpty())
        }
    }

    @Test fun `smaller operator screens keep a dark border and white interior`() {
        val frame = MenuChrome.frame(3)
        assertEquals((0..26).toSet(), frame.keys)
        assertEquals(GlassStyle.DEFAULT.frame, frame[1]!!.type)
        assertEquals(GlassStyle.DEFAULT.fill, frame[10]!!.type)
        assertFalse(frame.containsKey(27))
    }
}
