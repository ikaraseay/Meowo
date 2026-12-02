package com.meowo.core

import com.meowo.api.FocusAPI
import com.meowo.platform.CommandRouter
import com.meowo.platform.MenuChrome
import com.meowo.platform.Messages
import com.meowo.platform.PlatformHost
import com.meowo.pomodoro.PomodoroContext
import com.meowo.pomodoro.PomodoroSettings
import com.meowo.pomodoro.domain.SessionState
import com.meowo.shared.event.EventBus
import org.bukkit.Bukkit
import org.bukkit.Location
import org.bukkit.Material
import org.bukkit.entity.Player
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockbukkit.mockbukkit.MockBukkit
import org.mockbukkit.mockbukkit.ServerMock
import org.mockbukkit.mockbukkit.entity.PlayerMock
import java.util.Locale

/**
 * End-to-end wiring for the pomodoro context under a mocked server: the context boots against a real
 * SQLite file, registers both command routes, ticks, and drives a session through its whole cycle.
 *
 * This is the layer that catches composition mistakes a unit test cannot see — a wrong argument order
 * in a settings constructor, a route registered under a name `plugin.yml` does not declare, a listener
 * that throws on the first tick. Each of those compiles, and each of those is a dead feature in
 * production.
 */
class PomodoroIntegrationTest {

    /**
     * Slot constants, named so a failure says *which function* moved rather than which integer did.
     * They mirror the 5×4 feature area and the glass frame.
     */
    private companion object {
        const val STATUS_CORE = 50

        /** The editor's field cells, as the config names them. */
        const val NAME_HEAD = 12
        const val WORK_HEAD = 13
        const val BREAK_HEAD = 14
        const val LONG_BREAK_HEAD = 15
        const val SESSIONS_HEAD = 16
        const val ICON_HEAD = 21
        const val RESET_HEAD = 22

        /** The editor's action crystals, as the config names them. */
        const val SAVE_CRYSTAL = 38
        const val DUPLICATE_CRYSTAL = 40
        const val DELETE_CRYSTAL = 42
        const val BACK_CRYSTAL = 44

        const val CLOSE_CRYSTAL = 47

        /** The confirmation page's two pillars: the mirror pair of the gray frame. */
        const val CONFIRM_NO = 11
        const val CONFIRM_YES = 17
    }

    open class TestPlugin : org.bukkit.plugin.java.JavaPlugin()


    private lateinit var server: ServerMock
    private lateinit var plugin: TestPlugin
    private lateinit var host: PlatformHost
    private lateinit var context: PomodoroContext
    private lateinit var screens: FakeUI
    private lateinit var player: PlayerMock

    /** Everything the server has said to the player. `nextMessage()` drains, so it is buffered. */
    private val said = mutableListOf<String>()

    /**
     * One-minute rounds, so a whole cycle can be driven by ticking the scheduler. Sixty seconds is the
     * floor the domain enforces, which makes this the shortest legal preset rather than a magic number.
     */
    private val settings = PomodoroSettings(
        maxDistance = 8.0,
        builtinPresets = listOf(
            PomodoroSettings.BuiltinPreset("standard", "Standard", "CLOCK", false, 60, 60, 120, 2),
        ),
    )

    @BeforeEach
    fun setup() {
        server = MockBukkit.mock()
        plugin = MockBukkit.loadWith(TestPlugin::class.java, java.io.File("build/resources/main/plugin.yml"))
        plugin.description.permissions.forEach { server.pluginManager.addPermission(it) }
        val messages = Messages(plugin).apply { load("zh_CN") }
        host = PlatformHost(plugin, EventBus { _, error -> throw error }, CommandRouter(messages), messages)
        player = server.addPlayer("Timer").apply { setLocale(Locale.SIMPLIFIED_CHINESE) }
        player.addAttachment(plugin, "meowo.pomodoro", true)
        screens = FakeUI(messages)
        // A cell names its command the way a player would type it (`pomodoro presets`); the router path is
        // what the test harness already uses.
        screens.dispatch = { _, line -> command(*line.removePrefix("pomodoro ").split(" ").filter { it.isNotEmpty() }.toTypedArray()) }
        context = PomodoroContext(host, settings, ui = { screens })
        context.start()
    }

    @AfterEach
    fun close() {
        try {
            if (::context.isInitialized) context.close()
        } finally {
            MockBukkit.unmock()
        }
    }

    // ── helpers ──────────────────────────────────────────────────────────────────────────────

    private fun command(vararg args: String) {
        host.commands.onCommand(player, plugin.getCommand("meowo")!!, "meowo", arrayOf("pomodoro", *args))
    }

    /** One second of the context's ticker (which runs every 20 server ticks). */
    private fun turn() {
        server.scheduler.performTicks(20)
        drainMessages()
    }

    private fun drainMessages() {
        while (true) {
            val line = player.nextMessage() ?: break
            said += line
        }
    }

    private fun pump(condition: () -> Boolean) {
        val deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(5)
        while (!condition()) {
            assertTrue(
                System.nanoTime() < deadline,
                "pomodoro operation timed out; page=${screens.page?.title}; said=$said",
            )
            server.scheduler.performTicks(1)
            drainMessages()
            Thread.sleep(2)
        }
    }

    private fun mainMenu() {
        screens.page = null
        command("gui")
        pump { screens.page != null }
    }

    private fun click(slot: Int, right: Boolean = false, shift: Boolean = false) {
        // The double dispatches the click the way the renderer does, so this exercises the same path a
        // player's click takes: a gesture picks the action, and the action is a command or a built-in.
        screens.click(slot, right, shift)
        server.scheduler.performTicks(1)
        drainMessages()
    }

    /**
     * The cell of the recipe list at [index].
     *
     * The list holds the **create entry first** and the recipes after it, so index 0 is the way to
     * make a new one and index 1 is the built-in recipe.
     */
    private fun listSlot(index: Int): Int = screens.drawnListSlots.getOrElse(index) { -1 }

    /** Clicks the cell whose name says [fragment]; the cells are found by what they say. */
    private fun clickNamed(fragment: String, right: Boolean = false, shift: Boolean = false) {
        val slot = screens.slotNamed(fragment)
        assertTrue(slot >= 0, "no cell says '$fragment'")
        click(slot, right, shift)
    }

    /** Clicks the cell showing [material]; used where two labels share a word ("工作" also names the sessions). */
    private fun clickItem(material: Material, right: Boolean = false, shift: Boolean = false) {
        val slot = screens.slotWith(material)
        assertTrue(slot >= 0, "no cell shows $material")
        click(slot, right, shift)
    }

    /**
     * Whether a gallery cell holds a preset rather than an empty socket.
     *
     * Every cell of the content grid is filled once the page is drawn — empty ones with a white socket —
     * so `buttons.containsKey(slot)` says nothing about whether a preset is there.
     */
    private fun hasPresetAt(slot: Int): Boolean =
        screens.page!!.buttons[slot]?.item?.type?.let { it != Material.WHITE_STAINED_GLASS_PANE } ?: false

    private fun session() = context.sessionOf(player.uniqueId)

    private fun state() = session()?.state

    private fun sawText(fragment: String) = said.any { it.contains(fragment) }

    // ── routing and assembly ─────────────────────────────────────────────────────────────────

    @Test fun `the context registers both routes under the declared permission`() {
        assertTrue(host.commands.hasRoute("pomodoro"), "the /pomodoro route must exist")
        assertTrue(host.commands.hasRoute("pomo"), "the /pomo route must exist")
        assertEquals("meowo.pomodoro", host.commands.permissionOf("pomodoro"))
        assertEquals("pomodoro", host.commands.ownerOf("pomodoro"))
    }

    @Test fun `the timer screen is the recipe list with three verbs on the rail`() {
        mainMenu()
        val page = screens.page!!
        assertEquals("番茄钟", page.title)
        assertEquals(6, page.rows)
        assertEquals(Material.PAPER, page.buttons[STATUS_CORE]?.item?.type)
        assertTrue(page.buttons.containsKey(CLOSE_CRYSTAL), "the always-visible close must be there")
        // Three verbs, and only three: the recipes are the screen, the session is the rail.
        listOf("暂停计时", "进入休息", "结束本次").forEach { verb ->
            assertTrue(screens.slotNamed(verb) >= 0, "the $verb key must exist")
        }
        // The verbs live on the gray frame, never in the white area.
        val verbs = listOf("暂停计时", "进入休息", "结束本次").map { screens.slotNamed(it) }
        assertTrue(MenuChrome.CONTENT_SLOTS.none { it in verbs }, "a verb sat in the recipe area")
    }

    @Test fun `the space between the recipes is empty, not decorated`() {
        // A cell that does nothing is white glass, never a dead item with an empty tooltip.
        mainMenu()
        val page = screens.page!!
        MenuChrome.CONTENT_SLOTS.filterNot { it in screens.drawnListSlots }.forEach { slot ->
            val cell = page.buttons.getValue(slot)
            assertEquals(Material.WHITE_STAINED_GLASS_PANE, cell.item.type, "the cell at $slot is filler")
            assertEquals("", cell.action)
        }
        assertEquals(Material.WHITE_STAINED_GLASS_PANE, page.buttons[1]?.item?.type)
    }

    @Test fun `the timer opens with the built-in recipe when no custom presets exist`() {
        mainMenu()
        assertEquals(2, screens.elements.size, "the create entry and the built-in recipe")
        assertTrue(screens.elements[1].name.contains("Standard"))
    }

    @Test fun `the create entry sits in the middle of the recipe list`() {
        mainMenu()
        // Creating a recipe is the first thing a player does when the library does not hold the one
        // they want, so it is the first cell of the list — and the first cell is the middle one.
        assertEquals("pomodoro-action-create", screens.elements.first().name)
        assertEquals(listSlot(0), screens.drawnListSlots.first())
    }

    /**
     * Every page must address only slots its own inventory has.
     *
     * A slot past the last row is not a cosmetic slip: it is handed to the menu adapter as a position
     * that does not exist. The three-row confirmation was doing exactly that — its pillars were drawn
     * at a fixed height, so a "foot" landed on slot 29 of a 27-slot chest.
     */
    @Test fun `every page stays inside its own inventory`() {
        val pages = mutableListOf<FakeUI.Page>()

        mainMenu()
        pages += screens.page!!

        openCreator()
        pages += screens.page!!

        // The three-row confirmation, reached the way a player reaches it.
        createPreset()
        click(listSlot(2), shift = true)
        pump { screens.page?.title == "确认删除" }
        pages += screens.page!!

        pages.forEach { page ->
            val size = page.rows * 9
            val outside = page.buttons.keys.filter { it !in 0 until size }
            assertTrue(outside.isEmpty(), "\"${page.title}\" addresses slots outside its $size slots: $outside")
        }
        assertTrue(pages.size >= 3, "the dump must cover every page shape")
    }

    // ── starting ─────────────────────────────────────────────────────────────────────────────

    @Test fun `the recipe list holds the built-in preset and clicking it starts a session`() {
        mainMenu()
        click(listSlot(1))
        pump { state() == SessionState.WORK }
        assertEquals("standard", session()!!.preset.id)
        assertEquals(1, session()!!.workSession)
        assertEquals(60, session()!!.secondsLeft)
        assertTrue(sawText("Standard"), "the start line should name the preset; said=$said")
    }

    @Test fun `the pause key becomes a resume key while the timer is held`() {
        command("start", "standard")
        pump { state() == SessionState.WORK }
        command("pause")
        assertEquals(SessionState.PAUSED, state())
        mainMenu()
        assertTrue(screens.slotNamed("继续专注") >= 0, "the held timer must offer to be resumed")
        clickNamed("继续专注")
        server.scheduler.performTicks(1)
        drainMessages()
        assertEquals(SessionState.WORK, state(), "a paused timer resumes from the rail")
    }

    @Test fun `start by name resolves a built-in preset`() {
        command("start", "standard")
        pump { state() == SessionState.WORK }
        assertEquals("Standard", session()!!.preset.name)
    }

    @Test fun `start by an unknown name is refused and creates nothing`() {
        command("start", "does-not-exist")
        pump { said.isNotEmpty() }
        assertNull(session())
        assertTrue(sawText("does-not-exist"), "the refusal should name what was asked for")
    }

    @Test fun `starting with no preset name opens the colonnade instead`() {
        command("start")
        pump { screens.page != null }
        assertNull(session())
        assertEquals("番茄钟", screens.page!!.title)
    }

    @Test fun `the presets verb opens the same recipe list`() {
        command("presets")
        pump { screens.page?.title == "番茄钟" }
        assertEquals("pomodoro-action-create", screens.elements.first().name)
    }

    // ── control ──────────────────────────────────────────────────────────────────────────────

    @Test fun `pause then resume keeps the remaining seconds`() {
        command("start", "standard")
        pump { state() == SessionState.WORK }
        turn()
        turn()
        command("pause")
        assertEquals(SessionState.PAUSED, state())
        val frozen = session()!!.secondsLeft
        turn()
        assertEquals(frozen, session()!!.secondsLeft, "a paused clock must not advance")
        command("resume")
        assertEquals(SessionState.WORK, state())
        assertEquals(frozen, session()!!.secondsLeft)
    }

    @Test fun `pause is refused during the waiting phase`() {
        command("start", "standard")
        pump { state() == SessionState.WORK }
        repeat(60) { turn() }
        assertEquals(SessionState.WORK_COMPLETED, state())
        command("pause")
        pump { sawText("不能暂停") }
        assertEquals(SessionState.WORK_COMPLETED, state())
    }

    @Test fun `next is refused outside the waiting phase`() {
        command("start", "standard")
        pump { state() == SessionState.WORK }
        command("next")
        pump { sawText("工作完成") }
        assertEquals(SessionState.WORK, state())
    }

    @Test fun `stop ends the session and a second stop reports nothing to stop`() {
        command("start", "standard")
        pump { state() == SessionState.WORK }
        command("stop")
        assertEquals(SessionState.STOPPED, state())
        command("stop")
        pump { sawText("没有进行中的番茄钟") }
    }

    @Test fun `the full cycle runs work to break to long break and back to work`() {
        command("start", "standard")
        pump { state() == SessionState.WORK }

        repeat(60) { turn() }                    // round 1 work ends
        assertEquals(SessionState.WORK_COMPLETED, state())
        command("next")
        assertEquals(SessionState.BREAK, state())
        assertEquals(2, session()!!.workSession)

        repeat(60) { turn() }                    // break ends, round 2 begins
        assertEquals(SessionState.WORK, state())
        assertEquals(2, session()!!.workSession)

        repeat(60) { turn() }                    // round 2 work ends
        assertEquals(SessionState.WORK_COMPLETED, state())
        command("next")
        assertEquals(SessionState.LONG_BREAK, state())
        assertEquals(1, session()!!.workSession, "a long break resets the round counter")

        repeat(120) { turn() }                   // long break ends, a new cycle begins
        assertEquals(SessionState.WORK, state())
    }

    // ── the drift guard ──────────────────────────────────────────────────────────────────────

    @Test fun `drifting past max-distance auto-pauses and never drags the player back`() {
        command("start", "standard")
        pump { state() == SessionState.WORK }
        player.teleport(Location(player.world, 400.0, 64.0, 400.0))
        // The per-second guard is the safety net; it must catch a player whose position changed
        // without a move event ever reaching the handler.
        turn()
        assertEquals(SessionState.PAUSED, state(), "straying must pause the timer")
        assertTrue(sawText("离开"), "and say why; said=$said")
        assertTrue(player.location.x > 300.0, "the plugin must not move the player")
    }

    @Test fun `a plugin teleport out of range pauses before the player has even moved`() {
        command("start", "standard")
        pump { state() == SessionState.WORK }
        val from = player.location
        // Fired while the player is still standing inside the radius, carrying a destination far
        // outside it. Evaluating `event.to` is what makes this pause; reading `player.location` would
        // see the origin and let the teleport through unnoticed.
        server.pluginManager.callEvent(
            org.bukkit.event.player.PlayerTeleportEvent(
                player, from, Location(player.world, 500.0, 64.0, 500.0),
            ),
        )
        drainMessages()
        assertEquals(SessionState.PAUSED, state())
        assertTrue(sawText("离开"), "said=$said")
    }

    @Test fun `staying inside max-distance keeps the timer running`() {
        command("start", "standard")
        pump { state() == SessionState.WORK }
        // Offset from the *actual* start point rather than from an assumed origin: the radius is a
        // 3D sphere (as upstream measures it), so teleporting to an absolute coordinate would also be
        // testing whatever vertical distance the mock's default spawn happens to add.
        val origin = player.location.clone()
        player.teleport(origin.clone().add(1.0, 0.0, 1.0))
        turn()
        assertEquals(SessionState.WORK, state())
    }

    // ── readouts ─────────────────────────────────────────────────────────────────────────────

    @Test fun `visuals toggles a readout, and an unknown knob prints the usage line`() {
        command("visuals", "bossbar", "off")
        pump { sawText("关闭进度条") }
        command("visuals", "bossbar", "on")
        pump { sawText("开启进度条") }
        command("visuals", "hat", "on")
        pump { sawText("/pomodoro visuals") }
    }

    @Test fun `visuals without a state is a usage error rather than a silent disable`() {
        command("visuals", "bossbar")
        pump { sawText("/pomodoro visuals") }
    }

    @Test fun `the settings switches name the pomodoro they control`() {
        // The two switches live in the personal-settings panel, beside unrelated settings. Their
        // labels have to say which feature they belong to; "屏幕标题" alone reads like a menu title.
        assertTrue(
            host.messages.text(player, "pomodoro-toggle-bossbar-on").contains("番茄钟"),
            "the bossbar switch must name the pomodoro",
        )
        assertTrue(
            host.messages.text(player, "pomodoro-toggle-title-off").contains("番茄钟"),
            "the title switch must name the pomodoro",
        )
    }

    // ── the readout toggles must not go stale ────────────────────────────────────────────────

    /**
     * The readouts are **switches**, and switches live with the other switches.
     *
     * They used to sit on the timer screen, where they pushed the recipes aside and left the screen
     * with nine verbs on it. The timer screen now carries three, and the two display switches are in
     * the personal settings panel.
     */
    @Test fun `the timer screen carries no readout switches`() {
        mainMenu()
        listOf("番茄钟进度条", "番茄钟屏幕标题").forEach { label ->
            assertTrue(screens.slotNamed(label) < 0, "the $label switch must not be on the timer screen")
        }
    }

    @Test fun `a phase change repaints the colonnade that is showing it`() {
        command("start", "standard")
        pump { state() == SessionState.WORK }
        mainMenu()
        val refreshesBefore = screens.refreshes
        // Drain the work phase; the transition has to reach the page the player is looking at.
        repeat(60) { turn() }
        assertTrue(screens.refreshes > refreshesBefore, "a boundary crossing must repaint the menu")
    }

    // The title cadence and its fade times are pinned in the pomodoro module instead:
    // `TitleThrottleTest` for "when is it re-sent" and `PomodoroVisualsTest` for "with what stay time".
    // A mocked player records only the title text, so a cadence assertion here would be measuring the
    // mock's bookkeeping rather than the readout a client receives.

    // ── navigation must be findable, and never the scenery ───────────────────────────────────

    /**
     * The dark frame goes back, and the pink panes close the menu.
     */
    @Test fun `each timer page uses the same slots for navigation`() {
        val pages = mutableListOf<FakeUI.Page>()
        mainMenu(); pages += screens.page!!
        openCreator(); pages += screens.page!!
        createPreset(); click(listSlot(2), shift = true); pump { screens.page?.title == "确认删除" }
        pages += screens.page!!

        pages.forEach { page ->
            val asking = page.title == "确认删除"
            assertEquals("@back", page.buttons[BACK_CRYSTAL]?.action)
            assertEquals("@close", page.buttons[CLOSE_CRYSTAL]?.action)
            if (asking) {
                assertEquals("@cancel", page.buttons[CONFIRM_NO]?.action)
                assertEquals("@confirm", page.buttons[CONFIRM_YES]?.action)
            }
        }
    }

    @Test fun `the frame is glass and carries no tooltip`() {
        val pages = mutableListOf<FakeUI.Page>()
        mainMenu(); pages += screens.page!!
        openCreator(); pages += screens.page!!

        pages.forEach { page ->
            listOf(1, 2, 44).forEach { slot ->
                val cell = page.buttons.getValue(slot)
                assertTrue(
                    cell.item.type in setOf(
                        Material.WHITE_STAINED_GLASS_PANE,
                        Material.PINK_STAINED_GLASS_PANE,
                        Material.GRAY_STAINED_GLASS_PANE,
                    ),
                    "the frame at $slot is glass, was ${cell.item.type}",
                )
                assertTrue(loreOf(cell.item).isEmpty())
                assertTrue(cell.item.itemMeta?.isHideTooltip == true, "glass must not show a tooltip")
            }
            listOf(3, 4, 44).forEach { slot ->
                assertEquals("@back", page.buttons.getValue(slot).action, "dark glass at $slot goes back")
            }
        }
    }

    @Test fun `clicking the rail glass navigates back`() {
        // Editor -> the recipe list, by clicking the glass rather than aiming at one ornament.
        openCreator()
        val before = screens.page!!.title
        click(BACK_CRYSTAL)
        pump { screens.page?.title == "番茄钟" }
        assertNotEquals(before, screens.page!!.title)
    }

    @Test fun `the root screen's glass goes back to the main menu`() {
        mainMenu()
        // Glass means "back" on every screen; on the root the way back is the plugin's main menu.
        assertEquals(Material.GRAY_STAINED_GLASS_PANE, screens.page!!.buttons.getValue(BACK_CRYSTAL)!!.item.type)
        assertEquals("@back", screens.page!!.buttons.getValue(BACK_CRYSTAL)!!.action)
        assertTrue(screens.page!!.buttons.getValue(BACK_CRYSTAL)!!.item.itemMeta?.isHideTooltip == true)
    }

    @Test fun `the recipe list shows the page position at the bottom right`() {
        mainMenu()
        // With a single page there is nothing to turn to, so the rightmost glass cell carries the page
        // count: the paging spot is never empty and never unexplained.
        // There is no second page, so the turn button is not a function: the cell is the frame's
        // glass, and glass goes back.
        assertEquals("@back", screens.page!!.buttons[MenuChrome.NEXT_PAGE_SLOT]?.action)
        assertTrue(loreOf(screens.page!!.buttons.getValue(STATUS_CORE).item).any { it.contains("1 / 1") })
    }

    @Test fun `tooltips do not leak raw colour codes`() {
        mainMenu()
        // The bundle writes these lines with `§` codes. Building an item name with `Component.text`
        // printed them literally, so a lore line read "§7回到上一层" on screen.
        val lore = loreOf(screens.page!!.buttons.getValue(BACK_CRYSTAL)!!.item)
        assertTrue(lore.isEmpty(), "the glass back affordance has no tooltip")
        screens.page!!.buttons.values.forEach { cell ->
            loreOf(cell.item).forEach { line ->
                assertFalse(line.contains('§'), "a raw colour code reached the tooltip: $line")
            }
        }
    }

    @Test fun `no page paints scenery over a function`() {
        val scenery = setOf(Material.GRAY_STAINED_GLASS_PANE, Material.PURPLE_STAINED_GLASS_PANE,
            Material.PINK_STAINED_GLASS_PANE, Material.WHITE_STAINED_GLASS_PANE, Material.AMETHYST_SHARD)

        mainMenu()
        // The recipes are the screen; none of them may be painted over.
        screens.drawnListSlots.forEach { slot ->
            assertFalse(
                screens.page!!.buttons.getValue(slot).item.type in scenery,
                "the recipe at $slot was painted over",
            )
        }

        openCreator()
        // The fields are content now: the renderer centres them in the white area, so a field is
        // found by what it says rather than by the slot number the config names it with.
        listOf("名称", "工作", "短休息", "长休息", "轮工作", "图标").forEach { label ->
            val slot = screens.slotNamed(label)
            assertTrue(slot >= 0, "the editor field '$label' must exist")
            assertFalse(
                screens.page!!.buttons.getValue(slot).item.type in scenery,
                "the editor field '$label' at $slot was painted over",
            )
        }

        createPreset()
        click(listSlot(2), shift = true)
        pump { screens.page?.title == "确认删除" }
        listOf("算了", "确认删除").forEach { label ->
            val slot = screens.slotNamed(label)
            assertTrue(slot >= 0, "the confirmation's '$label' pillar must exist")
            assertFalse(
                screens.page!!.buttons.getValue(slot).item.type in scenery,
                "the confirmation's pillar '$label' at $slot was painted over, leaving the question unanswerable",
            )
        }
    }

    @Test fun `the frame is dark glass and the interior is white`() {
        assertEquals(Material.GRAY_STAINED_GLASS_PANE, MenuChrome.frame(6)[17]!!.type)
        assertEquals(Material.WHITE_STAINED_GLASS_PANE, MenuChrome.frame(6)[1]!!.type)
        assertEquals(Material.WHITE_STAINED_GLASS_PANE, MenuChrome.frame(6)[12]!!.type)
    }

    @Test fun `an unused cell of a list is a quiet socket`() {
        // A hole reads as broken and a button reads as an entry. A nameless white pane reads as "there is
        // room for one here", which is what an empty cell of a list is.
        mainMenu()
        val empty = MenuChrome.CONTENT_SLOTS.first { it !in screens.drawnListSlots }
        val cell = screens.page!!.buttons.getValue(empty)
        assertEquals(Material.WHITE_STAINED_GLASS_PANE, cell.item.type)
        assertEquals("", cell.action)
        assertTrue(cell.item.itemMeta?.isHideTooltip == true)
    }

    private fun textOf(slot: Int): String =
        plain(screens.page!!.buttons.getValue(slot).item.itemMeta?.displayName())

    private fun loreOf(item: org.bukkit.inventory.ItemStack): List<String> =
        item.itemMeta?.lore()?.map { plain(it) }.orEmpty()

    private fun plain(component: net.kyori.adventure.text.Component?): String =
        component?.let {
            net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(it)
        }.orEmpty()

    @Test fun `stats reports the accumulated focus time`() {
        command("start", "standard")
        pump { state() == SessionState.WORK }
        command("stats")
        // Waiting on the reply itself, not on "some message arrived": the start line is already in
        // the buffer, and asserting off it would pass before the query ever came back.
        pump { sawText("专注") }
    }

    @Test fun `an unknown verb prints the usage line`() {
        command("wibble")
        pump { sawText("/pomodoro") }
    }

    // ── the preset editor ────────────────────────────────────────────────────────────────────

    /**
     * Opens the creator from the recipe list and waits for the editor page.
     *
     * The create entry is the first cell of the list, so it is the one in the middle.
     */
    private fun openCreator() {
        mainMenu()
        click(listSlot(0))
        pump { screens.page?.title == "新建预设" }
    }

    /** Creates a custom preset through the editor and returns to the recipe list. */
    private fun createPreset(workMinutes: Int = 1) {
        openCreator()
        repeat(workMinutes) { clickItem(Material.IRON_PICKAXE) }
        clickNamed("保存")
        pump { screens.page?.title == "番茄钟" }
    }

    @Test fun `a custom preset is created in the editor and can then be started`() {
        openCreator()
        clickItem(Material.IRON_PICKAXE) // work duration +1 minute (the seed is 60 seconds)
        clickNamed("轮工作")     // sessions +1 (the seed is 2)
        clickNamed("保存")

        pump { screens.page?.title == "番茄钟" }
        // The create entry first, then the built-in, then the custom one the editor just wrote.
        click(listSlot(2))
        pump { state() == SessionState.WORK }
        assertEquals(120, session()!!.preset.workSeconds, "the edited work duration must be used")
        assertEquals(3, session()!!.preset.sessions, "and the edited round count")
        assertFalse(session()!!.preset.builtin, "a custom preset must not claim to be built-in")
    }

    /**
     * The editor's fields carry their **values**.
     *
     * A name that carries a number cannot be a language key, so a key with a placeholder in it used
     * to reach the player as "工作 {0} 分钟". The cell says what the value is.
     */
    @Test fun `the editor's fields show their values rather than their placeholders`() {
        openCreator()
        val field = screens.page!!.buttons.getValue(screens.slotWith(Material.IRON_PICKAXE))
        val name = plain(field.item.itemMeta?.displayName())
        assertTrue(name.contains("1"), "the work field must carry its number, was: $name")
        assertFalse(name.contains("{0}"), "a placeholder reached the player: $name")
    }

    @Test fun `an edited duration is clamped at the one-minute floor`() {
        openCreator()
        repeat(5) { clickItem(Material.IRON_PICKAXE, right = true) }   // already at 60s, the domain floor
        clickNamed("保存")
        pump { screens.page?.title == "番茄钟" }
        click(listSlot(2))
        pump { state() == SessionState.WORK }
        assertEquals(60, session()!!.preset.workSeconds, "the domain floor must hold")
    }

    @Test fun `discarding a new preset leaves nothing stored`() {
        openCreator()
        click(BACK_CRYSTAL)
        pump { screens.page?.title == "番茄钟" }
        // Only the built-in and the create entry remain in the list.
        assertEquals(2, screens.elements.size, "a discarded draft must not be stored")
    }

    @Test fun `editing a stored preset changes the stored row rather than adding one`() {
        createPreset(workMinutes = 1)                    // 60s + 1 minute = 120s
        click(listSlot(2), right = true)                 // right-click opens the editor
        pump { screens.page?.title == "编辑预设" }
        clickItem(Material.IRON_PICKAXE, right = true)    // 120s back to 60s
        clickNamed("保存")
        pump { screens.page?.title == "番茄钟" }
        assertEquals(3, screens.elements.size, "editing must not add a preset")

        click(listSlot(2))
        pump { state() == SessionState.WORK }
        assertEquals(60, session()!!.preset.workSeconds, "the stored preset must have been updated")
    }

    @Test fun `the editor resets the numbers without touching the name`() {
        createPreset(workMinutes = 6)                    // 60s + 6 minutes = 420s
        click(listSlot(2), right = true)
        pump { screens.page?.title == "编辑预设" }
        clickNamed("恢复默认")
        pump { sawText("恢复") }
        clickNamed("保存")
        pump { screens.page?.title == "番茄钟" }
        click(listSlot(2))
        pump { state() == SessionState.WORK }
        assertEquals(60, session()!!.preset.workSeconds, "reset returns to the built-in default")
    }

    // ── copying and deleting ─────────────────────────────────────────────────────────────────

    @Test fun `right-clicking a built-in preset copies it instead of editing it`() {
        mainMenu()
        click(listSlot(1), right = true)   // built-ins cannot be edited, so this copies
        pump { screens.page?.title == "新建预设" }
        // The copy is a draft until saved, and it is a custom preset, not the built-in.
        clickNamed("保存")
        pump { screens.page?.title == "番茄钟" }
        click(listSlot(2))
        pump { state() == SessionState.WORK }
        assertFalse(session()!!.preset.builtin, "a copy of a built-in must be an editable custom preset")
        assertEquals(60, session()!!.preset.workSeconds)
    }

    @Test fun `the editor can save a duplicate that does not collide with the original name`() {
        createPreset()
        click(listSlot(2), right = true)
        pump { screens.page?.title == "编辑预设" }
        clickNamed("存为副本")
        pump { sawText("已存为") }
        // Two custom presets now, under different labels.
        pump { screens.page?.title == "编辑预设" }
        click(BACK_CRYSTAL)
        pump { screens.page?.title == "番茄钟" }
        assertEquals(4, screens.elements.size, "the original stays and the copy is added")
    }

    @Test fun `deleting a custom preset asks first and then removes it`() {
        createPreset()
        click(listSlot(2), shift = true)
        pump { screens.page?.title == "确认删除" }
        // Backing out leaves the preset alone.
        click(CONFIRM_NO)
        pump { screens.page?.title == "番茄钟" }
        assertTrue(hasPresetAt(listSlot(2)), "cancelling must not delete")

        click(listSlot(2), shift = true)
        pump { screens.page?.title == "确认删除" }
        click(CONFIRM_YES)
        pump { sawText("已删除") }
        pump { screens.page?.title == "番茄钟" }
        assertEquals(2, screens.elements.size, "confirming must delete it")
    }

    @Test fun `a built-in preset cannot be deleted even by shift-clicking it`() {
        mainMenu()
        click(listSlot(1), shift = true)
        // No confirmation page, no deletion: the built-in is still there.
        server.scheduler.performTicks(1)
        drainMessages()
        assertTrue(
            hasPresetAt(listSlot(1)),
            "a built-in must survive a delete gesture; said=$said",
        )
        assertTrue(said.isEmpty() || !sawText("已删除"), "and must not claim to have deleted it")
    }

    // ── lifecycle ────────────────────────────────────────────────────────────────────────────

    @Test fun `re-enabling the context starts from a clean slate`() {
        command("start", "standard")
        pump { state() == SessionState.WORK }
        context.close()
        context = PomodoroContext(host, settings, ui = { screens })
        context.start()
        assertNull(session(), "a stale timer must not resume under a new context")
        // And the routes are back, so the feature works again rather than half-dying on reload.
        assertTrue(host.commands.hasRoute("pomodoro"))
    }

    @Test fun `a reload loads the focus total for players already online`() {
        command("start", "standard")
        pump { state() == SessionState.WORK }
        repeat(60) { turn() }
        assertEquals(SessionState.WORK_COMPLETED, state())
        // The credit is settled on the way out of the completed round, exactly as a player leaves it.
        command("next")
        pump { state() == SessionState.BREAK }

        // A reload has no join event to hang the read on: the context must load everybody who is
        // online, or the chat card and the profile panel would say "0" until they reconnected.
        context.close()
        context = PomodoroContext(host, settings, ui = { screens })
        context.start()
        pump {
            Bukkit.getServicesManager().load(FocusAPI::class.java)
                ?.totalFocusSeconds(player.uniqueId) == 60L
        }
        assertEquals(60L, Bukkit.getServicesManager().load(FocusAPI::class.java)!!.totalFocusSeconds(player.uniqueId))
    }

    @Test fun `a player who quits is forgotten`() {
        command("start", "standard")
        pump { state() == SessionState.WORK }
        player.disconnect()
        // The quit handler stops the session so a returning player starts fresh.
        assertTrue(session() == null || session()!!.state == SessionState.STOPPED)
    }
}
