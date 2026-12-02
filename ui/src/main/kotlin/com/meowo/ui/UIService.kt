package com.meowo.ui

import com.meowo.api.UIAPI
import com.meowo.api.UIBindings
import com.meowo.platform.PlatformHost
import org.bukkit.Bukkit
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.HandlerList
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerQuitEvent

/**
 * The `UIAPI` service: resolves a viewer, keeps the layout, and hands the work to [UIRenderer].
 *
 * This is the seam a module calls. It takes a [java.util.UUID] rather than a `Player` because the `api`
 * module is a pure module — it may not import Bukkit — and that constraint turns out to be useful anyway:
 * a caller cannot accidentally hold a stale `Player`, and everything happens on the main thread because
 * menus must.
 *
 * Paging state lives here rather than in the renderer: the renderer rebuilds a window from scratch, while
 * "which page was this player on" has to outlive one open so a `@back` from a detail view returns to the
 * page the player was reading.
 *
 * ### Where "back" goes
 *
 * The service keeps the way a reader came: every screen that is opened is remembered, with the cells it
 * was opened with. `@back` returns to the screen below, and the screen below is **reopened as it was** —
 * its own cells, its own list, its own page.
 *
 * That is one rule for the whole plugin. It used to be four: the menu context remembered which section a
 * player came from, the shop remembered its own parent, the home context kept a closure per player, and
 * the pomodoro kept a screen enum. Four answers to one question is four places for the question to be
 * answered differently, and two of them had a default that did not match the others.
 *
 * A module that knows better may still say so: a screen that supplies its own `onBack` is obeyed.
 */
class UIService(
    private val host: PlatformHost,
    private val layout: UILayout,
    private val renderer: UIRenderer = UIRenderer(host.messages, host.plugin, host.commands::isVisible, layout),
) : UIAPI, AutoCloseable, Listener {

    /**
     * Where each reader was on each list.
     *
     * The memory itself lives in [UIPageMemory], outside this service, so the rule — "the caller's page
     * wins when it names one, otherwise resume where the reader left off" — can be checked without a
     * server. It used to be a map and an expression in here, which meant it could not be.
     */
    private val pages = UIPageMemory()

    /** The way each reader came. */
    private val navigation = UINavigation()

    /** The screen every confirmation uses; an operator may rename it in `ui.yml`. */
    var confirmScreen: String = CONFIRM_SCREEN

    init {
        // A player who leaves takes their session with them: the renderer and the way back are both keyed
        // by player, and neither may outlive the player it describes.
        Bukkit.getPluginManager().registerEvents(this, host.plugin)
        Bukkit.getPluginManager().registerEvents(renderer, host.plugin)
    }

    /**
     * The hand corner of the backpack follows the player's hand.
     *
     * A player can scroll their hotbar while a menu is open, so the corner would otherwise keep
     * showing whatever was in the hand when the menu opened. Once a second is enough: the item
     * changes on a click, not on a timer.
     */
    private val handTicker = Bukkit.getScheduler().runTaskTimer(
        host.plugin, Runnable { renderer.refreshHands() }, HAND_PERIOD, HAND_PERIOD,
    )

    override fun open(
        viewer: java.util.UUID,
        screen: String,
        overrides: Map<Int, UIAPI.UIElement>,
        bindings: UIBindings,
        title: String?,
        values: Map<String, String>,
    ) {
        val def = layout.require(screen)
        onPlayer(viewer) { player ->
            if (renderer.openScreen(viewer) == null) navigation.clear(viewer)
            navigation.push(viewer, UINavigation.Frame(screen, emptyList(), overrides, bindings, values, title, 0))
            renderer.open(
                player, def,
                overrides = overrides,
                bindings = withBack(viewer, bindings),
                onPage = { who, page -> pages.remember(who.uniqueId, screen, page) },
                titleOverride = title,
                values = values,
            )
        }
    }

    override fun openList(
        viewer: java.util.UUID,
        screen: String,
        elements: List<UIAPI.UIElement>,
        page: Int,
        overrides: Map<Int, UIAPI.UIElement>,
        bindings: UIBindings,
        values: Map<String, String>,
    ) {
        val def = layout.require(screen)
        require(def.isList) { "screen '$screen' has no content-slots, so it cannot take a list; see ui.yml" }
        onPlayer(viewer) { player ->
            val start = pages.resume(viewer, screen, page)
            if (renderer.openScreen(viewer) == null) navigation.clear(viewer)
            navigation.push(viewer, UINavigation.Frame(screen, elements, overrides, bindings, values, null, start))
            renderer.open(
                player, def,
                elements = elements,
                // The caller's page wins when it names one; otherwise resume where the player left off.
                page = start,
                overrides = overrides,
                bindings = withBack(viewer, bindings),
                onPage = { who, changed -> rememberPage(who, screen, changed) },
                values = values,
            )
        }
    }

    override fun openBackpack(viewer: java.util.UUID, screen: String, overrides: Map<Int, UIAPI.UIElement>): Boolean =
        renderer.openBackpack(viewer, layout.require(screen), overrides)

    override fun refresh(viewer: java.util.UUID, screen: String, overrides: Map<Int, UIAPI.UIElement>) {
        if (!renderer.isShowing(viewer, screen)) return
        host.mainThread({ renderer.isShowing(viewer, screen) && Bukkit.getPlayer(viewer)?.isOnline == true }) {
            renderer.refresh(viewer, screen, overrides)
            navigation.rememberOverrides(viewer, screen, overrides)
        }
    }

    override fun confirm(
        viewer: java.util.UUID,
        title: String,
        detail: String,
        onYes: () -> Unit,
        onNo: () -> Unit,
    ) {
        val def = layout.require(confirmScreen)
        onPlayer(viewer) { player ->
            renderer.open(
                player, def,
                titleOverride = title,
                // The question goes on both cells that answer it: whichever one the player is reading, it
                // says what is about to happen. The icons and labels stay the config's.
                overrides = def.buttons.values.filter { button ->
                    button.action in setOf("@confirm", "@cancel") ||
                        (def.layout == ScreenLayout.ATLAS && button.slot == def.landmarkSlot)
                }.associate { button ->
                    val isLandmark = button.slot == def.landmarkSlot && def.layout == ScreenLayout.ATLAS
                    val name = if (isLandmark) title else button.name
                    button.slot to UIAPI.UIElement(button.icon, name, listOf(detail) + button.lore, button.action, button.glint)
                },
                bindings = UIBindings(onConfirm = onYes, onCancel = onNo, onBack = onNo),
            )
        }
    }

    override fun close() {
        handTicker.cancel()
        pages.clear()
        navigation.clear()
        renderer.forgetAll()
        HandlerList.unregisterAll(renderer)
        HandlerList.unregisterAll(this)
    }

    @EventHandler
    fun quit(event: PlayerQuitEvent) {
        val viewer = event.player.uniqueId
        pages.clear(viewer)
        navigation.clear(viewer)
        renderer.forget(viewer)
        renderer.clearRateLimits(viewer)
    }

    /**
     * The bindings a screen is opened with: the caller's own, or — when the caller did not say what
     * "back" means — the way back this player came.
     */
    private fun withBack(viewer: java.util.UUID, bindings: UIBindings): UIBindings =
        if (bindings.onBack != null) bindings else bindings.copy(onBack = { back(viewer) })

    /**
     * Goes back one screen, reopening the screen below as it was.
     *
     * With nothing below, the window closes: the player reached this screen from the chat or from a
     * command, and there is nowhere above it to go.
     */
    private fun back(viewer: java.util.UUID) {
        val frame = navigation.pop(viewer) ?: run {
            Bukkit.getPlayer(viewer)?.closeInventory()
            return
        }
        val def = layout.require(frame.screen)
        onPlayer(viewer) { player ->
            if (def.isList) {
                renderer.open(
                    player, def,
                    elements = frame.elements,
                    page = frame.page,
                    overrides = frame.overrides,
                    bindings = withBack(viewer, frame.bindings),
                    onPage = { who, changed -> rememberPage(who, frame.screen, changed) },
                    values = frame.values,
                    titleOverride = frame.title,
                )
            } else {
                renderer.open(
                    player, def,
                    overrides = frame.overrides,
                    bindings = withBack(viewer, frame.bindings),
                    values = frame.values,
                    titleOverride = frame.title,
                )
            }
        }
    }

    private fun rememberPage(player: Player, screen: String, page: Int) {
        pages.remember(player.uniqueId, screen, page)
        navigation.rememberPage(player.uniqueId, page)
    }

    private fun onPlayer(viewer: java.util.UUID, action: (Player) -> Unit) {
        host.mainThread({ Bukkit.getPlayer(viewer)?.isOnline == true }) {
            Bukkit.getPlayer(viewer)?.let(action)
        }
    }

    private companion object {
        const val CONFIRM_SCREEN = "confirm"

        /** How often the hand corner is checked; the item changes on a click, not on a timer. */
        const val HAND_PERIOD = 20L
    }
}
