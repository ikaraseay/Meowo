package com.meowo.platform

import org.bukkit.Material
import org.bukkit.inventory.ItemStack
import kotlin.math.abs

/**
 * The glass shell every Meowo chest menu is drawn in.
 *
 * The shell is deliberately made from glass only. A pane reads as structure, not as content, so the
 * player never has to guess whether a decorative item is clickable. The latest layout uses four glass
 * roles:
 *
 * - **purple / pink accents** mark the two top corners and the two bottom corners;
 * - **dark grey** is the frame, and every dark-grey cell is the way back;
 * - **white** fills every empty content cell;
 * - the interior is white so a sparse page reads as "empty space", not as a wall of grey.
 *
 * No glass cell carries a name or lore. [ItemStack]s are marked hidden-tooltip, so hovering one does
 * not even show the empty black tooltip frame.
 */
data class GlassStyle(
    /** The top-left and bottom-left corners. */
    val corner: Material = Material.PURPLE_STAINED_GLASS_PANE,
    /** The pink accent cells in the screenshot layout. */
    val accent: Material = Material.PINK_STAINED_GLASS_PANE,
    /** The dark frame cells. Clicking one goes back. */
    val frame: Material = Material.GRAY_STAINED_GLASS_PANE,
    /** Empty content cells. */
    val fill: Material = Material.WHITE_STAINED_GLASS_PANE,
    /** An unused list cell. The user asked for white rather than a grey hole. */
    val socket: Material = Material.WHITE_STAINED_GLASS_PANE,
) {
    companion object {
        val DEFAULT = GlassStyle()
    }
}

/**
 * Draws the 9×6 shell and publishes the slots whose semantics the renderer needs.
 *
 * ### The map
 *
 * ```text
 *       0      1      2      3      4      5      6      7      8
 *  0   purple white  pink   dark   dark   dark   dark   dark   pink
 *  1   nav    white  dark   content content content content content dark
 *  2   nav    white  dark   content content content content content dark
 *  3   nav    white  dark   content content content content content dark
 *  4   white  white  dark   content content content content content dark
 *  5   purple white  pink   dark   dark   dark   dark   dark   pink
 * ```
 *
 * Pink panes close the menu. The bottom-right pane becomes the share button on shareable pages.
 * The second column is the last space used when the feature area and dark frame are full.
 *
 * ### The axis
 *
 * Every panel is drawn about one vertical line: **column 5**, the middle of the white rectangle.
 * Everything that is not on that line comes in mirror pairs, so a panel never has a lopsided corner:
 *
 * - the rails `11/17`, `20/26`, `29/35`, `38/44` mirror each other across the white area;
 * - the bottom row `48/52` and `49/51` mirror each other, with `50` on the axis;
 * - the top row `3/7` and `4/6` mirror each other, with `5` on the axis.
 *
 * The rules that follow from that line are [centeredSlots] (what goes in the white area) and
 * [controlSlots] (where the function keys go). Everything else in the plugin obeys them, so a page
 * looks the same whoever drew it.
 */
object MenuChrome {

    /** Rows a Meowo chest menu may have. Six is the full form. */
    val ROW_RANGE = 1..6

    /** The main-menu cells down the left edge. */
    val NAV_SLOTS = listOf(9, 18, 27)

    const val SHARE_SLOT = 53
    val CLOSE_SLOTS = listOf(2, 8, 47, SHARE_SLOT)
    val BACKPACK_CLOSE_SLOTS = listOf(29, 35)

    /**
     * The backpack's bottom-right corner, which shows what the player is holding.
     *
     * It is the last cell of the hotbar row, so it is the one place in the menu a player can
     * always find without looking.
     */
    const val BACKPACK_HAND_SLOT = 35

    /** The left edge of the dark frame in the four middle rows. */
    val UTILITY_SLOTS = listOf(11, 20, 29, 38)

    /** The 5×4 feature area in center-out order. */
    val CONTENT_SLOTS = listOf(
        23, 24, 33, 32, 31, 22, 13, 14, 15, 16,
        25, 34, 43, 42, 41, 40, 39, 30, 21, 12,
    )

    /** The white area's own left and right edges, mirrored onto the bottom gray row. */
    val PREVIOUS_PAGE_SLOT = 45 + CONTENT_SLOTS.minOf { it % 9 }
    val NEXT_PAGE_SLOT = 45 + CONTENT_SLOTS.maxOf { it % 9 }

    /**
     * The readout sits at the middle of the bottom gray row, between the two page arrows.
     *
     * It is the one cell that is allowed to break the pairing: it is **on** the axis, so a panel
     * that shows a page number, a live timer or a module's own status still reads as balanced.
     */
    const val PAGE_STATUS_SLOT = 50

    /**
     * The middle of the top gray row, for the one function key a panel cannot pair up.
     *
     * A panel with an odd number of function keys has one left over, and a lone key hanging off to
     * one side is exactly the lopsidedness the axis exists to prevent. The spare key therefore
     * goes on the axis as well, in the header row where nothing else competes for it.
     */
    const val TOP_CENTER_SLOT = 5

    /**
     * The gray cells that may hold a function key, as mirror pairs around the panel's middle.
     *
     * Every pair is symmetric about the vertical axis of the white area, so two function keys always
     * face each other. The order runs from the top of the panel downwards, because that is the
     * order a player reads the rails in; the last pair is the bottom row, closest to the content.
     */
    private val CONTROL_PAIRS = listOf(
        listOf(11, 17), listOf(20, 26), listOf(29, 35), listOf(38, 44),
        listOf(49, 51), listOf(48, 52),
    )

    /**
     * Where a panel's function keys go.
     *
     * A paged panel keeps its bottom corners for the page arrows, so they are not offered to the
     * function keys. An odd number of keys leaves one over, and that one goes on the axis
     * ([TOP_CENTER_SLOT]) rather than hanging off to one side.
     */
    fun controlSlots(count: Int, paged: Boolean): List<Int> {
        val pairs = if (paged) CONTROL_PAIRS.filterNot { it.contains(PREVIOUS_PAGE_SLOT) } else CONTROL_PAIRS
        val slots = mutableListOf<Int>()
        var left = count
        for (pair in pairs) {
            if (left < 2) break
            slots += pair[0]
            slots += pair[1]
            left -= 2
        }
        if (left > 0) slots += TOP_CENTER_SLOT
        return slots
    }

    val FUNCTION_COLUMN = listOf(19, 28, 10, 37, 1, 46)

    const val BACKPACK_FAVORITES_SLOT = 0

    /**
     * The backpack's second cell: the player's own record.
     *
     * It used to be the mailbox. The mailbox is still one click away — it lives inside the
     * profile — but the cell itself now answers the question a player actually has about the
     * middle of the menu: what is *mine*.
     */
    const val BACKPACK_PROFILE_SLOT = 9
    const val BACKPACK_SETTINGS_SLOT = 18

    /** The 5×3 white rectangle of the backpack panel, in reading order. */
    val BACKPACK_CONTENT_SLOTS = listOf(3, 4, 5, 6, 7, 12, 13, 14, 15, 16, 21, 22, 23, 24, 25)

    /**
     * The dark cells the backpack panel may overflow into, in centre-out order.
     *
     * They are only used once the white rectangle is full, and they are the cells that already read
     * as structure rather than as content.
     */
    val BACKPACK_OVERFLOW_SLOTS = listOf(32, 31, 33, 30, 34, 11, 17, 20, 26, 2, 8)
    val FAVORITE_SLOTS = BACKPACK_CONTENT_SLOTS + BACKPACK_OVERFLOW_SLOTS

    /**
     * Fits a compact, balanced footprint inside the white rectangle.
     *
     * The rule is **symmetry first**, so that a page reads as a shape rather than as a list that
     * happens to be laid out in a grid:
     *
     * 1. Every row is centred on the white area's middle column. A row of an odd number of cells is
     *    contiguous and exactly symmetric; a row of an even number cannot be both contiguous and
     *    symmetric, so it **straddles** the middle column with one empty cell in the middle.
     * 2. The rows are as equal in width as they can be, and the widest rows are the ones nearest the
     *    middle of the rectangle, so the block tapers outwards instead of stepping down.
     * 3. Two cells are stacked **vertically** and three are laid out **horizontally** — both fall out
     *    of the rule above: an even row width is not allowed to stand alone, and three cells fit
     *    symmetrically in a single row.
     *
     * The returned slots are in **centre-out order**, so the first item lands in the middle of the
     * block and the rest spread outwards from it.
     */
    fun centeredSlots(count: Int, whiteSlots: List<Int>): List<Int> {
        if (count == 0) return emptyList()
        val zone = whiteSlots.distinct().sorted()
        if (zone.isEmpty()) return emptyList()
        val rows = zone.map { it / 9 }.distinct().sorted()
        val columns = zone.map { it % 9 }.distinct().sorted()
        val axis = columns[columns.size / 2]
        val items = count.coerceAtMost(zone.size)

        val rowCount = chooseRows(items, rows.size, columns.size)
        val usedRows = pickRows(rows, rowCount)
        val widths = rowWidths(items, rowCount, columns.size)
        val middle = (usedRows.first() + usedRows.last()) / 2.0
        // The widest rows go to the rows nearest the middle of the rectangle, so the block tapers.
        val proximity = usedRows.sortedWith(compareBy({ abs(it - middle) }, { it }))
        val widthOf = mutableMapOf<Int, Int>()
        proximity.forEachIndexed { index, row -> widthOf[row] = widths[index] }
        val footprint = usedRows.flatMap { row ->
            rowCells(row, widthOf.getValue(row), axis, columns)
        }.toSet()
        return footprint.sortedWith(
            compareBy(
                { slot ->
                    val row = slot / 9
                    val column = slot % 9
                    (row - middle) * (row - middle) + (column - axis) * (column - axis)
                },
                { it / 9 },
                { it % 9 },
            ),
        )
    }

    /**
     * How many rows of the rectangle a page of [count] items needs.
     *
     * A row may only have an odd number of cells if it is to stand on its own — an even row has to
     * straddle the middle column with a hole in it, which is worth doing only once. So the smallest
     * row count that divides the items into odd rows wins, and the full rectangle is used when no
     * such split exists (seventeen items in four rows, for instance).
     */
    private fun chooseRows(count: Int, rowsAvailable: Int, width: Int): Int {
        for (rows in 1..rowsAvailable) {
            if (count in rows..(rows * width) && (count - rows) % 2 == 0) return rows
        }
        return rowsAvailable
    }

    /** The rows used, taken as a contiguous block in the middle of the rectangle. */
    private fun pickRows(rows: List<Int>, count: Int): List<Int> {
        val start = ((rows.size - count) / 2).coerceAtLeast(0)
        return rows.subList(start, start + count)
    }

    /**
     * How wide each row is, nearest the middle of the rectangle first.
     *
     * Every row is odd where possible, because an odd row is contiguous and exactly symmetric. One
     * row may be even, and that row is the outermost one: a single empty cell in the middle of the
     * edge row is far less noticeable than a hole in the middle of the page.
     */
    private fun rowWidths(count: Int, rows: Int, width: Int): List<Int> {
        oddWidths(count, rows, width)?.let { return it }
        val base = oddWidths(count - 1, rows, width) ?: return List(rows) { width }
        val target = base.indices.lastOrNull { base[it] < width } ?: return base
        return base.toMutableList().also { it[target] = it[target] + 1 }
    }

    /** The odd split of [count] into [rows] rows of at most [width] cells, or null when there is none. */
    private fun oddWidths(count: Int, rows: Int, width: Int): List<Int>? {
        if (count < rows || count > rows * width) return null
        if ((count - rows) % 2 != 0) return null
        val pairs = (count - rows) / 2
        val perRow = pairs / rows
        val remainder = pairs % rows
        if (perRow + (if (remainder > 0) 1 else 0) > (width - 1) / 2) return null
        return List(rows) { index -> 1 + 2 * (perRow + if (index < remainder) 1 else 0) }
    }

    /**
     * The cells of one row.
     *
     * An odd row is a contiguous run centred on the axis. An even row straddles the axis with one
     * empty cell in the middle, which is the only way to keep it symmetric without leaving a gap
     * at one edge.
     */
    private fun rowCells(row: Int, width: Int, axis: Int, columns: List<Int>): List<Int> {
        val half = width / 2
        val cells = if (width % 2 == 1) {
            (axis - half..axis + half).toList()
        } else {
            (axis - half until axis).toList() + (axis + 1..axis + half).toList()
        }
        return cells.filter { it in columns }.map { row * 9 + it }
    }

    fun backpack(): List<ItemStack> = (0..35).map { slot ->
        pane(when {
            slot == 27 -> GlassStyle.DEFAULT.corner
            slot in BACKPACK_CLOSE_SLOTS -> GlassStyle.DEFAULT.accent
            slot >= 27 || slot % 9 in listOf(2, 8) -> GlassStyle.DEFAULT.frame
            else -> GlassStyle.DEFAULT.fill
        })
    }

    /** The dark-grey frame cells. Each one is a way back. */
    val BACK_SLOTS = listOf(
        3, 4, 5, 6, 7,
        17, 26, 35, 44,
        48, 49, 50, 51, 52,
    )

    /**
     * Every cell that answers a click with "back" when nothing else owns it.
     *
     * The utility column is dark glass like the frame, but a list may put its page controls there.
     * [UIRenderer] filters this list against the screen's own buttons, so the page arrows keep their
     * actions while an unused cell still reads — and behaves — as an exit.
     */
    val BACK_CANDIDATES = BACK_SLOTS + UTILITY_SLOTS

    /**
     * Every cell the shell paints, including the white interior.
     *
     * The interior is filled too: "没有内容一律白色玻璃板填充" means an unused feature cell is a
     * white pane, not a hole. Functional buttons are registered as build callbacks and paint over
     * their own cells afterwards.
     */
    fun frame(rows: Int, style: GlassStyle = GlassStyle.DEFAULT): Map<Int, ItemStack> {
        require(rows in ROW_RANGE) { "a Meowo menu must have ${ROW_RANGE.first}..${ROW_RANGE.last} rows, got $rows" }
        if (rows != ROW_RANGE.last) return simpleFrame(rows, style)

        val out = LinkedHashMap<Int, ItemStack>()
        // White first: every functional slot is allowed to replace the filler.
        for (slot in 9..44) out[slot] = pane(style.fill)

        // Top and bottom decorative rows, exactly the screenshot's colour rhythm.
        out[0] = pane(style.corner)
        out[1] = pane(style.fill)
        for (slot in 3..7) out[slot] = pane(style.frame)

        out[45] = pane(style.corner)
        out[46] = pane(style.fill)
        for (slot in 48..52) out[slot] = pane(style.frame)
        for (slot in CLOSE_SLOTS) out[slot] = pane(style.accent)

        // The side wall and the utility column: every cell that is not a feature reads as a dark
        // back pane. Page controls and module actions replace these cells when a screen declares them.
        for (slot in listOf(17, 26, 35, 44) + UTILITY_SLOTS) out[slot] = pane(style.frame)
        return out
    }

    /**
     * A small menu (confirm pages, old operator screens) keeps the same rule in a simpler shape:
     * dark border, white interior, purple corners. There is no meaningful four-item rail in one row.
     */
    private fun simpleFrame(rows: Int, style: GlassStyle): Map<Int, ItemStack> {
        val out = LinkedHashMap<Int, ItemStack>()
        val lastRow = rows - 1
        for (slot in 0 until rows * 9) {
            val col = slot % 9
            val row = slot / 9
            out[slot] = when {
                row == 0 || row == lastRow || col == 0 || col == 8 -> pane(style.frame)
                else -> pane(style.fill)
            }
        }
        out[0] = pane(style.corner)
        out[lastRow * 9] = pane(style.corner)
        return out
    }

    /** The empty socket used by a list cell with nothing in it. */
    fun socket(style: GlassStyle = GlassStyle.DEFAULT): ItemStack = pane(style.socket)

    /**
     * The glass a cell falls back to when an item disappears from it.
     *
     * A hidden content button becomes white filler; a hidden utility control becomes the dark return
     * pane its column is drawn from. Without this distinction, hiding a page arrow leaves a white hole
     * in an otherwise dark rail.
     */
    fun background(slot: Int, style: GlassStyle = GlassStyle.DEFAULT): ItemStack =
        pane(when (slot) {
            in CLOSE_SLOTS -> style.accent
            in BACK_CANDIDATES -> style.frame
            else -> style.socket
        })

    /** A glass pane with no name, no lore, and no tooltip frame. */
    private fun pane(material: Material): ItemStack = ItemStack(material).also { item ->
        item.itemMeta = item.itemMeta?.apply {
            displayName(net.kyori.adventure.text.Component.empty())
            lore(emptyList())
            setHideTooltip(true)
        }
    }
}
