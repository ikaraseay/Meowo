package com.meowo.ui

import com.meowo.api.UIAPI.UIElement
import com.meowo.platform.Templates

/**
 * One button of a screen, exactly as the config declares it.
 *
 * A screen is data: which slot, which icon, what it says, and what it does. Nothing here knows about
 * TabooLib, about a player, or about the module on the other side of the action — that is the point of the
 * split, because it is what makes the whole layout editable in `ui.yml` without touching code.
 *
 * [action] is either a **command** (`"pomodoro start"`, run as the player so its permission still applies)
 * or one of the `@`-prefixed built-ins the UI module implements itself ([UIBuiltin]).
 */
data class UIButton(
    val slot: Int,
    val icon: String,
    val name: String,
    val lore: List<String> = emptyList(),
    val action: String,
    /** A glint marks the cell the screen wants the eye to land on first. */
    val glint: Boolean = false,
    /**
     * The other two gestures a cell may offer.
     *
     * A menu button is not one action: the gallery starts a preset on a left click, edits it on a right
     * click, and deletes it on shift+left. Without those, every such screen would have to stay in Kotlin,
     * which is exactly what this module exists to prevent.
     */
    val actionRight: String? = null,
    val actionShift: String? = null,
    /**
     * Hides the cell from a player who lacks it, instead of leaving a button that answers "no permission".
     *
     * The same rule the command itself enforces, applied before the click rather than after it: a row a
     * player can never use is one they should not have to try.
     */
    val permission: String = "",
    /** A colour for the name, as `0xRRGGBB`; null means the screen's default. */
    val color: Int? = null,
    val requiresRoute: String? = null,
    val favorite: String? = null,
)

/**
 * A screen: a title, a height, and the buttons that are always there.
 *
 * [id] is what a caller asks for (`ui.open(player, "pomodoro")`). [dynamic] marks a screen whose content is
 * supplied by the owning module at open time rather than listed in config — a preset list cannot be written
 * into a YAML file, because its length comes from the database.
 */
data class UIScreen(
    val id: String,
    val title: String,
    val rows: Int,
    val buttons: Map<Int, UIButton>,
    /** Where a dynamic list's elements go, in reading order. Empty for a static screen. */
    val contentSlots: List<Int> = emptyList(),
    /** Legacy label fields kept for operator layouts; shipped glass cells are unnamed. */
    val railName: String = "",
    val railLore: String = "",
    val plinthName: String = "",
    val plinthLore: String = "",
    /** Whether to draw the shared glass frame and its dark return cells. */
    val chrome: Boolean = true,
    /**
     * Which layout the screen is drawn in.
     *
     * This used to be inferred from the presence of [atlasColor], which made a **colour** decide how a
     * screen behaves: deleting `atlas-color` from a file to try a different palette would silently turn
     * `@back` into "previous page" and stop the page number from being drawn. Behaviour and paint are
     * different facts and they are read from different keys now.
     */
    val layout: ScreenLayout = ScreenLayout.LEGACY,
    /** The cell that shows what page this is — the map's own landmark. */
    val landmarkSlot: Int = DEFAULT_LANDMARK_SLOT,
    /** The cell that shows where the reader is: the page number on a list, a module's own readout. */
    val statusSlot: Int = DEFAULT_STATUS_SLOT,
    val atlasColor: Int? = null,
    val centered: Boolean = false,
    /**
     * The cells that are **function keys** rather than content.
     *
     * They are listed here in the order the file declares them, because that order is the order they
     * are laid out in: the first key takes the left half of the topmost pair, the second the right
     * half, the third the left half of the next pair, and so on. The slots in the file are only
     * **names** — they identify a cell for a module to override — the positions are the renderer's
     * to choose, and it chooses them symmetrically.
     */
    val controlSlots: List<Int> = emptyList(),
) {
    val isList: Boolean get() = contentSlots.isNotEmpty()

    fun button(slot: Int): UIButton? = buttons[slot]
}

/**
 * How a screen is laid out.
 *
 * The two layouts differ in what `@back` means and where the reader's position is shown. An **atlas**
 * screen is the map: `@back` goes up one level, and the status cell says where the reader is. A **legacy**
 * screen is an older list layout, where `@back` is the previous page.
 */
enum class ScreenLayout {
    LEGACY,
    ATLAS,
}

/** The summary cell of the 5×4 feature area unless the file says otherwise. */
const val DEFAULT_LANDMARK_SLOT = 13

/**
 * The cell a screen's readout lives in unless the file says otherwise.
 *
 * It is the middle of the bottom gray row, between the two page arrows: on the panel's axis, so a
 * readout never breaks the symmetry of the panel that carries it.
 */
const val DEFAULT_STATUS_SLOT = 50

/**
 * The built-in actions the UI module handles itself.
 *
 * They are not commands because no module owns them: "close this window" and "go up one level" are
 * properties of the UI, and sending them through the command router would mean inventing commands for
 * things that are not features.
 */
enum class UIBuiltin(val token: String) {
    CLOSE("@close"),
    BACK("@back"),
    MAIN_MENU("@main-menu"),
    PAGE_PREVIOUS("@page-previous"),
    PAGE_NEXT("@page-next"),

    /** Markers on the confirmation's two pillars; the caller supplies what they do. */
    CONFIRM("@confirm"),
    CANCEL("@cancel"),

    /** A readout: the cell is there to be read, and clicking it does nothing. */
    NONE("@none"),
    ;

    companion object {
        private val byToken = entries.associateBy { it.token }

        fun of(action: String): UIBuiltin? = byToken[action.trim().lowercase()]
    }
}

/**
 * What a button click means, decided once so the renderer only has to act on it.
 *
 * Parsing is separated from doing because this is the half that can be tested without a server: an
 * `action` string in a config file is exactly the kind of input that arrives malformed.
 */
sealed interface UIAction {
    data class Command(val command: String) : UIAction
    data class Builtin(val kind: UIBuiltin) : UIAction

    companion object {
        /**
         * Reads an `action` value.
         *
         * A leading `@` means a built-in and must name one; anything else is a command, accepted with or
         * without its leading slash so both `pomodoro start` and `/pomodoro start` read naturally in a file.
         */
        fun parse(action: String): UIAction {
            val trimmed = action.trim()
            require(trimmed.isNotEmpty()) { "an action must not be blank" }
            if (!trimmed.startsWith("@")) return Command(trimmed.removePrefix("/").trim())
            return Builtin(
                UIBuiltin.of(trimmed)
                    ?: throw IllegalArgumentException(
                        "unknown built-in action '$trimmed'; expected one of ${UIBuiltin.entries.joinToString { it.token }}",
                    ),
            )
        }
    }
}

/**
 * Fills a command template with the element it was clicked on.
 *
 * A list's cells cannot name a fixed command: "start *this* preset" has to carry which one. Templates keep
 * the command in the config — `pomodoro start {index}` — while the element supplies the value, so an operator
 * can reword or reroute it without a code change.
 *
 * `{index}` is the element's zero-based position in the whole list, `{name}` its label. [values] carry what
 * the *module* knows and the config cannot — a home's own slot number, say — so such a screen still writes its
 * command in `ui.yml` instead of the module replacing the whole cell. An unknown placeholder is left alone
 * rather than blanked: a silently emptied argument would run a *different* command than the one written.
 */
object UICommand {
    fun fill(
        template: String,
        element: UIElement?,
        index: Int,
        values: Map<String, String> = emptyMap(),
    ): String {
        val known = values.toMutableMap()
        if (element != null) {
            known["index"] = index.toString()
            known["name"] = element.name
        }
        // One pass over the template: a value that happens to contain another placeholder must not be
        // scanned again. This is the same rule the language files follow, and the same bug they had.
        return Templates.fill(template, known)
    }
}

/** The whole file: every screen, by id. */
data class UILayout(
    val screens: Map<String, UIScreen>,
    /** Rows every screen gets unless it says otherwise. */
    val defaultRows: Int,
    /**
     * Things the operator should know about the file, as one line each.
     *
     * Only for problems the loader could repair — an operator screen with no cells, for instance — so the
     * menu still works while the log says why it does not look like the file says.
     */
    val warnings: List<String> = emptyList(),
) {
    fun screen(id: String): UIScreen? = screens[id]

    /** The shipped screen, or an error naming what exists — a typo in an `open` call is a config problem. */
    fun require(id: String): UIScreen = screens[id]
        ?: throw IllegalArgumentException("no screen '$id' in ui.yml; known: ${screens.keys.sorted().joinToString()}")
}
