package com.meowo.ui

import com.meowo.api.UIAPI
import com.meowo.api.UIBindings
import com.meowo.platform.MenuChrome
import com.meowo.platform.Messages
import net.kyori.adventure.text.format.NamedTextColor
import net.kyori.adventure.text.format.TextColor
import org.bukkit.Bukkit
import org.bukkit.Material
import org.bukkit.entity.Player
import org.bukkit.inventory.Inventory
import org.bukkit.inventory.ItemStack
import org.bukkit.plugin.Plugin
import taboolib.module.ui.ClickEvent
import taboolib.module.ui.buildMenu
import taboolib.module.ui.openMenu
import taboolib.module.ui.type.Chest
import taboolib.module.ui.type.PageableChest
import java.util.UUID

/**
 * The one place in the plugin that builds a menu.
 *
 * Everything else hands it data: a [UIScreen] from `ui.yml`, the elements of a list, the cells whose look
 * depends on state, and the callbacks for this screen's own buttons. That is what makes a screen editable
 * without a Kotlin change — and it is enforced, because `verifyArchitecture` fails if any other module
 * imports TabooLib's menu classes.
 *
 * ### The drawing order is the whole trick
 *
 * Scenery is painted when the inventory is **created**; everything that is not scenery — the rail, the
 * configured buttons, a page's own cells — is registered afterwards.
 *
 * That split is not cosmetic. TabooLib composes build callbacks **newest-first** (measured in
 * `ChestImpl$onBuild`: the callback registered last runs first), so the readable order "set the frame,
 * then set the buttons" is exactly backwards at runtime: the frame ran last and covered every button.
 * A real server showed a menu of nothing but glass panes, while the layout tests — which only read the
 * config — were green. Painting the scenery at inventory creation is the one point that is guaranteed
 * to come before every callback, so the buttons are never painted over.
 *
 * `onInventoryCreate` is used rather than `onBuild` because the paged menu and the plain one both
 * expose it, while their `onBuild` shapes differ.
 *
 * ### What cannot be tested here
 *
 * TabooLib needs a real server, so the order above is verified on a running one. What *is* tested without it:
 * the config model and its validation, the action grammar, and the one interpretation the renderer would
 * otherwise hide — that `@back` means "previous page" on a list (see [UIEffect]).
 */
class UIRenderer(
    private val messages: Messages,
    private val plugin: Plugin,
    private val routeVisible: (Player, String) -> Boolean,
) {

    private val sessions = mutableMapOf<UUID, Session>()

    private data class Session(
        val screen: UIScreen,
        val inventory: Inventory,
        val overrides: Map<Int, UIAPI.UIElement>,
        val bindings: UIBindings,
    )

    /**
     * Builds [screen] for [player] and opens it.
     *
     * [elements] fill [UIScreen.contentSlots] and the framework pages them. [overrides] replace the cells
     * whose content depends on state — a label that follows the session, a toggle's dye — while an overridden
     * cell keeps the config's action unless the override names another. [bindings] supply what this screen's
     * own callbacks do; [onPage] is told when a list turns a page.
     */
    fun open(
        player: Player,
        screen: UIScreen,
        elements: List<UIAPI.UIElement> = emptyList(),
        page: Int = 0,
        overrides: Map<Int, UIAPI.UIElement> = emptyMap(),
        bindings: UIBindings = UIBindings(),
        onPage: (Player, Int) -> Unit = { _, _ -> },
        titleOverride: String? = null,
        values: Map<String, String> = emptyMap(),
    ): Inventory {
        val inventory = if (screen.isList) {
            openList(player, screen, elements, page, overrides, bindings, onPage, titleOverride, values)
        } else {
            openStatic(player, screen, overrides, bindings, titleOverride, values)
        }
        sessions[player.uniqueId] = Session(screen, inventory, overrides, bindings)
        player.openMenu(inventory)
        return inventory
    }

    /**
     * Rewrites the cells whose content depends on state, leaving the window where it is.
     *
     * Reopening would also *work*, and is what the framework makes easiest, but it swaps the inventory out
     * from under the cursor: on a click whose whole point is that one crystal changed, that reads as a flash.
     */
    fun refresh(viewer: UUID, overrides: Map<Int, UIAPI.UIElement>) {
        val session = sessions[viewer] ?: return
        val player = session.inventory.viewers.filterIsInstance<Player>().firstOrNull() ?: return
        if (player.openInventory.topInventory !== session.inventory) return
        // An override carries content only; the config keeps owning the click, so a refresh cannot drop a
        // cell's action by accident.
        overrides.forEach { (slot, element) ->
            val button = session.screen.button(slot)
            val visible = if (button == null) !element.hidden else visible(player, button, element)
            val merged = button?.let { UIButtons.withActionFrom(element, it) } ?: element
            session.inventory.setItem(slot, if (visible) item(player, merged, session.screen) else null)
        }
        sessions[viewer] = session.copy(overrides = session.overrides + overrides)
    }

    /** The id of the screen [viewer] has open, or null. */
    fun openScreen(viewer: UUID): String? = sessions[viewer]?.screen?.id

    /** Forgets one player's open screen, so a session does not outlive the player. */
    fun forget(viewer: UUID) {
        sessions.remove(viewer)
    }

    /**
     * Forgets every open screen.
     *
     * The sessions map is keyed by player, so a player who leaves without the plugin noticing would keep
     * an entry forever. The service clears it on shutdown, and the quit listener clears one player's.
     */
    fun forgetAll() = sessions.clear()

    private fun openStatic(
        player: Player,
        screen: UIScreen,
        overrides: Map<Int, UIAPI.UIElement>,
        bindings: UIBindings,
        titleOverride: String?,
        values: Map<String, String>,
    ): Inventory = buildMenu<Chest>(titleOverride ?: title(player, screen)) {
        rows(screen.rows)
        handLocked(true)
        onClick(lock = true)

        if (screen.chrome) {
            // Scenery first, at creation. It must not be registered as a build callback: those run
            // newest-first, and the frame registered here would run after — and over — the buttons.
            val scenery = MenuChrome.frame(screen.rows)
            onInventoryCreate { inventory -> scenery.forEach { (slot, item) -> inventory.setItem(slot, item) } }
            defaults(player, screen).forEach { (slot, cell) -> set(slot, cell) }
        }

        screen.buttons.values.filter { visible(player, it, overrides[it.slot]) }.forEach { button ->
            // An override may replace the whole cell — the pomodoro start pillar says "resume" and *does*
            // resume while the timer is held — or only its content, leaving the config's action in place.
            // A blank action is how it says "I am only changing what this cell says".
            val element = UIButtons.withActionFrom(overrides[button.slot] ?: button.asElement(), button)
            set(button.slot, item(player, element, screen))
            onClick(button.slot) { click ->
                dispatch(player, effectOf(gestureOf(element, click), screen), bindings, click, element, -1, values)
            }
        }
        // A cell the module supplies that the config did not declare: content only, and no click — an override
        // says what a cell *shows*, not what it does.
        overrides.filterKeys { screen.button(it) == null && it in 0 until screen.rows * 9 }
            .forEach { (slot, element) -> set(slot, item(player, element, screen)) }
    }

    private fun openList(
        player: Player,
        screen: UIScreen,
        elements: List<UIAPI.UIElement>,
        page: Int,
        overrides: Map<Int, UIAPI.UIElement>,
        bindings: UIBindings,
        onPage: (Player, Int) -> Unit,
        titleOverride: String?,
        values: Map<String, String>,
    ): Inventory {
        val perPage = screen.contentSlots.size
        // The arithmetic lives in `UIPaging`, where it can be checked without a server.
        val pages = UIPaging.pages(elements.size, perPage)
        val current = UIPaging.clamp(page, pages)
        return buildMenu<PageableChest<UIAPI.UIElement>>(
            titleOverride ?: title(player, screen, "%p", pages),
        ) {
            rows(screen.rows)
            handLocked(true)
            menuLocked(true)

            if (screen.chrome) {
                // The frame and the empty list cells are scenery; see the note on the class. A list's
                // elements and its page turns are build callbacks, so the scenery has to be in place
                // before them or it paints over them.
                val scenery = buildMap {
                    putAll(MenuChrome.frame(screen.rows))
                    screen.contentSlots.forEach { put(it, MenuChrome.socket()) }
                }
                onInventoryCreate { inventory -> scenery.forEach { (slot, item) -> inventory.setItem(slot, item) } }
                defaults(player, screen).forEach { (slot, cell) -> set(slot, cell) }
            }

            slots(screen.contentSlots)
            elements { elements }
            page(current)
            onGenerate { _, element, _, slot -> item(player, overrides[slot] ?: element, screen) }
            onPageChange { viewer ->
                onPage(viewer, this.page)
                val inventory = viewer.openInventory.topInventory
                sessions[viewer.uniqueId]?.let { sessions[viewer.uniqueId] = it.copy(inventory = inventory) }
            }
            onClick { event, element ->
                // A list cell may carry three gestures. The index is the element's place in the whole list,
                // which is what a command argument needs, not the page it happens to be on.
                val index = UIPaging.index(this.page, perPage, elements.indexOf(element).coerceAtLeast(0))
                val gesture = gestureOf(element, event)
                dispatch(player, effectOf(gesture, screen), bindings, event, element, index, values)
            }

            screen.buttons.values.filter { visible(player, it, overrides[it.slot]) }.forEach { button ->
                when (effectOf(button.action, screen)) {
                    // The framework owns the turn, including whether it is available at all.
                    UIEffect.PagePrevious -> setPreviousPage(button.slot, true) { _, available ->
                        if (available || screen.layout != ScreenLayout.ATLAS) {
                            item(player, overrides[button.slot] ?: button.asElement(), screen)
                        } else MenuChrome.socket()
                    }
                    UIEffect.PageNext -> setNextPage(button.slot, true) { _, available ->
                        if (available || screen.layout != ScreenLayout.ATLAS) {
                            item(player, overrides[button.slot] ?: button.asElement(), screen)
                        } else MenuChrome.socket()
                    }
                    else -> {
                        val element = UIButtons.withActionFrom(overrides[button.slot] ?: button.asElement(), button)
                        // The readout cell says where the reader is. On a list that is the page number; a
                        // module's own readout rides along with it rather than replacing it.
                        if (screen.layout == ScreenLayout.ATLAS && button.slot == screen.statusSlot) {
                            set(button.slot) {
                                val pageLine = messages.text(player, "menu-atlas-page", this.page + 1, pages)
                                item(player, element.copy(lore = element.lore + pageLine), screen)
                            }
                        } else {
                            set(button.slot, item(player, element, screen))
                        }
                        onClick(button.slot) { click ->
                            dispatch(player, effectOf(gestureOf(element, click), screen), bindings, click, element, -1, values)
                        }
                    }
                }
            }
        }
    }

    /**
     * The rail and plinth, for the cells the config left alone.
     *
     * This is style, not screen data: every legacy Meowo menu has the same bottom row, so it is drawn even
     * when a screen's file forgets to declare it. A screen that *does* declare a rail cell keeps its own
     * wording.
     *
     * An **atlas** screen is not given one: its footer is part of the map, and a cell the map does not use
     * is glass — the frame — rather than a button the file forgot to describe.
     */
    private fun defaults(player: Player, screen: UIScreen): Map<Int, ItemStack> {
        if (screen.layout == ScreenLayout.ATLAS) return emptyMap()
        if (screen.rows != MenuChrome.ROW_RANGE.last) return emptyMap()
        val out = linkedMapOf<Int, ItemStack>()
        MenuChrome.PLINTH_SLOTS.filter { screen.button(it) == null }.forEach { slot ->
            out[slot] = MenuChrome.plinthTile(
                label(player, screen.plinthName.ifBlank { "menu-item-main-menu" }),
                listOf(label(player, screen.plinthLore.ifBlank { "menu-item-main-menu-lore" })),
            )
        }
        MenuChrome.RAIL_GLASS_SLOTS.filter { screen.button(it) == null }.forEach { slot ->
            out[slot] = MenuChrome.railTile(
                label(player, screen.railName.ifBlank { "menu-item-back-up" }),
                listOf(label(player, screen.railLore.ifBlank { "menu-item-back-up-lore" })),
            )
        }
        return out
    }

    /**
     * The window title, as text.
     *
     * A title is not an item name: TabooLib takes a String and reads its codes, so this path stays legacy
     * rather than going through a component. A list title carries its page numbers.
     */
    private fun title(player: Player, screen: UIScreen, page: String = "1", pages: Int = 1) =
        UIText.toLegacy(screen.title) { key ->
            messages.text(player, key, *if (screen.isList) arrayOf(page, pages) else emptyArray())
        }

    /**
     * Which of a cell's actions the click means.
     *
     * The rule itself lives in [UIButtons.gesture], where it can be checked without a server; this only
     * reads the two flags off the click.
     */
    private fun gestureOf(element: UIAPI.UIElement, click: ClickEvent?): String {
        val raw = click?.clickEventOrNull()
        return UIButtons.gesture(element, shift = raw?.isShiftClick == true, right = raw?.isRightClick == true)
    }

    private fun effectOf(action: String, screen: UIScreen): UIEffect = UIEffect.of(UIAction.parse(action), screen)

    private fun dispatch(
        player: Player,
        effect: UIEffect,
        bindings: UIBindings,
        click: ClickEvent?,
        element: UIAPI.UIElement? = null,
        index: Int = -1,
        values: Map<String, String> = emptyMap(),
    ) {
        if (effect == UIEffect.None || effect == UIEffect.PagePrevious || effect == UIEffect.PageNext) return
        val inventory = click?.clickEventOrNull()?.view?.topInventory
        if (inventory != null) {
            Bukkit.getScheduler().runTask(plugin, Runnable {
                if (player.isOnline && player.openInventory.topInventory === inventory) {
                    dispatch(player, effect, bindings, null, element, index, values)
                }
            })
            return
        }
        when (effect) {
            // The command may name the element it belongs to: `pomodoro start {index}`.
            is UIEffect.Command -> player.performCommand(UICommand.fill(effect.command, element, index, values))
            UIEffect.Close -> (bindings.onClose ?: { player.closeInventory() }).invoke()
            UIEffect.Back -> (bindings.onBack ?: { player.closeInventory() }).invoke()
            // Closing is the fallback: a screen that offers "main menu" without a handler should still get the
            // player out rather than leaving the click dead.
            UIEffect.MainMenu -> (bindings.onMainMenu ?: { player.performCommand("menu") }).invoke()
            UIEffect.Confirm -> bindings.onConfirm?.invoke()
            UIEffect.Cancel -> (bindings.onCancel ?: bindings.onBack)?.invoke()
            // Page turns are the framework's, and a readout does nothing at all.
            UIEffect.PagePrevious, UIEffect.PageNext, UIEffect.None -> Unit
        }
    }

    private fun label(player: Player, raw: String) =
        UIText.resolve(raw, NamedTextColor.GRAY) { key -> messages.component(player, key) }

    private fun visible(player: Player, button: UIButton, override: UIAPI.UIElement?): Boolean =
        UIButtons.visible(button, override, player::hasPermission) &&
            (button.requiresRoute?.let { routeVisible(player, it) } ?: true)

    private fun UIButton.asElement() =
        UIAPI.UIElement(icon, name, lore, action, glint, actionRight, actionShift, permission, color)


    private fun item(player: Player, element: UIAPI.UIElement, screen: UIScreen): ItemStack {
        // An unknown icon is a config error the loader catches; this fallback exists so an element a *module*
        // supplies at runtime cannot blank a cell out entirely.
        val material = Material.matchMaterial(element.icon.uppercase()) ?: Material.STONE
        return ItemStack(material).also { stack ->
            // A cell may carry its own colour, which is how a home keeps the colour its owner chose.
            val name = UIText.resolve(element.name, NamedTextColor.LIGHT_PURPLE) { messages.component(player, it) }
            stack.itemMeta = stack.itemMeta?.apply {
                // Read once: a cross-module property cannot be smart-cast.
                val colour = element.color ?: screen.atlasColor
                displayName(if (colour == null) name else name.color(TextColor.color(colour)))
                if (element.name.isBlank()) setHideTooltip(true)
                if (element.glint) setEnchantmentGlintOverride(true)
                lore(
                    element.lore.mapNotNull {
                        UIText.resolveLore(it, NamedTextColor.GRAY) { key -> messages.component(player, key) }
                    },
                )
            }
        }
    }
}
