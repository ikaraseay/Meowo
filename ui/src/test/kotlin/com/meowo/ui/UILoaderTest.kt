package com.meowo.ui

import org.bukkit.configuration.file.YamlConfiguration
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * The loader is where a layout mistake becomes visible.
 *
 * A button outside its inventory was the silent kind of bug: the home pages asked for four rows while the
 * rail lived at slots 45–52, so the exit was never drawn and nothing said why. Each test here pins such a
 * failure to a load-time error instead of a menu that quietly does nothing.
 */
class UILoaderTest {

    private fun shipped(screens: String) = YamlConfiguration.loadConfiguration(
        ("defaults:\n  rows: 6\nscreens:\n$screens").reader(),
    )

    private fun parse(screens: String) = UILoader.parse(shipped(screens), null)

    private fun operator(text: String): File =
        File.createTempFile("ui-test", ".yml").apply { writeText(text); deleteOnExit() }

    private fun load(override: String? = null) = UILoader.load(
        """defaults:
  rows: 6
screens:
  pomodoro:
    title: pomodoro-main-title
    buttons:
      10: { icon: CLOCK, name: pomodoro-action-start, action: "pomodoro start" }
""".byteInputStream(),
        override?.let { operator(it) },
    )

    @Test fun `the shipped file parses into the pomodoro screens`() {
        val layout = UILoader.load(javaClass.getResourceAsStream("/ui.yml")!!, null)

        assertEquals(6, layout.defaultRows)
        assertNotNull(layout.screen("pomodoro"), "the colonnade must be shipped")
        assertEquals(20, layout.screen("pomodoro")!!.contentSlots.size, "four rows of five")
        assertTrue(layout.screen("pomodoro")!!.isList)
        assertNotNull(layout.screen("pomodoro-editor"))
        // The profile is one card plus the mailbox, not one item per line: eight cells read as
        // eight separate facts and made the panel look like a wall.
        val profile = layout.screen("menu-profile")
        assertNotNull(profile)
        assertEquals(2, profile!!.buttons.size)
        assertEquals("PLAYER_HEAD", profile.buttons[22]?.icon)
        assertTrue(profile.buttons.values.any { it.action == "meowo menu mail" })
        assertNotNull(layout.screen("confirm"))
    }

    @Test fun `every shipped screen fits its own menu`() {
        // The invariant the home pages broke: a slot that cannot be drawn must not load.
        val layout = UILoader.load(javaClass.getResourceAsStream("/ui.yml")!!, null)
        layout.screens.values.forEach { screen ->
            val limit = screen.rows * 9
            screen.buttons.keys.forEach { slot ->
                assertTrue(slot in 0 until limit, "${screen.id}: button $slot does not fit ${screen.rows} rows")
            }
            assertTrue(screen.rows in UILoader.ROW_RANGE)
        }
    }

    @Test fun `an unknown screen id names what exists`() {
        val error = assertThrows(IllegalArgumentException::class.java) { load().require("nope") }
        assertTrue(error.message!!.contains("pomodoro"), "should list the known screens: ${error.message}")
    }

    @Test fun `a button outside the menu is refused, naming screen and slot`() {
        val error = assertThrows(IllegalArgumentException::class.java) {
            parse("  home:\n    title: t\n    rows: 4\n    buttons:\n      45: { icon: BEDROCK, name: n, action: \"menu\" }\n")
        }
        assertTrue(error.message!!.contains("45") && error.message!!.contains("home"), error.message)
    }

    @Test fun `a row count outside the range is refused`() {
        assertThrows(IllegalArgumentException::class.java) { parse("  s:\n    title: t\n    rows: 7\n") }
    }

    @Test fun `an unknown or blank action is refused at load`() {
        val unknown = assertThrows(IllegalArgumentException::class.java) {
            parse("  s:\n    title: t\n    buttons:\n      4: { icon: CLOCK, name: n, action: \"@nope\" }\n")
        }
        assertTrue(unknown.message!!.contains("@nope"), unknown.message)
        assertThrows(IllegalArgumentException::class.java) {
            parse("  s:\n    title: t\n    buttons:\n      4: { icon: CLOCK, name: n, action: \" \" }\n")
        }
    }

    @Test fun `a button without an icon or without a name is refused`() {
        assertThrows(IllegalArgumentException::class.java) {
            parse("  s:\n    title: t\n    buttons:\n      4: { name: n, action: \"@back\" }\n")
        }
        assertThrows(IllegalArgumentException::class.java) {
            parse("  s:\n    title: t\n    buttons:\n      4: { icon: CLOCK, action: \"@back\" }\n")
        }
    }

    @Test fun `the operator replaces a screen outright`() {
        val layout = load("""screens:
  pomodoro:
    title: my own title
    buttons:
      4: { icon: CLOCK, name: mine, action: "pomodoro start" }
""")
        assertEquals("my own title", layout.require("pomodoro").title)
        assertEquals("mine", layout.require("pomodoro").button(4)!!.name)
        assertEquals(1, layout.screens.size, "the operator's block replaces the shipped screen")
    }

    @Test fun `rails and content slots are read`() {
        val screen = parse(
            "  list:\n    title: t\n    content-slots: [10, 11]\n" +
                "    rail: { name: pomodoro-action-back, lore: pomodoro-do-back }\n" +
                "    plinth: { name: pomodoro-action-main-menu, lore: pomodoro-do-main-menu }\n" +
                "    buttons:\n      4: { icon: CLOCK, name: n, action: \"@back\" }\n",
        ).require("list")
        assertEquals(listOf(10, 11), screen.contentSlots)
        assertTrue(screen.isList)
        assertEquals("pomodoro-action-back", screen.railName)
        assertEquals("pomodoro-do-main-menu", screen.plinthLore)
    }

    @Test fun `a content slot outside the menu is refused`() {
        assertThrows(IllegalArgumentException::class.java) {
            parse("  s:\n    title: t\n    rows: 2\n    content-slots: [40]\n")
        }
    }

    @Test fun `a cell may carry three gestures, each validated`() {
        val screen = parse(
            "  list:\n    title: t\n    content-slots: [10]\n    buttons:\n      4: { icon: EMERALD, name: n, " +
                "action: \"pomodoro create\", action-right: \"pomodoro copy\", action-shift: \"@cancel\" }\n",
        ).require("list")
        val button = screen.button(4)!!
        assertEquals("pomodoro create", button.action)
        assertEquals("pomodoro copy", button.actionRight)
        assertEquals("@cancel", button.actionShift)
    }

    @Test fun `a bad second gesture is refused like the first`() {
        assertThrows(IllegalArgumentException::class.java) {
            parse("  s:\n    title: t\n    buttons:\n      4: { icon: CLOCK, name: n, action: \"a\", action-right: \"@nope\" }\n")
        }
    }

    @Test fun `a permission is read off a button, and defaults to everyone`() {
        val screen = parse(
            "  s:\n    title: t\n    buttons:\n" +
                "      4: { icon: CLOCK, name: n, action: \"a\", permission: \"meowo.admin\" }\n" +
                "      5: { icon: CLOCK, name: m, action: \"b\" }\n",
        ).require("s")
        assertEquals("meowo.admin", screen.button(4)!!.permission)
        assertEquals("", screen.button(5)!!.permission, "no permission means everyone sees the cell")
    }

    @Test fun `the shipped screens are the map every screen is drawn on`() {
        val layout = UILoader.load(javaClass.getResourceAsStream("/ui.yml")!!, null)
        val sections = listOf("overview", "explore", "help", "settings")
        val icons = listOf("MAP", "COMPASS", "BOOKSHELF")
        sections.forEachIndexed { index, page ->
            val screen = layout.require("menu-$page")
            assertEquals(6, screen.rows, page)
            assertEquals(ScreenLayout.ATLAS, screen.layout, page)
            assertTrue(screen.chrome, "$page draws the glass frame")
            val navigation = listOf(9, 18, 27)
            assertEquals(icons, navigation.map { screen.button(it)?.icon })
            assertNull(screen.button(36))
            navigation.getOrNull(index)?.let { active ->
                assertEquals("@none", screen.button(active)?.action, page)
                assertTrue(screen.button(active)?.glint == true, "$page lights the section it is on")
            }
        }
    }

    @Test fun `every screen keeps the same ways out`() {
        val layout = UILoader.load(javaClass.getResourceAsStream("/ui.yml")!!, null)
        // The page bar — the two arrows and the readout — is the one part of the gray frame that a
        // screen may fill, because those three cells are the panel's own axis.
        val pageBar = setOf(
            com.meowo.platform.MenuChrome.PREVIOUS_PAGE_SLOT,
            com.meowo.platform.MenuChrome.PAGE_STATUS_SLOT,
            com.meowo.platform.MenuChrome.NEXT_PAGE_SLOT,
        )
        val reserved = com.meowo.platform.MenuChrome.FUNCTION_COLUMN +
            com.meowo.platform.MenuChrome.CLOSE_SLOTS +
            com.meowo.platform.MenuChrome.BACK_SLOTS.filterNot { it in pageBar }
        layout.screens.values.forEach { screen ->
            val fixedButtons = screen.buttons.keys - screen.controlSlots.toSet()
            assertTrue(screen.contentSlots.none { it in fixedButtons }, "${screen.id}: the grid is free")
            assertTrue(screen.buttons.keys.none { it in reserved }) {
                "${screen.id}: reserved slots must stay free"
            }
        }
    }

    @Test fun `only the pages that page carry the page buttons`() {
        val layout = UILoader.load(javaClass.getResourceAsStream("/ui.yml")!!, null)
        layout.screens.values.forEach { screen ->
            val previous = screen.button(com.meowo.platform.MenuChrome.PREVIOUS_PAGE_SLOT)
            val next = screen.button(com.meowo.platform.MenuChrome.NEXT_PAGE_SLOT)
            if (screen.isList) {
                assertEquals("@page-previous", previous?.action, "${screen.id}: goes back a page")
                assertEquals("@page-next", next?.action, "${screen.id}: goes forward a page")
                assertEquals("@none", screen.button(screen.statusSlot)?.action, "${screen.id}: the readout")
            } else {
                assertTrue(
                    previous?.action != "@page-previous",
                    "${screen.id}: a page that does not page has no previous-page action",
                )
                assertTrue(
                    next?.action != "@page-next",
                    "${screen.id}: a page that does not page has no next-page action",
                )
            }
        }
    }

    @Test fun `back is glass, not a config cell`() {
        val layout = UILoader.load(javaClass.getResourceAsStream("/ui.yml")!!, null)
        layout.screens.values.forEach { screen ->
            com.meowo.platform.MenuChrome.BACK_SLOTS.filter { screen.button(it) == null }.forEach { slot ->
                assertNull(screen.button(slot), "${screen.id}: slot $slot is the glass back affordance")
            }
        }
    }

    @Test fun `every screen that pages carries a readout on the axis`() {
        val layout = UILoader.load(javaClass.getResourceAsStream("/ui.yml")!!, null)
        layout.screens.values.filter { it.isList }.forEach { screen ->
            val readout = screen.button(screen.statusSlot)
            assertNotNull(readout, "${screen.id}: a list says where the reader is")
            assertEquals("@none", readout!!.action, "${screen.id}: the readout is a label, not a button")
            assertEquals(5, screen.statusSlot % 9, "${screen.id}: the readout sits on the panel's axis")
        }
    }

    @Test fun `the function keys of every screen fit the gray frame`() {
        val layout = UILoader.load(javaClass.getResourceAsStream("/ui.yml")!!, null)
        layout.screens.values.forEach { screen ->
            val positions = com.meowo.platform.MenuChrome.controlSlots(screen.controlSlots.size, screen.isList)
            assertEquals(screen.controlSlots.size, positions.size, "${screen.id}: the keys do not fit")
            positions.forEach { slot ->
                assertTrue(
                    slot in com.meowo.platform.MenuChrome.BACK_CANDIDATES,
                    "${screen.id}: slot $slot is not gray frame",
                )
            }
            assertTrue(
                positions.none { it == screen.statusSlot },
                "${screen.id}: the readout is not a function key",
            )
        }
    }

    @Test fun `the same function looks the same wherever it appears`() {
        // The shortcuts the map offers are the same shortcuts the sections offer, down to the wording.
        val layout = UILoader.load(javaClass.getResourceAsStream("/ui.yml")!!, null)
        val overview = layout.require("menu-overview")
        listOf(
            21 to layout.require("menu-explore").button(21)!!,
            32 to layout.require("menu-economy").button(23)!!,
        ).forEach { (slot, shortcut) ->
            val top = overview.button(slot)!!
            assertEquals(top.icon, shortcut.icon)
            assertEquals(top.name, shortcut.name)
            assertEquals(top.lore, shortcut.lore)
        }
    }

    @Test fun `the list grid is four rows of five`() {
        val layout = UILoader.load(javaClass.getResourceAsStream("/ui.yml")!!, null)
        assertEquals(20, layout.require("menu-homes").contentSlots.size)
        assertEquals(20, layout.require("shop").contentSlots.size)
        assertEquals(layout.require("menu-homes").contentSlots, layout.require("shop").contentSlots)
    }

    @Test fun `a command template takes the element it was clicked on`() {
        val preset = com.meowo.api.UIAPI.UIElement("CLOCK", "深度工作", emptyList(), "pomodoro start {index}")
        assertEquals("pomodoro start 3", UICommand.fill("pomodoro start {index}", preset, 3))
        assertEquals("pomodoro start \"深度工作\"", UICommand.fill("pomodoro start \"{name}\"", preset, 0))
    }

    @Test fun `every shipped screen places at least one cell`() {
        // A screen with no cells is an empty menu: the frame is drawn and nothing can be clicked. That
        // happened on a real server — a hand-written `ui.yml` screen with a title and no buttons kept
        // winning over the shipped block — so the shipped file is checked for it as well.
        val layout = UILoader.load(javaClass.getResourceAsStream("/ui.yml")!!, null)

        layout.screens.values.forEach { screen ->
            assertTrue(screen.buttons.isNotEmpty(), "${screen.id} ships no buttons, so it can only draw its frame")
        }
    }

    @Test fun `an operator screen with no cells falls back to the shipped one`() {
        // The block a server actually hit: a screen that only restyles the menu and places nothing. The
        // operator's title is not worth an unusable menu, so the shipped screen opens and the log says why.
        val layout = load(
            """
            defaults:
              rows: 6
            screens:
              pomodoro:
                title: my-title
            """.trimIndent(),
        )

        val screen = layout.screen("pomodoro")!!
        assertEquals("pomodoro-main-title", screen.title, "the shipped screen must be used")
        assertTrue(screen.buttons.containsKey(10), "the shipped cell must be there: ${screen.buttons.keys}")
        assertTrue(layout.warnings.any { it.contains("pomodoro") }, "the fallback must be said out loud: ${layout.warnings}")
    }

    @Test fun `an operator screen with its own cells still wins`() {
        val layout = load(
            """
            defaults:
              rows: 6
            screens:
              pomodoro:
                title: my-title
                buttons:
                  10: { icon: CLOCK, name: my-name, action: "pomodoro start" }
            """.trimIndent(),
        )

        val screen = layout.screen("pomodoro")!!
        assertEquals("my-title", screen.title)
        assertEquals("my-name", screen.buttons.getValue(10).name)
        assertTrue(layout.warnings.isEmpty(), "a real customisation is not a warning: ${layout.warnings}")
    }

    @Test fun `a template also takes values the module knows and the config does not`() {
        // A home screen's commands need the slot of the home being shown, which only the module holds; the
        // command still lives in `ui.yml`, so the layout stays in the config.
        val filled = UICommand.fill("home {slot}", null, -1, mapOf("slot" to "7"))
        assertEquals("home 7", filled)
        // Element placeholders still work alongside them.
        val preset = com.meowo.api.UIAPI.UIElement("CLOCK", "深度工作", emptyList(), "x")
        assertEquals("home 7/深度工作", UICommand.fill("home {slot}/{name}", preset, 0, mapOf("slot" to "7")))
    }

    @Test fun `a template with an unknown placeholder is left alone rather than blanked`() {
        // Blanking it would run a different command than the one written, which is worse than a visible typo.
        val preset = com.meowo.api.UIAPI.UIElement("CLOCK", "n", emptyList(), "x {nope}")
        assertEquals("x {nope}", UICommand.fill("x {nope}", preset, 0))
    }

    @Test fun `a plain action is a command and an at-sign action is a built-in`() {
        assertEquals(UIAction.Command("pomodoro start"), UIAction.parse("/pomodoro start"))
        assertEquals(UIAction.Builtin(UIBuiltin.BACK), UIAction.parse("@back"))
        assertEquals(UIAction.Builtin(UIBuiltin.PAGE_NEXT), UIAction.parse("@PAGE-NEXT"), "case should not matter")
        val error = assertThrows(IllegalArgumentException::class.java) { UIAction.parse("@nope") }
        assertTrue(error.message!!.contains("@back"), "the error should list the tokens: ${error.message}")
        assertThrows(IllegalArgumentException::class.java) { UIAction.parse("  ") }
    }
}
