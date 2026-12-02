package com.meowo.pomodoro.interfaces

import com.meowo.api.UIAPI
import com.meowo.platform.Messages
import com.meowo.pomodoro.domain.PomodoroSession
import com.meowo.pomodoro.domain.Preset
import com.meowo.pomodoro.domain.SessionState
import org.bukkit.entity.Player

/**
 * The pomodoro screen's **variable** cells, as data.
 *
 * Layout, icons and wording live in `ui.yml`; this supplies only what the config cannot know: the label that
 * changes with the session, a toggle's dye, the running readout, the presets a player actually has. Passing
 * them as [UIAPI.UIElement] rather than as `ItemStack` is what keeps this module out of the rendering
 * business — it says what a cell *says*, never how a menu is built.
 *
 * ### Why some values carry a colour code
 *
 * A name is treated as a language key when it looks like one (`pomodoro-action-start`). Player data — a
 * preset's own name — can look like that too, and a preset called `pause` would otherwise be looked up in the
 * language file. Data-derived strings therefore carry an explicit `§f`, which both marks them as literal and
 * is the colour they were going to get anyway.
 */
class PomodoroCells(private val messages: Messages) {

    /**
     * The session's own readout: what is running, or that nothing is.
     *
     * The readout is **live**: it carries the clock, so the cell is rebuilt every second and the
     * player sees the timer move rather than a frozen picture. The name is the short line — the time
     * and the phase — and the detail sits under it, so the cell reads at a glance and explains itself
     * on hover.
     */
    fun status(player: Player, session: PomodoroSession?): UIAPI.UIElement {
        if (session == null || !session.isActive) {
            return element("PAPER", "pomodoro-status-idle", listOf("pomodoro-status-idle-lore"))
        }
        val state = text(player, session.state.messageKey)
        val time = session.timeLabel()
        return element(
            "PAPER",
            text(player, "pomodoro-status-live", time, state),
            listOf(
                text(
                    player, "pomodoro-status-running",
                    session.preset.name, state, time, session.workSession, session.preset.sessions,
                ),
                "pomodoro-status-hint",
            ),
        )
    }

    /**
     * A preset, with its three gestures.
     *
     * The index addresses the loaded preset snapshot even when a screen displays it in a different order.
     *
     * The list is **shared**: everybody's presets are in it, and only the owner may change or
     * delete one. A preset that belongs to somebody else therefore offers a copy instead of an
     * edit — the gesture a player can actually use on a recipe they do not own.
     */
    fun preset(player: Player, preset: Preset, index: Int, own: Boolean, ownerName: String): UIAPI.UIElement {
        val builtin = preset.builtin
        val badge = text(
            player,
            when {
                builtin -> "pomodoro-preset-badge-builtin"
                own -> "pomodoro-preset-badge-custom"
                else -> "pomodoro-preset-badge-shared"
            },
        )
        val lore = buildList {
            add(text(player, "pomodoro-preset-work", preset.workSeconds / 60))
            add(text(player, "pomodoro-preset-break", preset.breakSeconds / 60))
            add(text(player, "pomodoro-preset-long-break", preset.longBreakSeconds / 60))
            add(text(player, "pomodoro-preset-sessions", preset.sessions))
            if (!builtin && !own) add(text(player, "pomodoro-preset-owner", ownerName))
            add(text(player, "pomodoro-gallery-start-hint"))
            if (builtin || !own) {
                add(text(player, "pomodoro-gallery-copy-hint"))
            } else {
                add(text(player, "pomodoro-gallery-edit-hint"))
                add(text(player, "pomodoro-gallery-delete-hint"))
            }
        }
        return UIAPI.UIElement(
            icon = preset.icon.uppercase(),
            name = "$badge §f${preset.name}",
            lore = lore,
            action = "pomodoro preset start $index",
            glint = preset.enchanted,
            actionRight = if (builtin || !own) "pomodoro preset copy $index" else "pomodoro preset edit $index",
            actionShift = if (builtin || !own) null else "pomodoro preset delete $index",
        )
    }

    /**
     * The entry that opens the editor for a brand-new preset.
     *
     * It sits at the **centre** of the list rather than on a rail: a rail is for the verbs of the
     * session, and creating a preset is not one of them — it is the first thing a player does
     * when the list of recipes is not the one they want.
     */
    fun create(player: Player): UIAPI.UIElement = UIAPI.UIElement(
        icon = "WRITABLE_BOOK",
        name = "pomodoro-action-create",
        lore = listOf("pomodoro-do-create"),
        action = "pomodoro create",
    )

    /**
     * The hold key: it stops the clock, and it lets it go again.
     *
     * One key that does both, because a player who paused a timer and then found no way back to it
     * would be stuck with a stopped clock and no explanation. A held timer offers to be resumed; a
     * running one offers to be held.
     */
    fun pauseOrResume(session: PomodoroSession?): UIAPI.UIElement {
        val paused = session?.state == SessionState.PAUSED
        return UIAPI.UIElement(
            icon = if (paused) "LIME_DYE" else "BLUE_ICE",
            name = if (paused) "pomodoro-action-resume" else "pomodoro-action-pause",
            lore = listOf(if (paused) "pomodoro-do-resume" else "pomodoro-do-pause"),
            action = if (paused) "pomodoro resume" else "pomodoro pause",
            glint = paused,
        )
    }

    /**
     * The editor's field cells, with their values already in them.
     *
     * The editor's names carry a number — "工作 25 分钟" — and a name that carries a number
     * cannot be a language key: a key is looked up without arguments, so a key with a placeholder
     * in it shows the placeholder. The cells therefore arrive as **finished text**.
     *
     * The action is left blank on purpose: an override says what a cell *says*, and the click
     * stays where the screen declares it.
     */
    fun editorFields(player: Player, preset: Preset): Map<Int, UIAPI.UIElement> = mapOf(
        CELL_EDITOR_NAME to UIAPI.UIElement(
            icon = "NAME_TAG",
            name = text(player, "pomodoro-editor-name", preset.name),
            lore = listOf("pomodoro-editor-name-help"),
        ),
        CELL_EDITOR_WORK to UIAPI.UIElement(
            icon = "IRON_PICKAXE",
            name = text(player, "pomodoro-preset-work", preset.workSeconds / 60),
            lore = listOf("pomodoro-editor-field-work", "pomodoro-editor-adjust-hint"),
        ),
        CELL_EDITOR_BREAK to UIAPI.UIElement(
            icon = "APPLE",
            name = text(player, "pomodoro-preset-break", preset.breakSeconds / 60),
            lore = listOf("pomodoro-editor-field-break", "pomodoro-editor-adjust-hint"),
        ),
        CELL_EDITOR_LONG_BREAK to UIAPI.UIElement(
            icon = "CAKE",
            name = text(player, "pomodoro-preset-long-break", preset.longBreakSeconds / 60),
            lore = listOf("pomodoro-editor-field-long-break", "pomodoro-editor-adjust-hint"),
        ),
        CELL_EDITOR_SESSIONS to UIAPI.UIElement(
            icon = "CLOCK",
            name = text(player, "pomodoro-preset-sessions", preset.sessions),
            lore = listOf("pomodoro-editor-field-sessions", "pomodoro-editor-adjust-hint"),
        ),
        CELL_EDITOR_ICON to UIAPI.UIElement(
            icon = "PAINTING",
            name = text(player, "pomodoro-editor-icon", preset.icon),
            lore = listOf("pomodoro-editor-icon-help"),
        ),
    )

    /** The editor's preview: the preset as it will look once saved. */
    fun preview(player: Player, preset: Preset, drafting: Boolean): UIAPI.UIElement = UIAPI.UIElement(
        icon = preset.icon.uppercase(),
        name = text(player, "pomodoro-editor-preview", preset.name),
        lore = listOf(
            text(player, "pomodoro-preset-work", preset.workSeconds / 60),
            text(player, "pomodoro-preset-break", preset.breakSeconds / 60),
            text(player, "pomodoro-preset-long-break", preset.longBreakSeconds / 60),
            text(player, "pomodoro-preset-sessions", preset.sessions),
            if (drafting) text(player, "pomodoro-editor-drafting") else "",
        ).filter { it.isNotEmpty() },
        action = "@none",
    )

    private fun element(icon: String, name: String, lore: List<String>) =
        UIAPI.UIElement(icon, name, lore, "@none")

    private fun text(player: Player, key: String, vararg args: Any): String = messages.text(player, key, *args)

    private companion object {
        /**
         * The editor's field cells, as `ui.yml` declares them.
         *
         * The screen names the slots; this names them too, so a cell that arrives with the wrong
         * slot is a compile error rather than a field that quietly does not update.
         */
        const val CELL_EDITOR_NAME = 12
        const val CELL_EDITOR_WORK = 13
        const val CELL_EDITOR_BREAK = 14
        const val CELL_EDITOR_LONG_BREAK = 15
        const val CELL_EDITOR_SESSIONS = 16
        const val CELL_EDITOR_ICON = 21
    }

}
