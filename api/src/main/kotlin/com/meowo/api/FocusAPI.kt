package com.meowo.api

import java.util.UUID

/**
 * Whether a player is running a focus session, published so other contexts can show it.
 *
 * This exists for the nametag: a player mid-pomodoro should read as **studying** to everyone else,
 * which the nametag cannot know on its own. It is a service rather than a module dependency on
 * purpose — `meowo-nametag` must not compile against `meowo-pomodoro`, and either context may be
 * disabled or enabled in any order by `config.yml`.
 *
 * Resolved lazily through the ServicesManager, so a nametag started before the pomodoro context
 * still picks the service up on its next sweep.
 *
 * ### Immutability
 *
 * [FocusStatus] is an immutable snapshot with no reference to the live session. Anything handed to
 * another context crosses out of the pomodoro context's own thread model that way.
 */
interface FocusAPI {
    /** The player's live session, or null when they are not in one. */
    fun statusOf(owner: UUID): FocusStatus?

    /**
     * True while the player is in a focus session of any kind — including a paused one.
     *
     * A pause is still a session: the player chose to be here and has not left, which is exactly
     * what "this person is studying" means to somebody looking at their nametag. Only ending the
     * session clears it.
     */
    fun isStudying(owner: UUID): Boolean = statusOf(owner) != null

    /**
     * The focused seconds this player has logged, over the whole server's history.
     *
     * A **snapshot**, not a query: the number is read from storage on join and kept in memory, so
     * a consumer can ask on the chat path without touching a disk. A consumer that needs the number
     * right now reads it and gets the last known value — a counter that is a second stale is a
     * number a person cannot tell is stale.
     *
     * Zero means "nothing logged yet", not "the player has no focus time": a player who has never
     * run a round and a player whose context is switched off both answer zero here, and neither
     * answer is worth a special case.
     */
    fun totalFocusSeconds(owner: UUID): Long = 0L

    /**
     * Whether the bossbar readout is shown to [owner].
     *
     * The two readouts are a **display preference**, not part of the session: a player who turns
     * the bossbar off is still working, and the timer is still running. Keeping them here means the
     * personal-settings panel can show the switch without knowing anything about the pomodoro
     * context — it reads a preference and writes a preference, and the command that does it lives
     * where the preference does.
     */
    fun bossbarEnabled(owner: UUID): Boolean = false

    /** Whether the title readout is shown to [owner]. See [bossbarEnabled]. */
    fun titleEnabled(owner: UUID): Boolean = false

    /**
     * Flips one of the two readouts for [owner] and reports whether it happened.
     *
     * [which] is `bossbar` or `title`; anything else is refused, because a switch that quietly
     * flips something else is a switch nobody trusts. A cell that says "toggle" cannot name the
     * state it wants — the same crystal is clicked to turn it off and on — so the verb is "toggle"
     * rather than "on" and "off".
     */
    fun toggleReadout(owner: UUID, which: String): Boolean = false
}

/**
 * The phase a focus session is in. Mirrors the pomodoro state machine without depending on it.
 *
 * [WORK_COMPLETED] is kept distinct from [WORK] because the two answer different questions: work is
 * a running clock, work-completed is a finished round waiting for the player to choose a break. A
 * consumer that wants a label shows one thing, and a consumer that wants a live clock checks
 * [FocusStatus.counting], which is false for the waiting phase.
 */
enum class FocusState { WORK, WORK_COMPLETED, BREAK, LONG_BREAK }

/**
 * A frozen reading of one focus session.
 *
 * @param secondsLeft time remaining in the current phase.
 * @param totalSeconds the length of the current phase, so a consumer can draw a proportion without
 *   a second call.
 */
data class FocusStatus(
    val state: FocusState,
    val secondsLeft: Int,
    val totalSeconds: Int,
    val presetName: String,
    val workSession: Int,
    val sessions: Int,
) {
    /**
     * True while the clock is actually moving.
     *
     * False for a paused session and for [FocusState.WORK_COMPLETED], which is a round that has
     * finished and is waiting for the player to start a break — the clock is deliberately held there
     * until they do.
     */
    val counting: Boolean
        get() = state == FocusState.WORK || state == FocusState.BREAK || state == FocusState.LONG_BREAK
}
