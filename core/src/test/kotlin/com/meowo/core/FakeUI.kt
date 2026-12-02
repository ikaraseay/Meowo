package com.meowo.core

import com.meowo.api.UIAPI
import com.meowo.api.UIBindings
import com.meowo.platform.MenuChrome
import com.meowo.platform.Messages
import com.meowo.ui.UIButton
import com.meowo.ui.UIButtons
import com.meowo.ui.UICommand
import com.meowo.ui.UILoader
import com.meowo.ui.UIPaging
import com.meowo.ui.ScreenLayout
import com.meowo.ui.UIScreen
import com.meowo.ui.UIText
import net.kyori.adventure.text.format.NamedTextColor
import org.bukkit.Bukkit
import org.bukkit.Material
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemStack
import java.util.UUID

/**
 * A stand-in for the UI service that records what a context asked for, and draws it.
 *
 * Named for what it is. It replaced a test-only *mirror* of the old TabooLib adapter — a second copy of the
 * layout that had to be kept in step by hand, and did not stay in step.
 *
 * The production renderer needs a real server (TabooLib), so a test cannot use it — but it still has to know
 * what a screen would look like, because the questions worth asking are things like "does empty glass go back" and
 * "does the start pillar say *resume* while the timer is held".
 *
 * So this draws from the **shipped `ui.yml`**, the same file the renderer reads, plus the overrides and
 * elements the context supplies. That is the important difference from the mirror it replaces: the layout is
 * never restated here, so it cannot drift from the config — a screen that moves a cell moves it for both.
 * The drawing order matches the renderer's (chrome, then buttons) for the same reason.
 *
 * Clicks are dispatched the way the renderer dispatches them: a `@`-action through the bindings, anything
 * else as a command, with `{index}`/`{name}` filled from the element that was clicked.
 */
class FakeUI(private val messages: Messages) : UIAPI {

    /** A cell as drawn: the item, and the action each gesture would run. */
    class Cell(val item: ItemStack, val action: String, val right: String?, val shift: String?)

    class Page(val title: String, val rows: Int, val buttons: Map<Int, Cell>)

    var page: Page? = null
    var opens = 0
    var refreshes = 0
    var elements: List<UIAPI.UIElement> = emptyList()
    var lastScreen: String? = null

    /**
     * Where the list's cells were drawn, in the order they were handed over.
     *
     * A test that wants "the second preset" asks for it by position rather than by a slot number:
     * the number is the renderer's arithmetic, and the arithmetic has its own test.
     */
    val drawnListSlots: List<Int> get() = listSlots

    /** The slot whose name contains [fragment], or -1 when no cell says it. */
    fun slotNamed(fragment: String): Int =
        page?.buttons?.entries?.firstOrNull { (_, cell) ->
            val name = cell.item.itemMeta?.displayName()
            name != null && net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
                .plainText().serialize(name).contains(fragment)
        }?.key ?: -1

    /** The slot whose item is of [material], or -1 when no cell shows it. */
    fun slotWith(material: Material): Int =
        page?.buttons?.entries?.firstOrNull { (_, cell) -> cell.item.type == material }?.key ?: -1

    /**
     * How a command action is run.
     *
     * The production renderer calls `player.performCommand`, but MockBukkit's dispatch adds the alias prefix a
     * second time, so the tests route through the same `CommandRouter` path they use for typed commands. The
     * point being tested is which command a cell names, not Bukkit's argument splitting.
     *
     * The **viewer** is handed over as well, because that is who the renderer runs the command as: a cell
     * that belongs to one player must not be answered on another player's behalf. A double that always
     * answered as the same player would quietly turn every second player's click into the first player's.
     */
    var dispatch: (UUID, String) -> Unit = { _, _ -> }

    /** The per-open values the renderer would fill into commands. */
    private var values: Map<String, String> = emptyMap()

    private val layout = UILoader.load(javaClass.getResourceAsStream("/ui.yml")!!, null)
    private var bindings = UIBindings()
    private var overrides: Map<Int, UIAPI.UIElement> = emptyMap()
    private var current: UIScreen? = null
    private var titleOverride: String? = null

    override fun open(
        viewer: UUID,
        screen: String,
        overrides: Map<Int, UIAPI.UIElement>,
        bindings: UIBindings,
        title: String?,
        values: Map<String, String>,
    ) {
        opens++
        this.viewer = viewer
        this.bindings = bindings
        this.overrides = overrides
        this.elements = emptyList()
        this.titleOverride = title
        this.values = values
        draw(screen)
    }

    override fun openList(
        viewer: UUID,
        screen: String,
        elements: List<UIAPI.UIElement>,
        page: Int,
        overrides: Map<Int, UIAPI.UIElement>,
        bindings: UIBindings,
        values: Map<String, String>,
    ) {
        opens++
        this.viewer = viewer
        this.bindings = bindings
        this.overrides = overrides
        this.elements = elements
        this.titleOverride = null
        this.values = values
        draw(screen, page.coerceAtLeast(0))
    }

    override fun refresh(viewer: UUID, screen: String, overrides: Map<Int, UIAPI.UIElement>) {
        if (this.viewer != viewer || current?.id != screen) return
        refreshes++
        // A repaint rewrites cells of the menu already open, so the screen and title stay as they were.
        this.overrides = this.overrides + overrides
        draw(screen, lastPage)
    }

    override fun confirm(viewer: UUID, title: String, detail: String, onYes: () -> Unit, onNo: () -> Unit) {
        opens++
        this.viewer = viewer
        this.bindings = UIBindings(onConfirm = onYes, onCancel = onNo, onBack = onNo)
        val confirmScreen = layout.require(CONFIRM)
        this.overrides = confirmScreen.buttons.values.filter { button ->
            button.action in setOf("@confirm", "@cancel") ||
                (confirmScreen.layout == ScreenLayout.ATLAS && button.slot == confirmScreen.landmarkSlot)
        }.associate { button ->
            val isLandmark = button.slot == confirmScreen.landmarkSlot && confirmScreen.layout == ScreenLayout.ATLAS
            val name = if (isLandmark) title else button.name
            button.slot to UIAPI.UIElement(button.icon, name, listOf(detail) + button.lore, button.action, button.glint)
        }
        this.titleOverride = title
        this.elements = emptyList()
        draw(CONFIRM)
    }

    /**
     * Performs a click the way the renderer would.
     *
     * The gesture rule is [UIButtons.gesture]'s, not a copy of it: shift wins over right, so a shift+right
     * click still counts as the shift gesture. It used to be written out here, and a second copy of one
     * rule is one rule too many.
     */
    fun click(slot: Int, right: Boolean = false, shift: Boolean = false) {
        val cell = page?.buttons?.get(slot) ?: return
        val action = UIButtons.gesture(
            UIAPI.UIElement(icon = "STONE", name = "", lore = emptyList(), action = cell.action,
                actionRight = cell.right, actionShift = cell.shift),
            shift = shift,
            right = right,
        )
        // Nothing to run: a pane is not a button, and an empty command would be sent to the
        // router as if the player had typed it.
        if (action.isBlank()) return
        val element = elementAt(slot)
        if (action.startsWith("@")) {
            when (action) {
                "@close" -> bindings.onClose?.invoke()
                "@back" -> bindings.onBack?.invoke()
                "@main-menu" -> bindings.onMainMenu?.invoke() ?: viewer?.let { dispatch(it, "menu") }
                "@confirm" -> bindings.onConfirm?.invoke()
                "@cancel" -> bindings.onCancel?.invoke()
                "@page-previous", "@page-next" -> current?.let { screen ->
                    val pages = UIPaging.pages(elements.size, screen.contentSlots.size)
                    val step = if (action == "@page-previous") -1 else 1
                    draw(screen.id, UIPaging.clamp(lastPage + step, pages))
                }
            }
            return
        }
        dispatch(viewer ?: return, UICommand.fill(action, element, elementIndex(slot), values))
    }

    private fun elementIndex(slot: Int): Int {
        val position = listSlots.indexOf(slot)
        if (position < 0) return -1
        val perPage = current?.contentSlots?.size ?: return -1
        return UIPaging.index(lastPage, perPage, position)
    }

    private var lastPage = 0

    /** Where the list's elements were drawn, in the order they were handed over. */
    private var listSlots: List<Int> = emptyList()

    /** Whose screen this is: the viewer's language decides the wording. */
    private var viewer: java.util.UUID? = null

    private fun elementAt(slot: Int): UIAPI.UIElement? {
        val position = listSlots.indexOf(slot)
        if (position < 0) return null
        val perPage = current?.contentSlots?.size ?: return null
        return elements.getOrNull(UIPaging.index(lastPage, perPage, position))
    }

    // ── drawing ──────────────────────────────────────────────────────────────────────────────

    private fun draw(screenId: String, pageNumber: Int = 0) {
        val screen = layout.require(screenId)
        // The language of the player who is looking, not the server default: the renderer resolves every
        // line per player, and a test asserting an English client's title needs the same.
        val viewer = this.viewer?.let { Bukkit.getPlayer(it) }
        current = screen
        lastPage = pageNumber
        lastScreen = screenId

        val cells = linkedMapOf<Int, Cell>()
        if (screen.chrome) {
            MenuChrome.frame(screen.rows).forEach { (slot, chrome) -> cells[slot] = Cell(chrome, "", null, null) }
        }
        // The chrome is **paint**, not content: a list cell is drawn over it rather than being
        // kept out of it. The cells that own their slot are tracked apart, so a recipe is never
        // kept out of the white area by the pane underneath it.
        val owned = mutableSetOf<Int>()

        // A cell the module hid is not drawn at all, exactly as the renderer decides it: the slot goes
        // back to the chrome rather than showing a button whose only answer would be "no permission".
        val pages = UIPaging.pages(elements.size, screen.contentSlots.size)
        val controls = linkedMapOf<Int, Cell>()
        val content = mutableListOf<Cell>()
        var readout: Cell? = null
        screen.buttons.values.filter { visible(button = it, override = overrides[it.slot], viewer = viewer) }.forEach { button ->
            val shown = overrides[button.slot] ?: UIAPI.UIElement(
                button.icon, button.name, button.lore, button.action, button.glint, button.actionRight, button.actionShift,
            )
            // The override replaces the cell's *content*; a blank action means "I am only changing what this
            // cell says", so the config's action stays in place. That merge is [UIButtons.withActionFrom]'s,
            // the same one the renderer uses — dropping it would leave a cell that looks clickable and does
            // nothing, and a second copy of the rule is a second thing to get wrong.
            if (button.action == "@page-previous" && pageNumber == 0) return@forEach
            if (button.action == "@page-next" && pageNumber + 1 >= pages) return@forEach
            val element = UIButtons.withActionFrom(shown, button)
            val merged = if (screen.isList && screen.layout == ScreenLayout.ATLAS && button.slot == screen.statusSlot) {
                element.copy(lore = element.lore + messages.text(viewer, "menu-atlas-page", pageNumber + 1, pages))
            } else element
            val cell = Cell(
                item(merged, viewer),
                merged.action,
                merged.actionRight,
                merged.actionShift,
            )
            when {
                // The navigation spine keeps the slots the shell gives it.
                button.slot in MenuChrome.NAV_SLOTS -> { cells[button.slot] = cell; owned += button.slot }
                // The readout sits on the panel's axis.
                button.slot == screen.statusSlot -> readout = cell
                // A function key goes to the gray frame, in mirror pairs.
                button.slot in screen.controlSlots -> controls[button.slot] = cell
                // Everything else is content, and content is centred on the white area.
                else -> content += cell
            }
        }
        readout?.let { cells[screen.statusSlot] = it; owned += screen.statusSlot }
        val ordered = screen.controlSlots.mapNotNull { controls[it] }
        MenuChrome.controlSlots(ordered.size, screen.isList).zip(ordered).forEach { (slot, cell) ->
            cells[slot] = cell
            owned += slot
        }
        // A cell the context supplies that the config did not declare: content only, no click.
        overrides.filterKeys { screen.button(it) == null && it !in screen.contentSlots }.forEach { (slot, element) ->
            cells[slot] = Cell(item(element, viewer), "", null, null)
            owned += slot
        }

        // The list fills the white area, symmetrically, exactly as the renderer lays it out: the
        // double has to place a list the way the server does, or a test that clicks "the second
        // preset" would be clicking a cell the player never sees.
        val perPage = screen.contentSlots.size
        val pageElements = if (screen.isList) elements.drop(pageNumber * perPage).take(perPage) else emptyList()
        val free = if (screen.isList) {
            pageElements.mapIndexedNotNull { offset, entry ->
                val slot = screen.contentSlots[offset]
                if (slot in owned) null else slot to entry
            }
        } else emptyList()
        val slots = when {
            !screen.isList -> emptyList()
            screen.centered && screen.contentSlots == MenuChrome.CONTENT_SLOTS ->
                MenuChrome.centeredSlots(free.size, screen.contentSlots)
            else -> free.map { it.first }
        }
        listSlots = slots
        free.forEachIndexed { offset, (slot, entry) ->
            val shown = overrides[slot] ?: entry
            cells[slots[offset]] = Cell(item(shown, viewer), entry.action, entry.actionRight, entry.actionShift)
        }

        // The static cells are content too: they take what the list left, centred on the white area.
        if (content.isNotEmpty()) {
            val free2 = if (screen.isList) {
                MenuChrome.CONTENT_SLOTS.filterNot { it in owned || it in listSlots }
            } else {
                MenuChrome.centeredSlots(content.size, MenuChrome.CONTENT_SLOTS)
            }
            content.zip(free2).forEach { (cell, slot) -> cells[slot] = cell }
        }

        if (screen.chrome && screen.rows == MenuChrome.ROW_RANGE.last) {
            // A cell that owns its slot keeps it: the function keys were moved onto the gray frame,
            // and the frame's "go back" must not land on top of them.
            MenuChrome.BACK_CANDIDATES.filter { it !in owned }.forEach { slot ->
                cells[slot]?.let { cell -> cells[slot] = Cell(cell.item, "@back", cell.right, cell.shift) }
            }
            MenuChrome.CLOSE_SLOTS.filter { it !in owned }.forEach { slot ->
                cells[slot]?.let { cell -> cells[slot] = Cell(cell.item, "@close", cell.right, cell.shift) }
            }
        }

        // A list's title carries its page numbers, exactly as the renderer passes them. Only a list has
        // content slots to divide by, so the maths stays inside that branch.
        val title = titleOverride ?: UIText.toLegacy(screen.title) { key ->
            if (!screen.isList) {
                messages.text(viewer, key)
            } else {
                val per = screen.contentSlots.size
                val pages = UIPaging.pages(elements.size, per)
                messages.text(viewer, key, pageNumber + 1, pages)
            }
        }
        page = Page(title, screen.rows, cells)
    }

    /**
     * Whether a cell is drawn, as the renderer decides it.
     *
     * The rule is [UIButtons.visible]'s — the production one, not a copy of it. A cell the module **hid**
     * is not drawn at all, and a cell that names a permission is drawn only for a player who has it. The
     * permission check is what makes "everyone may use this by default" a claim the tests can check
     * rather than a claim in a comment.
     */
    private fun visible(button: UIButton, override: UIAPI.UIElement?, viewer: Player?): Boolean =
        UIButtons.visible(button, override) { node -> viewer?.hasPermission(node) == true }

    private fun item(element: UIAPI.UIElement, viewer: Player?): ItemStack = ItemStack(
        Material.matchMaterial(element.icon.uppercase()) ?: Material.STONE,
    ).also { stack ->
        stack.itemMeta = stack.itemMeta?.apply {
            displayName(UIText.resolve(element.name, NamedTextColor.LIGHT_PURPLE) { messages.component(viewer, it) })
            lore(
                element.lore.mapNotNull {
                    UIText.resolveLore(it, NamedTextColor.GRAY) { key -> messages.component(viewer, key) }
                },
            )
        }
    }

    private companion object {
        const val CONFIRM = "confirm"
    }
}
