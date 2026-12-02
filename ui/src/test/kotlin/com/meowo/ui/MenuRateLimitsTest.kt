package com.meowo.ui

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.UUID

/**
 * The click budget the renderer consults before running a menu command.
 *
 * These tests use a hand-held clock: a cooldown checked with `Thread.sleep` is slow, flaky, and
 * says nothing about the boundary.
 */
class MenuRateLimitsTest {

    private val viewer = UUID.randomUUID()
    private var now = 1_000L
    private val limiter = MenuRateLimiter { now }

    @Test fun `editor clicks are allowed faster than timer starts`() {
        assertTrue(MenuFeature.POMODORO_EDITOR.cooldownMillis < MenuFeature.POMODORO_START.cooldownMillis)
        assertEquals(MenuFeature.POMODORO_EDITOR, MenuFeature.of("pomodoro editor work up"))
        assertEquals(MenuFeature.POMODORO_START, MenuFeature.of("pomodoro preset start 2"))
    }

    @Test fun `size changes have their own fast window`() {
        assertEquals(MenuFeature.SIZE_ADJUST, MenuFeature.of("meowo size up"))
        assertEquals(MenuFeature.SIZE_ADJUST, MenuFeature.of("meowo size down"))
        assertEquals(MenuFeature.SIZE_ADJUST, MenuFeature.of("meowo size reset"))
        assertTrue(MenuFeature.SIZE_ADJUST.cooldownMillis < MenuFeature.SETTINGS.cooldownMillis)
    }

    @Test fun `home travel is a teleport, not a home edit`() {
        assertEquals(MenuFeature.TRAVEL, MenuFeature.of("home gui travel 3"))
        assertEquals(MenuFeature.TRAVEL, MenuFeature.of("meowo spawn"))
        assertEquals(MenuFeature.HOME_WRITE, MenuFeature.of("home gui set 3"))
        assertEquals(MenuFeature.HOME_EDIT, MenuFeature.of("home gui color 3"))
    }

    @Test fun `sharing is left to its own five second cooldown`() {
        assertEquals(MenuFeature.SHARE, MenuFeature.of("meowo menu share overview"))
        assertEquals(MenuRateLimiter.Verdict.Allowed, limiter.attempt(viewer, "meowo menu share overview"))
        assertEquals(MenuRateLimiter.Verdict.Allowed, limiter.attempt(viewer, "meowo menu share explore"))
    }

    @Test fun `two cells of one feature share a window even when their arguments differ`() {
        assertEquals(MenuRateLimiter.Verdict.Allowed, limiter.attempt(viewer, "home gui travel 1"))
        now += 500
        val blocked = limiter.attempt(viewer, "home gui travel 2")
        assertTrue(blocked is MenuRateLimiter.Verdict.Blocked)
    }

    @Test fun `different features do not spend each other's budget`() {
        assertEquals(MenuRateLimiter.Verdict.Allowed, limiter.attempt(viewer, "meowo menu overview"))
        assertEquals(MenuRateLimiter.Verdict.Allowed, limiter.attempt(viewer, "home gui travel 1"))
        assertEquals(MenuRateLimiter.Verdict.Allowed, limiter.attempt(viewer, "pomodoro pause"))
    }

    @Test fun `the window reopens when the feature's cooldown has passed`() {
        assertEquals(MenuRateLimiter.Verdict.Allowed, limiter.attempt(viewer, "pomodoro pause"))
        now += MenuFeature.POMODORO_CONTROL.cooldownMillis
        assertEquals(MenuRateLimiter.Verdict.Allowed, limiter.attempt(viewer, "pomodoro pause"))
    }

    @Test fun `only the first blocked click asks for a message`() {
        assertEquals(MenuRateLimiter.Verdict.Allowed, limiter.attempt(viewer, "meowo spawn"))
        now += 100
        assertTrue((limiter.attempt(viewer, "meowo spawn") as MenuRateLimiter.Verdict.Blocked).notify)
        now += 100
        assertFalse((limiter.attempt(viewer, "meowo spawn") as MenuRateLimiter.Verdict.Blocked).notify)
    }

    @Test fun `leaving clears only that player's windows`() {
        val other = UUID.randomUUID()
        assertEquals(MenuRateLimiter.Verdict.Allowed, limiter.attempt(viewer, "meowo spawn"))
        assertEquals(MenuRateLimiter.Verdict.Allowed, limiter.attempt(other, "meowo spawn"))

        limiter.clear(viewer)
        now += 100

        assertEquals(MenuRateLimiter.Verdict.Allowed, limiter.attempt(viewer, "meowo spawn"))
        assertTrue(limiter.attempt(other, "meowo spawn") is MenuRateLimiter.Verdict.Blocked)
    }
}
