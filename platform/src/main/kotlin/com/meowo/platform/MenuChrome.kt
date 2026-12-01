package com.meowo.platform

import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.TextDecoration
import org.bukkit.Material
import org.bukkit.inventory.ItemStack

/**
 * The glass every Meowo screen is drawn in.
 *
 * One shared vocabulary of materials rather than per-menu taste, because the whole point of a house
 * style is that a player recognises it before reading anything.
 *
 * ### Why glass, and only glass
 *
 * The frame used to be amethyst blocks, budding amethyst, deepslate and bedrock. It looked busy: a
 * menu carried a dozen decorative items that did nothing, and a player could not tell them from the
 * ones that did. A decorative item that looks like a button is worse than no decoration at all.
 *
 * So the frame is **glass only**. Glass reads as "structure, not content" — a wall, a pane, a window —
 * and a cell made of glass is never mistaken for something to click. Every item that is *not* glass
 * in a Meowo menu is a function, and it says what it does.
 *
 * Colours are decoration, never the only signal — every item still carries a name and a lore line
 * saying what it does, and left/right click are always written out. A player who cannot tell purple
 * from magenta loses nothing.
 */
data class GlassStyle(
    /** The frame itself: the top rail, the bottom rail and the side pillars. */
    val frame: Material = Material.PURPLE_STAINED_GLASS_PANE,
    /** The alternating facet of a pillar, so a tall column reads as a column and not as a wall. */
    val facet: Material = Material.MAGENTA_STAINED_GLASS_PANE,
    /** The four corners, a shade apart so the frame's shape is readable at a glance. */
    val corner: Material = Material.PINK_STAINED_GLASS_PANE,
    /**
     * An empty list cell.
     *
     * Deliberately **not** the frame's glass: the frame is the structure a player is meant to read, and
     * filling the content grid with the same pane turns a mostly-empty list into a wall of purple with
     * two items lost inside it. A quiet grey recess reads as "nothing here yet".
     */
    val socket: Material = Material.GRAY_STAINED_GLASS_PANE,
) {
    companion object {
        val DEFAULT = GlassStyle()
    }
}

/**
 * Draws the house style into a chest menu.
 *
 * Everything here returns `slot → ItemStack` instead of touching a menu builder, so the chrome stays
 * independent of TabooLib and can be asserted in a plain unit test. Adapters merge the result **under**
 * their own buttons, which is what lets the same frame serve the config-driven main menu, the home
 * list and the pomodoro screens without any of them knowing about each other.
 *
 * ### Geometry
 *
 * A `rows`-row chest keeps the contract every existing screen relies on: **columns 1..7 of rows 1..4
 * are content** (`10..43`, the grid home and pomodoro lists page through), and the bottom row holds
 * the navigation slots (`45` previous, `49` page or close, `50` back, `53` next). The chrome only ever
 * paints the border and the two flanking columns, so a caller's button always wins its own slot.
 *
 * The left and right columns are **pillars** of glass, and the top and bottom rows are the two rails.
 * That is the shape the whole plugin is recognised by — and it is made of nothing but glass.
 */
object MenuChrome {

    /** Rows a Meowo chest menu may have. Six is the full form; three is the smallest confirm page. */
    val ROW_RANGE = 1..6

    /**
     * The map's content area: four rows of seven, between the title column and the frame.
     *
     * Published here because it is a fact about the house style, not about one screen: every atlas screen
     * has the same map, and a screen that drew its content somewhere else would be a different map. The
     * cells are drawn as **sockets** — glass, no name, no click — so an empty cell reads as a place an
     * entry could go rather than as a hole in the screen.
     */
    val ATLAS_GRID: List<Int> = buildList {
        for (row in 1..4) for (column in 1..7) add(row * 9 + column)
    }

    /**
     * The border and the two flanking pillars for a [rows]-row menu.
     *
     * The content grid is deliberately left untouched: an empty `slot 20` must stay empty so a screen
     * can hide an item by simply not placing one.
     */
    fun frame(rows: Int, style: GlassStyle = GlassStyle.DEFAULT): Map<Int, ItemStack> {
        require(rows in ROW_RANGE) { "a Meowo menu must have ${ROW_RANGE.first}..${ROW_RANGE.last} rows, got $rows" }
        val out = LinkedHashMap<Int, ItemStack>()
        val lastRow = rows - 1

        for (col in 0 until 9) {
            val atCorner = col == 0 || col == 8
            // The bottom rail is where navigation lands; the top rail is the frame's other edge.
            out[col] = if (atCorner) pane(style.corner) else pane(style.frame)
            out[lastRow * 9 + col] = if (atCorner) pane(style.corner) else pane(style.frame)
        }

        // The flanking pillars: one pane per row, alternating so a tall column reads as a column.
        for (col in listOf(0, 8)) {
            for (row in 1 until lastRow) out[col + row * 9] = pane(shaftAt(style, row))
        }
        return out
    }

    /**
     * A bottom-rail tile: the rail's own glass, but **named and explained**.
     *
     * The chrome's scenery panes hide their name on purpose — a tooltip on a wall is noise. The rail is
     * the one place that is wrong: it is clickable on every menu (the whole row goes back), and glass
     * with no tooltip reads as "not a button" to exactly the player looking for the exit. So the rail
     * uses the same material and drops the silence.
     */
    fun railTile(
        name: Component,
        lore: List<Component>,
        style: GlassStyle = GlassStyle.DEFAULT,
    ): ItemStack = ItemStack(style.frame).also { item ->
        item.itemMeta = item.itemMeta?.apply {
            displayName(name.decoration(TextDecoration.ITALIC, false))
            lore(lore.map { it.decoration(TextDecoration.ITALIC, false) })
        }
    }

    /**
     * A corner tile: the frame's own corner glass, named and explained, always leading to the main menu.
     *
     * Built from the style's own material rather than a rail tile with its type swapped — `ItemStack.type` is
     * deprecated and not every server version honours the setter, which is the sort of thing that works in
     * one test and not on the machine that matters.
     */
    fun plinthTile(
        name: Component,
        lore: List<Component>,
        style: GlassStyle = GlassStyle.DEFAULT,
    ): ItemStack = ItemStack(style.corner).also { item ->
        item.itemMeta = item.itemMeta?.apply {
            displayName(name.decoration(TextDecoration.ITALIC, false))
            lore(lore.map { it.decoration(TextDecoration.ITALIC, false) })
        }
    }

    /**
     * An empty socket for a list cell with nothing in it.
     *
     * A list page that leaves its unused cells as holes looks broken; a list page that fills them with
     * a *button* lies. A nameless, actionless socket is neither — it reads as a place where an entry
     * could go, which is exactly what it is.
     */
    fun socket(style: GlassStyle = GlassStyle.DEFAULT): ItemStack = pane(style.socket)

    /**
     * The two bottom corners: the frame's corner cells, which every screen binds to "back to the main
     * menu".
     *
     * Published here rather than re-derived per screen, because "which two cells are the floor" is part
     * of the house style — a screen that guessed differently would put its exit somewhere else.
     */
    val PLINTH_SLOTS = listOf(45, 53)

    /** The glass between the two corners: the rail's working cells (page turn, or "up one level"). */
    val RAIL_GLASS_SLOTS = (46..52).toList()

    /** The whole bottom row, corners included. */
    val RAIL_SLOTS = (45..53).toList()

    /** The column of the content grid a slot sits in, or null when it is outside the grid. */
    fun columnOf(slot: Int): Int? = slot.takeIf { it in 0..53 }?.rem(9)

    /** The head slots of [columns] function pillars on the first content row. */
    fun headSlots(columns: List<Int>): List<Int> = columns.map { 9 + it }

    private fun shaftAt(style: GlassStyle, row: Int): Material =
        if (row % 2 == 1) style.frame else style.facet

    /** Chrome items are scenery: they must never show a name, so the tooltip stays about the button. */
    private fun pane(material: Material): ItemStack = ItemStack(material).also { item ->
        item.itemMeta = item.itemMeta?.apply { displayName(Component.empty()) }
    }
}
