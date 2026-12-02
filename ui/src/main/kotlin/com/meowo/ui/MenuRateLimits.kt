package com.meowo.ui

import java.util.UUID

/**
 * The click budget of one menu feature.
 *
 * A menu turns a click into a command, and some commands are cheap to repeat while others are not:
 * opening a page twice is harmless, but starting a timer or buying a teleport twice is not. The
 * limits are grouped by **what the command does**, not by the cell that ran it, so two home-travel
 * cells share one window and an operator cannot dodge the limit by moving a button.
 *
 * `0` means the UI adds no limit. Sharing is the one command with its own, older cooldown in the
 * menu context; keeping it here as well would make the player wait twice for one action.
 */
enum class MenuFeature(val cooldownMillis: Long) {
    /** Opening another page: enough to swallow a double-click, short enough to feel instant. */
    NAVIGATION(250L),

    /** Gender, phantom and the two focus readouts. */
    SETTINGS(500L),

    /** Body-size +/- and reset: players click these repeatedly to reach a size. */
    SIZE_ADJUST(120L),

    /** Chat shortcuts: mail, the command list and the nickname editor. */
    CHAT_SHORTCUT(1_000L),

    /** The pomodoro editor's +/- cells, which players click repeatedly on purpose. */
    POMODORO_EDITOR(120L),

    /** Pause, next and stop; a timer answers on its own tick, so a click storm only queues noise. */
    POMODORO_CONTROL(700L),

    /** Starting or creating a timer changes what the player is doing for the next half hour. */
    POMODORO_START(1_500L),

    /** Rename, colour, icon, visibility and navigation choices. */
    HOME_EDIT(400L),

    /** Setting or deleting a home spends money, so it gets a wider margin than an edit. */
    HOME_WRITE(1_000L),

    /** Spawn and home travel: the destination side has its own costs and messages. */
    TRAVEL(1_500L),

    /** Daily reward, balance and selling: all economic, all worth a visible pause. */
    ECONOMY(1_000L),

    /** Sharing keeps its 5-second cooldown in the menu context. */
    SHARE(0L),

    /** A command no rule below names still gets the menu's basic debounce. */
    OTHER(500L),
    ;

    companion object {
        /**
         * Which feature a command belongs to.
         *
         * The order is the rule: a longer prefix must be tested before the shorter family it lives
         * under — `home gui travel` is a teleport, not a home edit, and `pomodoro preset start` is
         * not the editor.
         */
        fun of(command: String): MenuFeature {
            val normalized = command.trim().removePrefix("/")
            return when {
                normalized == "meowo menu share" || normalized.startsWith("meowo menu share ") -> SHARE
                normalized.startsWith("pomodoro editor") -> POMODORO_EDITOR
                normalized.startsWith("pomodoro preset start") || normalized == "pomodoro create" -> POMODORO_START
                normalized.startsWith("pomodoro") -> POMODORO_CONTROL
                normalized.startsWith("home gui travel") || normalized == "meowo spawn" -> TRAVEL
                normalized.startsWith("home gui set") || normalized.startsWith("home gui delete") -> HOME_WRITE
                normalized.startsWith("home gui") -> HOME_EDIT
                normalized.startsWith("meowo eco") || normalized == "sell" || normalized.startsWith("sell ") -> ECONOMY
                normalized == "meowo nickname" ||
                    normalized == "meowo menu mail" ||
                    normalized == "meowo menu commands" -> CHAT_SHORTCUT
                normalized == "meowo size" || normalized.startsWith("meowo size ") -> SIZE_ADJUST
                normalized == "meowo phantom" ||
                    normalized == "meowo menu gender" || normalized.startsWith("meowo menu gender ") ||
                    normalized == "meowo menu focus" || normalized.startsWith("meowo menu focus ") -> SETTINGS
                normalized == "meowo menu" || normalized.startsWith("meowo menu ") -> NAVIGATION
                else -> OTHER
            }
        }
    }
}

/**
 * Remembers the last accepted click of each feature, per player.
 *
 * The renderer owns one of these and asks before it runs a command. The clock is injectable so the
 * window can be checked without sleeping — the rule is "same feature, same player", and a rule that
 * needs a real second to test is a rule that only gets tested by accident.
 */
class MenuRateLimiter(private val clock: () -> Long = System::currentTimeMillis) {

    sealed interface Verdict {
        data object Allowed : Verdict

        /**
         * [notify] is true only for the first blocked click in a window. A player holding a cell
         * must not turn one cooldown into a column of chat messages.
         */
        data class Blocked(val notify: Boolean) : Verdict
    }

    private class Window(var acceptedAt: Long, var noticedAt: Long? = null)

    private val windows = mutableMapOf<Pair<UUID, MenuFeature>, Window>()

    fun attempt(viewer: UUID, command: String): Verdict {
        val feature = MenuFeature.of(command)
        if (feature.cooldownMillis <= 0L) return Verdict.Allowed

        val now = clock()
        val key = viewer to feature
        val window = windows[key]
        if (window != null && now - window.acceptedAt < feature.cooldownMillis) {
            val notify = window.noticedAt == null || now - window.noticedAt!! >= feature.cooldownMillis
            if (notify) window.noticedAt = now
            return Verdict.Blocked(notify)
        }

        windows[key] = Window(now)
        return Verdict.Allowed
    }

    fun clear(viewer: UUID) {
        windows.keys.removeIf { it.first == viewer }
    }

    fun clearAll() = windows.clear()
}
