package com.meowo.ui

import com.meowo.api.UIAPI
import com.meowo.api.UIBindings
import java.util.UUID

/**
 * Where each reader came.
 *
 * One stack per player, and the top of it is the screen they are looking at. Going back pops the top and
 * hands over the one below — **with the cells it was opened with**, so the screen below is reopened as it
 * was: its own overrides, its own list, its own page.
 *
 * It lives here, in the UI module, rather than in the contexts because the question it answers belongs to
 * the UI: "where does `@back` go from here?". Each context used to keep its own answer — a map of parent
 * sections here, a map of parents there, a closure per player in a third place — and the answers did not
 * agree with each other.
 */
class UINavigation {

    /** One screen, as it was opened. */
    data class Frame(
        val screen: String,
        val elements: List<UIAPI.UIElement> = emptyList(),
        val overrides: Map<Int, UIAPI.UIElement> = emptyMap(),
        val bindings: UIBindings = UIBindings(),
        val values: Map<String, String> = emptyMap(),
        val title: String? = null,
        val page: Int = 0,
    )

    private val stacks = mutableMapOf<UUID, ArrayDeque<Frame>>()

    /**
     * Records a screen as the one the reader is on.
     *
     * Opening the same screen again **replaces** the top rather than stacking a copy: a player who reopens
     * the list they are already on should go back to where they came from, not to themselves.
     */
    fun push(viewer: UUID, frame: Frame) {
        val stack = stacks.getOrPut(viewer) { ArrayDeque() }
        if (stack.lastOrNull()?.screen == frame.screen) stack.removeLast()
        stack.addLast(frame)
        if (stack.size > 4) stack.removeFirst()
    }

    fun rememberPage(viewer: UUID, page: Int) {
        val stack = stacks[viewer] ?: return
        val frame = stack.removeLast()
        stack.addLast(frame.copy(page = page))
    }

    fun rememberOverrides(viewer: UUID, screen: String, overrides: Map<Int, UIAPI.UIElement>) {
        val stack = stacks[viewer] ?: return
        val frame = stack.lastOrNull()?.takeIf { it.screen == screen } ?: return
        stack.removeLast()
        stack.addLast(frame.copy(overrides = frame.overrides + overrides))
    }

    /**
     * Goes back one screen.
     *
     * Returns the screen below, or null when there is none — the reader came from the chat or from a
     * command, and there is nowhere above it to go.
     */
    fun pop(viewer: UUID): Frame? {
        val stack = stacks[viewer] ?: return null
        if (stack.size <= 1) {
            stacks.remove(viewer)
            return null
        }
        stack.removeLast()
        return stack.last()
    }

    /** How deep the reader is: one means "the first screen they opened". */
    fun depth(viewer: UUID): Int = stacks[viewer]?.size ?: 0

    fun clear(viewer: UUID) {
        stacks.remove(viewer)
    }

    fun clear() = stacks.clear()
}
