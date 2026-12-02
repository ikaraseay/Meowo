package com.meowo.ui

import com.meowo.api.UIAPI.UIElement
import com.meowo.api.UIBindings
import com.meowo.platform.MenuChrome
import com.meowo.platform.Messages
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import net.kyori.adventure.text.format.TextColor
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer
import org.bukkit.Bukkit
import org.bukkit.Material
import org.bukkit.NamespacedKey
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.inventory.ClickType
import org.bukkit.event.inventory.InventoryClickEvent
import org.bukkit.event.inventory.InventoryCloseEvent
import org.bukkit.event.inventory.InventoryDragEvent
import org.bukkit.inventory.Inventory
import org.bukkit.inventory.ItemStack
import org.bukkit.inventory.meta.SkullMeta
import org.bukkit.persistence.PersistentDataType
import org.bukkit.plugin.Plugin
import java.util.UUID

class UIRenderer(
    private val messages: Messages,
    private val plugin: Plugin,
    private val routeVisible: (Player, String) -> Boolean,
    layout: UILayout,
    private val rateLimiter: MenuRateLimiter = MenuRateLimiter(),
) : Listener {
    private data class Cell(
        val element: UIElement,
        val index: Int = -1,
        val favorite: String? = null,
        val showFavorites: Boolean = false,
    )

    private data class BackpackPage(val screen: UIScreen, val overrides: Map<Int, UIElement>)

    private data class Session(
        val screen: UIScreen,
        val inventory: Inventory,
        val elements: List<UIElement>,
        var overrides: Map<Int, UIElement>,
        val bindings: UIBindings,
        val values: Map<String, String>,
        val onPage: (Player, Int) -> Unit,
        val titleOverride: String?,
        val page: Int,
        val cells: MutableMap<Int, Cell> = mutableMapOf(),
        val backpack: MutableMap<Int, Cell> = mutableMapOf(),
        var backpackPage: BackpackPage? = null,
        var syncBackpack: (() -> Unit)? = null,
        /** The hand item the backpack's corner shows, so a change of hand can be noticed. */
        var paintedHand: ItemStack? = null,
    )

    private val sessions = mutableMapOf<UUID, Session>()
    private val overlay = BackpackOverlay(plugin)
    private val favoritesKey = NamespacedKey(plugin, "menu-favorites")
    /** The command that puts the held item into the chat; the menu context owns what it says. */
    private val handAction = "meowo menu hand"
    /** The line the corner item wears: what clicking it does. */
    private val handHint = "menu-hand-hint"
    private val catalog = layout.screens.values.flatMap { it.buttons.values }
        .filter { it.favorite != null }.groupBy { it.favorite!! }

    fun open(
        player: Player,
        screen: UIScreen,
        elements: List<UIElement> = emptyList(),
        page: Int = 0,
        overrides: Map<Int, UIElement> = emptyMap(),
        bindings: UIBindings = UIBindings(),
        onPage: (Player, Int) -> Unit = { _, _ -> },
        titleOverride: String? = null,
        values: Map<String, String> = emptyMap(),
    ): Inventory {
        val pages = UIPaging.pages(elements.size, screen.contentSlots.size)
        val current = UIPaging.clamp(page, pages)
        val title = titleOverride ?: UIText.toLegacy(screen.title) { key ->
            if (screen.isList) messages.text(player, key, current + 1, pages) else messages.text(player, key)
        }
        val inventory = Bukkit.createInventory(null, screen.rows * 9, LegacyComponentSerializer.legacySection().deserialize(title))
        val session = Session(
            screen, inventory, elements, overrides, bindings, values, onPage, titleOverride, current,
            backpackPage = sessions[player.uniqueId]?.backpackPage?.takeIf { screen.centered },
        )
        paint(player, session)
        val view = player.openInventory(inventory)
        if (view?.topInventory == inventory) {
            sessions[player.uniqueId] = session
            paintBackpack(player, session)
        }
        return inventory
    }

    fun openBackpack(viewer: UUID, screen: UIScreen, overrides: Map<Int, UIElement>): Boolean {
        val session = sessions[viewer]?.takeIf { it.syncBackpack != null } ?: return false
        val player = Bukkit.getPlayer(viewer) ?: return false
        require(!screen.isList) { "a backpack page must be a static screen" }
        session.backpackPage = BackpackPage(screen, overrides)
        paintBackpack(player, session)
        return true
    }

    fun isShowing(viewer: UUID, screen: String): Boolean =
        sessions[viewer]?.let { it.screen.id == screen || it.backpackPage?.screen?.id == screen } == true

    fun refresh(viewer: UUID, screen: String, overrides: Map<Int, UIElement>) {
        val session = sessions[viewer] ?: return
        val player = Bukkit.getPlayer(viewer) ?: return
        if (session.screen.id == screen) {
            session.overrides = session.overrides + overrides
            paint(player, session)
        }
        val backpack = session.backpackPage
        if (backpack?.screen?.id == screen) {
            session.backpackPage = backpack.copy(overrides = backpack.overrides + overrides)
            paintBackpack(player, session)
        }
    }

    fun openScreen(viewer: UUID): String? = sessions[viewer]?.screen?.id

    fun forget(viewer: UUID) {
        sessions.remove(viewer)
    }

    fun forgetAll() {
        sessions.keys.toList().forEach { viewer -> Bukkit.getPlayer(viewer)?.closeInventory() }
        sessions.clear()
        rateLimiter.clearAll()
    }

    /** A player who leaves starts a fresh session, including their click budgets. */
    fun clearRateLimits(viewer: UUID) {
        rateLimiter.clear(viewer)
    }

    private fun paint(player: Player, session: Session) {
        val screen = session.screen
        val inventory = session.inventory
        val pages = UIPaging.pages(session.elements.size, screen.contentSlots.size)
        val cells = session.cells
        cells.clear()
        inventory.clear()
        if (screen.chrome) {
            MenuChrome.frame(screen.rows).forEach { (slot, pane) -> inventory.setItem(slot, pane) }
            if (screen.rows == MenuChrome.ROW_RANGE.last) {
                MenuChrome.BACK_CANDIDATES.forEach { cells[it] = Cell(UIElement("GRAY_STAINED_GLASS_PANE", "", action = "@back")) }
                MenuChrome.CLOSE_SLOTS.forEach { cells[it] = Cell(UIElement("PINK_STAINED_GLASS_PANE", "", action = "@close")) }
            }
        }

        // ── the three kinds of cell ─────────────────────────────────────────────────────────
        //
        // A screen is drawn in three layers, and each layer has its own rule:
        //
        // - **content** fills the white rectangle, symmetrically (see `MenuChrome.centeredSlots`);
        // - **function keys** live on the gray rails and the gray bottom row, in mirror pairs;
        // - the **readout** sits on the panel's axis, between the two page arrows.
        //
        // Nothing else is allowed to move: the navigation spine and the page arrows keep the slots
        // the shell gives them.
        val visibleContent = mutableListOf<Cell>()
        val controls = linkedMapOf<Int, Cell>()
        var readout: Cell? = null
        val usePageRail = screen.centered && screen.isList
        val reservedCells = buildSet {
            add(screen.statusSlot)
            if (usePageRail) {
                add(MenuChrome.PREVIOUS_PAGE_SLOT)
                add(MenuChrome.NEXT_PAGE_SLOT)
            }
        }
        fun place(slot: Int, cell: Cell) {
            if (screen.centered && slot !in MenuChrome.NAV_SLOTS) visibleContent += cell
            else cells[slot] = cell
        }

        screen.buttons.values.forEach { button ->
            if (button.isOldGenderChoice(screen)) return@forEach
            if (screen.centered && button.isOldMenuControl()) return@forEach
            val override = session.overrides[button.slot]
            if (!visible(player, button, override)) return@forEach
            val element = UIButtons.withActionFrom(override ?: button.element(), button)
            val effect = effectOf(element.action, screen)
            val shown = if (screen.isList && screen.layout == ScreenLayout.ATLAS && button.slot == screen.statusSlot) {
                element.copy(lore = element.lore + messages.text(player, "menu-atlas-page", session.page + 1, pages))
            } else element
            val pageSlot = if (usePageRail) when {
                effect == UIEffect.PagePrevious -> MenuChrome.PREVIOUS_PAGE_SLOT
                effect == UIEffect.PageNext -> MenuChrome.NEXT_PAGE_SLOT
                else -> null
            } else null
            val cell = Cell(shown, favorite = button.favorite)
            if (pageSlot != null) {
                val unavailable = effect == UIEffect.PagePrevious && session.page == 0 ||
                    effect == UIEffect.PageNext && session.page + 1 >= pages
                if (!unavailable) cells[pageSlot] = cell
                else if (pages > 1) cells[pageSlot] = Cell(UIElement("WHITE_STAINED_GLASS_PANE", ""))
            } else if (button.slot == screen.statusSlot) readout = cell
            else if (screen.centered && button.slot in screen.controlSlots) controls[button.slot] = cell
            else place(button.slot, cell)
        }

        // The readout keeps the cell on the panel's axis; the function keys are laid out in the
        // mirror pairs of the gray frame, in the order the file lists them.
        readout?.let { cells[screen.statusSlot] = it }
        val orderedControls = screen.controlSlots.mapNotNull { controls[it] }
        val toolbarSlots = MenuChrome.controlSlots(orderedControls.size, usePageRail)
        toolbarSlots.zip(orderedControls).forEach { (slot, cell) -> cells[slot] = cell }

        session.overrides.forEach { (slot, element) ->
            if (slot in 0 until inventory.size && screen.button(slot) == null && slot !in screen.contentSlots &&
                !element.hidden && (element.permission.isBlank() || player.hasPermission(element.permission))
            ) place(slot, Cell(element.copy(action = "", actionRight = null, actionShift = null)))
        }
        val first = session.page * screen.contentSlots.size
        val slots = screen.contentSlots
        val listCells = session.elements.drop(first).take(slots.size).mapIndexedNotNull { offset, entry ->
            val slot = slots[offset]
            if (slot in cells) return@mapIndexedNotNull null
            val shown = session.overrides[slot]?.takeIf { screen.button(slot) == null } ?: entry
            if (!shown.hidden && (shown.permission.isBlank() || player.hasPermission(shown.permission))) {
                slot to Cell(shown.copy(action = entry.action, actionShift = entry.actionShift, actionRight = entry.actionRight), first + offset)
            } else null
        }
        if (screen.centered && slots == MenuChrome.CONTENT_SLOTS) {
            MenuChrome.centeredSlots(listCells.size, slots).zip(listCells).forEach { (slot, entry) -> cells[slot] = entry.second }
        } else cells.putAll(listCells)
        val contentSlots = if (screen.isList) {
            MenuChrome.CONTENT_SLOTS.filterNot(cells::containsKey)
        } else MenuChrome.centeredSlots(visibleContent.size, MenuChrome.CONTENT_SLOTS)
        val overflow = MenuChrome.UTILITY_SLOTS + MenuChrome.BACK_SLOTS + MenuChrome.FUNCTION_COLUMN
        val reserved = reservedCells + toolbarSlots
        visibleContent.zip(contentSlots + overflow.filterNot(reserved::contains)).forEach { (cell, slot) -> cells[slot] = cell }
        val section = session.values["section"]
        if (screen.centered && screen.rows == MenuChrome.ROW_RANGE.last && section != null &&
            player.hasPermission("meowo.chat.use") && routeVisible(player, "menu") && routeVisible(player, "mail")
        ) {
            val destination = if (screen.isList) "$section ${session.page + 1}" else section
            cells[MenuChrome.SHARE_SLOT] = Cell(
                UIElement("ENDER_EYE", "menu-item-share", listOf("menu-item-share-lore"), "meowo menu share $destination"),
            )
        }
        cells.forEach { (slot, cell) -> inventory.setItem(slot, item(player, cell, screen)) }
    }

    private fun favorites(player: Player): List<String> =
        player.persistentDataContainer.get(favoritesKey, PersistentDataType.STRING)
            ?.lineSequence()?.filter(String::isNotBlank)?.distinct()?.take(MenuChrome.FAVORITE_SLOTS.size)?.toList().orEmpty()

    private fun paintBackpack(player: Player, session: Session) {
        if (!session.screen.centered) return
        val panes = MenuChrome.backpack().toMutableList()
        val buttons = session.backpack
        val page = session.backpackPage
        buttons.clear()
        panes.forEachIndexed { slot, pane ->
            val action = when (pane.type) {
                Material.GRAY_STAINED_GLASS_PANE -> "@back"
                Material.PINK_STAINED_GLASS_PANE -> "@close"
                else -> return@forEachIndexed
            }
            buttons[slot] = Cell(UIElement(pane.type.name, "", action = action), showFavorites = page != null && action == "@back")
        }
        fun place(slot: Int, cell: Cell, screen: UIScreen = session.screen) {
            buttons[slot] = cell
            panes[slot] = item(player, cell, screen, inBackpack = true)
        }
        val favoritesLore = listOf("menu-favorites-hint", if (page == null) "menu-nav-current" else "menu-nav-open")
        place(MenuChrome.BACKPACK_FAVORITES_SLOT, Cell(UIElement("NETHER_STAR", "menu-favorites", favoritesLore, glint = page == null), showFavorites = page != null))
        if (routeVisible(player, "menu")) {
            // The player's own record. The mailbox is inside it, one click further in.
            val profileCurrent = page?.screen?.id == "menu-profile"
            place(MenuChrome.BACKPACK_PROFILE_SLOT, Cell(UIElement(
                "BOOK", "menu-section-profile",
                listOf("menu-section-profile-lore", if (profileCurrent) "menu-nav-current" else "menu-nav-open"),
                if (profileCurrent) "@none" else "meowo menu profile", glint = profileCurrent, color = 0x9EE3DA,
            )))
            val current = page?.screen?.id == "menu-settings"
            place(MenuChrome.BACKPACK_SETTINGS_SLOT, Cell(UIElement(
                "COMPARATOR", "menu-section-settings",
                listOf("menu-section-settings-lore", if (current) "menu-nav-current" else "menu-nav-open"),
                if (current) "@none" else "meowo menu settings", glint = current, color = 0xEDAFB9,
            )))
        }
        if (page == null) {
            val saved = favorites(player)
            val slots = MenuChrome.centeredSlots(saved.size, MenuChrome.BACKPACK_CONTENT_SLOTS) + MenuChrome.BACKPACK_OVERFLOW_SLOTS
            saved.zip(slots).forEach { (id, slot) ->
                val button = catalog[id]?.firstOrNull { visible(player, it, null) }
                val element = button?.element() ?: UIElement("PAPER", "menu-favorite-unavailable", listOf("§7$id"))
                place(slot, Cell(element.copy(actionRight = null, actionShift = null), favorite = id))
            }
        } else {
            val items = page.screen.buttons.values.asSequence()
                .filter { it.slot !in MenuChrome.NAV_SLOTS && !it.isOldMenuControl() && !it.isOldGenderChoice(page.screen) }
                .mapNotNull { button ->
                    val override = page.overrides[button.slot]
                    if (visible(player, button, override)) UIButtons.withActionFrom(override ?: button.element(), button) else null
                }
                .toList()
            val slots = MenuChrome.centeredSlots(items.size, MenuChrome.BACKPACK_CONTENT_SLOTS) + MenuChrome.BACKPACK_OVERFLOW_SLOTS
            items.zip(slots)
                .forEach { (element, slot) -> place(slot, Cell(element), page.screen) }
        }
        paintHand(player, session, panes)
        session.syncBackpack = overlay.attach(player, session.inventory.size, panes)
    }

    /**
     * The bottom-right corner of the backpack shows what the player is holding.
     *
     * The item itself — icon, amount and all — rather than a picture of it: the corner is a
     * **showcase**, and a showcase that lied about the stack size would be worse than none. Clicking
     * it puts the item and its lore in the chat, the way sharing a page does.
     *
     * An empty hand leaves the pink pane where it was, because that pane is still the way out of
     * the menu and a menu that cannot be closed is a trap.
     */
    private fun paintHand(player: Player, session: Session, panes: MutableList<ItemStack>) {
        val hand = handItem(player)
        if (hand == null) {
            session.paintedHand = null
            return
        }
        val slot = MenuChrome.BACKPACK_HAND_SLOT
        session.backpack[slot] = Cell(UIElement(hand.type.name, "", action = handAction))
        panes[slot] = withHint(player, hand)
        session.paintedHand = hand.clone()
    }

    /**
     * The corner item wears one extra line: what a click on it does.
     *
     * The item is the player's own, so its lore is the player's own too — and a cell that looks
     * like an ordinary stack would read as "this is just the item", with nothing to say that
     * clicking it puts it on the screen for everyone else. One line of dark gray, below the
     * player's own lore, so it never hides what the item actually says.
     */
    internal fun withHint(player: Player, hand: ItemStack): ItemStack {
        return applyHint(hand, messages.component(player, handHint))
    }

    /**
     * The same, with the line already in hand.
     *
     * Split so the shape of the change can be tested without a language bundle: the line is the
     * only thing this adds, and the line is a string.
     */
    internal fun applyHint(hand: ItemStack, hint: Component): ItemStack {
        val shown = hand.clone()
        val meta = shown.itemMeta ?: return shown
        // Paper's `lore()` takes components; the `lore` property would be the legacy strings.
        meta.lore(meta.lore().orEmpty() + hint)
        shown.itemMeta = meta
        return shown
    }

    /**
     * The item the corner shows: the stack in the player's hand, or nothing.
     *
     * The **stack** rather than a picture of it, so the amount on the corner is the amount in the
     * hand. A showcase that lied about the stack size would be worse than none.
     */
    internal fun handItem(player: Player): ItemStack? =
        player.inventory.itemInMainHand.takeIf { it.type != Material.AIR }?.clone()

    /**
     * Repaints the backpack of every open menu whose hand item changed.
     *
     * A player can scroll their hotbar with a menu open, so the corner would otherwise show the
     * item they were holding when the menu opened.
     */
    fun refreshHands() {
        sessions.forEach { (viewer, session) ->
            val player = Bukkit.getPlayer(viewer) ?: return@forEach
            if (!session.screen.centered) return@forEach
            val hand = handItem(player)
            val painted = session.paintedHand
            val unchanged = when {
                painted == null -> hand == null
                hand == null -> false
                else -> painted.isSimilar(hand)
            }
            if (unchanged) return@forEach
            paintBackpack(player, session)
        }
    }

    private fun toggleFavorite(player: Player, session: Session, id: String, remove: Boolean) {
        val values = favorites(player).toMutableList()
        if (!values.remove(id) && !remove) {
            if (values.size == MenuChrome.FAVORITE_SLOTS.size) {
                messages.send(player, "menu-favorites-full")
                return
            }
            values.add(id)
        }
        player.persistentDataContainer.set(favoritesKey, PersistentDataType.STRING, values.joinToString("\n"))
        paint(player, session)
        paintBackpack(player, session)
    }

    @EventHandler(priority = EventPriority.LOWEST)
    fun click(event: InventoryClickEvent) {
        val player = event.whoClicked as? Player ?: return
        val session = sessions[player.uniqueId]?.takeIf { it.inventory == event.view.topInventory } ?: return
        val alreadyCancelled = event.isCancelled
        event.isCancelled = true
        if (alreadyCancelled) return
        val fromBackpack = event.rawSlot >= session.inventory.size
        val cell = if (fromBackpack) {
            if (session.syncBackpack == null) return
            session.backpack[event.rawSlot - session.inventory.size]
        } else session.cells[event.rawSlot]
        Bukkit.getScheduler().runTask(plugin, Runnable {
            if (sessions[player.uniqueId] !== session) return@Runnable
            if (fromBackpack && session.backpack[event.rawSlot - session.inventory.size] !== cell) return@Runnable
            if (session.screen.centered && event.click == ClickType.SHIFT_RIGHT) {
                if (cell?.favorite != null) toggleFavorite(player, session, cell.favorite, fromBackpack)
                else session.syncBackpack?.invoke()
                return@Runnable
            }
            if (cell != null && event.click in listOf(ClickType.LEFT, ClickType.RIGHT, ClickType.SHIFT_LEFT, ClickType.SHIFT_RIGHT) &&
                (!fromBackpack || cell.favorite == null || event.click == ClickType.LEFT)
            ) dispatch(player, session, cell, event.click)
            if (sessions[player.uniqueId] === session && (fromBackpack || event.isShiftClick)) session.syncBackpack?.invoke()
        })
    }

    @EventHandler(priority = EventPriority.LOWEST)
    fun drag(event: InventoryDragEvent) {
        val session = sessions[event.whoClicked.uniqueId] ?: return
        if (session.inventory != event.view.topInventory) return
        event.isCancelled = true
        Bukkit.getScheduler().runTask(plugin, Runnable {
            if (sessions[event.whoClicked.uniqueId] === session) session.syncBackpack?.invoke()
        })
    }

    @EventHandler
    fun close(event: InventoryCloseEvent) {
        val player = event.player as? Player ?: return
        val session = sessions[player.uniqueId]?.takeIf { it.inventory == event.view.topInventory } ?: return
        forget(player.uniqueId)
        if (session.syncBackpack != null && plugin.isEnabled) {
            Bukkit.getScheduler().runTask(plugin, Runnable {
                if (player.isOnline && sessions[player.uniqueId] == null) player.updateInventory()
            })
        }
    }

    private fun dispatch(player: Player, session: Session, cell: Cell, click: ClickType) {
        if (cell.showFavorites) {
            session.backpackPage = null
            paintBackpack(player, session)
            return
        }
        val element = cell.element
        val action = UIButtons.gesture(element, click.isShiftClick, click.isRightClick)
        val bindings = session.bindings
        when (val effect = effectOf(action, session.screen)) {
            is UIEffect.Command -> {
                val command = UICommand.fill(effect.command, element, cell.index, session.values)
                val verdict = if (player.hasPermission(RATE_LIMIT_BYPASS)) {
                    MenuRateLimiter.Verdict.Allowed
                } else rateLimiter.attempt(player.uniqueId, command)
                when (verdict) {
                    MenuRateLimiter.Verdict.Allowed -> player.performCommand(command)
                    is MenuRateLimiter.Verdict.Blocked -> if (verdict.notify) {
                        messages.send(player, "menu-action-cooldown")
                    }
                }
            }
            UIEffect.Close -> (bindings.onClose ?: player::closeInventory).invoke()
            UIEffect.Back -> (bindings.onBack ?: player::closeInventory).invoke()
            UIEffect.MainMenu -> (bindings.onMainMenu ?: { player.performCommand("menu") }).invoke()
            UIEffect.Confirm -> bindings.onConfirm?.invoke()
            UIEffect.Cancel -> (bindings.onCancel ?: bindings.onBack)?.invoke()
            UIEffect.PagePrevious, UIEffect.PageNext -> {
                val pages = UIPaging.pages(session.elements.size, session.screen.contentSlots.size)
                val next = UIPaging.clamp(session.page + if (effect == UIEffect.PageNext) 1 else -1, pages)
                if (next == session.page) return
                session.onPage(player, next)
                open(player, session.screen, session.elements, next, session.overrides, bindings, session.onPage, session.titleOverride, session.values)
            }
            UIEffect.None -> Unit
        }
    }

    private fun effectOf(action: String, screen: UIScreen): UIEffect =
        if (action.isBlank()) UIEffect.None else UIEffect.of(UIAction.parse(action), screen)

    private fun visible(player: Player, button: UIButton, override: UIElement?): Boolean =
        UIButtons.visible(button, override, player::hasPermission) &&
            (button.requiresRoute?.let { routeVisible(player, it) } ?: true)

    private fun UIButton.element() = UIElement(icon, name, lore, action, glint, actionRight, actionShift, permission, color)

    private fun UIButton.isOldMenuControl(): Boolean = when (slot) {
        10 -> action == "meowo menu mail"
        36 -> name == "menu-section-settings"
        37 -> icon == "PINK_STAINED_GLASS_PANE" && action == "@close"
        else -> false
    }

    private fun UIButton.isOldGenderChoice(screen: UIScreen): Boolean = screen.id == "menu-settings" &&
        (slot == 23 && name == "menu-gender-female" && action == "meowo menu gender female" ||
            slot == 25 && name == "menu-gender-none" && action == "meowo menu gender none")

    private companion object {
        /** Operators keep the old, unthrottled behaviour for testing and configuration work. */
        const val RATE_LIMIT_BYPASS = "meowo.admin"
    }

    private fun item(player: Player, cell: Cell, screen: UIScreen, inBackpack: Boolean = false): ItemStack {
        val element = cell.element
        val material = Material.matchMaterial(element.icon.uppercase()) ?: Material.STONE
        val stack = ItemStack(material)
        stack.editMeta { meta ->
            if (element.name.isBlank()) {
                meta.setHideTooltip(true)
            } else {
                val name = UIText.resolve(element.name, NamedTextColor.LIGHT_PURPLE) { messages.component(player, it) }
                val color = element.color ?: screen.atlasColor
                meta.displayName(if (color == null) name else name.color(TextColor.color(color)))
                val pinned = cell.favorite != null && cell.favorite in favorites(player)
                if (element.glint || pinned) meta.setEnchantmentGlintOverride(true)
                val lines = if (cell.favorite == null || !screen.centered) element.lore else {
                    element.lore + if (inBackpack || pinned) "menu-favorite-remove" else "menu-favorite-add"
                }
                meta.lore(lines.mapNotNull { UIText.resolveLore(it, NamedTextColor.GRAY) { key -> messages.component(player, key) } })
            }
        }
        if (material == Material.PLAYER_HEAD) {
            element.skullOwner?.let { owner ->
                stack.itemMeta = (stack.itemMeta as? SkullMeta)?.apply {
                    setOwningPlayer(Bukkit.getOfflinePlayer(owner))
                }
            }
        }
        return stack
    }
}
