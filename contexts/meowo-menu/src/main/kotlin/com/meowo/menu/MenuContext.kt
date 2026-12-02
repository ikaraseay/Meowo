package com.meowo.menu

import com.meowo.api.AvatarAPI
import com.meowo.api.EconomyAPI
import com.meowo.api.FocusAPI
import com.meowo.api.HomeMenuAPI
import com.meowo.api.MenuAPI
import com.meowo.api.PlayerGender
import com.meowo.api.PlayerGenderAPI
import com.meowo.api.UIAPI
import com.meowo.api.UIBindings
import com.meowo.api.chat.ChatModerationAPI
import com.meowo.api.event.AvatarChanged
import com.meowo.platform.ChatLine
import com.meowo.platform.Durations
import com.meowo.platform.PlatformHost
import com.meowo.platform.Route
import com.meowo.platform.Timestamps
import com.meowo.shared.lifecycle.Context
import net.kyori.adventure.key.Key
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.event.ClickEvent
import net.kyori.adventure.text.event.HoverEvent
import net.kyori.adventure.text.format.NamedTextColor
import org.bukkit.Bukkit
import org.bukkit.Material
import org.bukkit.Statistic
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.HandlerList
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerSwapHandItemsEvent
import org.bukkit.inventory.ItemStack
import org.bukkit.plugin.ServicePriority
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Routes the main menu and homes overview. `ui.yml` owns their layout, and this context supplies
 * per-player state and handles page links shared in chat.
 */
class MenuContext(private val host: PlatformHost) : Context, Listener, MenuAPI {
    override val id = "menu"
    private val active = AtomicBoolean(false)
    private val resources = mutableListOf<AutoCloseable>()
    private val lastShared = mutableMapOf<UUID, Long>()

    /** Resolved per open, so the composition root's ordering cannot leave a stale null behind. */
    private val ui: () -> UIAPI? = { Bukkit.getServicesManager().load(UIAPI::class.java) }

    override fun start() {
        active.set(true)
        Bukkit.getPluginManager().registerEvents(this, host.plugin)
        Bukkit.getServicesManager().register(MenuAPI::class.java, this, host.plugin, ServicePriority.Normal)
        resources += AutoCloseable {
            HandlerList.unregisterAll(this)
            Bukkit.getServicesManager().unregister(MenuAPI::class.java, this)
        }
        resources += host.commands.register("menu", "menu", object : Route {
            override val permission = "meowo.menu"
            override fun execute(sender: CommandSender, args: List<String>) {
                if (sender !is Player) {
                    host.messages.send(sender, "player-only")
                    return
                }
                if (!active.get() || !sender.isOnline) return
                val section = Section.of(args.firstOrNull())
                when (args.firstOrNull()) {
                    // The way back is remembered by the UI module, so this command only says which page
                    // of the list to open.
                    "homes" -> openHomes(sender.uniqueId, args.getOrNull(1)?.toIntOrNull()?.minus(1) ?: 0)
                    "share" -> {
                        val target = args.getOrNull(1)
                        val shared = Section.of(target)
                        when {
                            shared != null -> share(sender, shared.label, shared.slug)
                            target == "homes" && host.commands.isVisible(sender, "home") -> {
                                val page = args.getOrNull(2)?.toIntOrNull()?.coerceAtLeast(1) ?: 1
                                share(sender, "menu-item-homes", "homes $page")
                            }
                            else -> host.messages.send(sender, "menu-unavailable")
                        }
                    }
                    "gender" -> setGender(sender, args.getOrNull(1))
                    "mail" -> runChatShortcut(sender, "mail")
                    "commands" -> runChatShortcut(sender, "help")
                    "profile" -> openProfile(sender)
                    "focus" -> toggleReadout(sender, args.getOrNull(1))
                    "hand" -> showHand(sender)
                    null -> main(sender)
                    else -> if (section != null) main(sender, section) else host.messages.send(sender, "menu-unavailable")
                }
            }
        })
        // A cell that says which way a switch is set has to be redrawn when the switch moves. The switch
        // lives in the `avatar` context and this one may not import it (红线 §2), so the change arrives as
        // a notification and the menu redraws itself.
        resources += host.events.subscribe(AvatarChanged::class.java) { event ->
            val player = Bukkit.getPlayer(event.player) ?: return@subscribe
            if (!active.get() || !player.isOnline) return@subscribe
            ui()?.refresh(event.player, Section.SETTINGS.screen, avatarCells(player))
        }
    }

    private fun main(player: Player, section: Section = Section.OVERVIEW) {
        if (!active.get() || !player.isOnline) return
        val ui = ui() ?: return
        val overrides = when (section) {
            Section.SETTINGS -> buildMap {
                if (!host.commands.hasRoute("nickname")) put(CELL_NICKNAME, hidden)
                putAll(avatarCells(player))
                putAll(genderCells(player))
                putAll(readoutCells(player))
            }
            Section.PROFILE -> profileCells(player)
            else -> emptyMap()
        }
        // A backpack page opens **beside** the menu rather than replacing it: the menu stays where
        // it was, and the panel is drawn next to it.
        if (section.backpack && ui.openBackpack(player.uniqueId, section.screen, overrides)) return
        ui.open(
            player.uniqueId, section.screen,
            overrides = overrides,
            bindings = UIBindings(
                onClose = { player.closeInventory() },
            ),
            values = mapOf("section" to section.slug),
        )
    }

    /**
     * The player's own record.
     *
     * Everything here is **about the player**: who they are, when they arrived, how long they have
     * been here, and what they have earned — money, and the focus they have logged.
     *
     * The balance is the one value that cannot be read on the spot: the economy answers on its own
     * worker, so the panel opens with a placeholder and is redrawn when the number arrives. A
     * panel that waited for the answer would delay the menu for every reader to see one number.
     */
    private fun openProfile(player: Player) {
        main(player, Section.PROFILE)
        refreshBalance(player)
    }

    private fun refreshBalance(player: Player) {
        val economy = Bukkit.getServicesManager().load(EconomyAPI::class.java) ?: return
        host.reply(player, economy.balance(player.uniqueId), active::get) { amount ->
            ui()?.refresh(player.uniqueId, Section.PROFILE.screen, profileCells(player, host.money(amount)))
        }
    }

    /**
     * The profile, as **one card**.
     *
     * The panel used to draw one item per line, which turned a short record into eight pictures and
     * made the player read the same shape twice. The card is one item whose lore holds the common
     * fields, so the white area keeps a single focus and the mailbox remains the only other button.
     *
     * The icon and action are left blank on purpose: the screen owns the picture and the click, and
     * an override that only fills in text has no business choosing either.
     */
    private fun profileCells(player: Player, balance: String? = null): Map<Int, UIAPI.UIElement> {
        val focus = focusService()?.totalFocusSeconds(player.uniqueId) ?: 0L
        val joined = runCatching { player.firstPlayed }.getOrDefault(0L)
        val playtime = runCatching { player.getStatistic(Statistic.PLAY_ONE_MINUTE) }.getOrDefault(0)
        return mapOf(
            CELL_PROFILE to UIAPI.UIElement(
                icon = "",
                name = text(player, "menu-section-profile"),
                lore = listOf(
                    row(player, "menu-profile-name", player.name),
                    row(player, "menu-profile-uuid", player.uniqueId.toString()),
                    row(player, "menu-profile-joined", Timestamps.full(joined)),
                    // The Bukkit statistic counts ticks; treating it as minutes printed a playtime
                    // 1200 times too large and made the old "online for" line look plausible next to it.
                    row(player, "menu-profile-playtime", Durations.fromTicks(playtime.toLong())),
                    row(player, "menu-profile-focus", Durations.short(focus * 1000L)),
                    row(player, "menu-profile-balance", balance ?: text(player, "profile-unknown")),
                ),
                action = "@none",
                skullOwner = player.uniqueId,
            ),
        )
    }

    /** One lore row of the profile card: a grey label and the value beside it. */
    private fun row(player: Player, label: String, value: String): String =
        "§7${text(player, label)} §f$value"

    /**
     * The two focus readouts, as switches.
     *
     * They used to sit on the timer screen, where they crowded out the recipes and left the screen
     * with nine verbs on it. A display switch belongs with the other switches, and the state comes
     * from the focus context rather than from a second copy kept here.
     */
    private fun readoutCells(player: Player): Map<Int, UIAPI.UIElement> {
        val focus = focusService() ?: return emptyMap()
        return mapOf(
            CELL_BOSSBAR to readout("bossbar", focus.bossbarEnabled(player.uniqueId)),
            CELL_TITLE to readout("title", focus.titleEnabled(player.uniqueId)),
        )
    }

    private fun readout(knob: String, on: Boolean): UIAPI.UIElement = UIAPI.UIElement(
        icon = if (on) "LIME_DYE" else "GRAY_DYE",
        name = "pomodoro-toggle-$knob-" + if (on) "on" else "off",
        lore = listOf("pomodoro-click-left"),
    )

    /** Flips one of the two focus readouts and redraws the panel that shows it. */
    private fun toggleReadout(player: Player, which: String?) {
        val focus = focusService()
        if (focus == null || which == null || !focus.toggleReadout(player.uniqueId, which)) {
            host.messages.send(player, "menu-unavailable")
            return
        }
        ui()?.refresh(player.uniqueId, Section.SETTINGS.screen, readoutCells(player))
    }

    private fun focusService() = Bukkit.getServicesManager().load(FocusAPI::class.java)

    private fun share(player: Player, label: String, destination: String) {
        if (!player.hasPermission("meowo.chat.use")) {
            host.messages.send(player, "no-permission")
            return
        }
        if (Bukkit.getServicesManager().load(ChatModerationAPI::class.java)?.isMuted(player.uniqueId) == true) {
            host.messages.send(player, "chat-muted")
            return
        }
        val now = System.currentTimeMillis()
        lastShared.values.removeIf { now - it >= SHARE_COOLDOWN_MILLIS }
        if (player.uniqueId in lastShared) {
            host.messages.send(player, "menu-share-cooldown")
            return
        }
        lastShared[player.uniqueId] = now
        for (recipient in Bukkit.getOnlinePlayers()) {
            if (!recipient.hasPermission("meowo.menu")) continue
            val title = text(recipient, label)
            val open = host.messages.component(recipient, "menu-share-open")
                .clickEvent(ClickEvent.runCommand("/meowo menu $destination"))
            recipient.sendMessage(host.messages.component(recipient, "menu-share-line", player.name, title).append(open))
        }
    }

    /**
     * The item in the player's hand, shown to everyone.
     *
     * The backpack's bottom-right corner holds what the player is carrying, and clicking it puts
     * the item and its lore in the chat — the same way sharing a page does.
     *
     * "The item" means the item itself, not a sentence about it: the name carries the stack as a
     * hover card, so the reader sees the genuine tooltip — the real name, the real lore, the
     * enchantments, the attributes — rendered by the client, exactly as the player holds it. The
     * lore is repeated as text underneath for the readers who never hover anything.
     *
     * The item's own text is cleaned of click and hover events on the way out: an item name is
     * text, and text that runs a command when somebody clicks it is not a name. The hover card is
     * ours — it carries the stack, not a command — so it is added after the cleaning.
     */
    private fun showHand(player: Player) {
        val item = player.inventory.itemInMainHand
        if (item.type == Material.AIR) {
            host.messages.send(player, "menu-hand-empty")
            return
        }
        val meta = item.itemMeta
        // An unnamed item is named by the client ("Torch"), not by this code ("TORCH").
        val named = meta?.displayName() ?: Component.translatable(item.type.translationKey())
        val name = ChatLine.withoutEvents(named).hoverEvent(itemCard(item))
        val lore = meta?.lore().orEmpty().map { ChatLine.withoutEvents(it) }
        for (recipient in Bukkit.getOnlinePlayers()) {
            val line = host.messages.component(recipient, "menu-hand-share", player.name)
                .append(name)
                .append(Component.text(" ×${item.amount}", NamedTextColor.GRAY))
            recipient.sendMessage(line)
            lore.forEach { recipient.sendMessage(Component.text("  · ", NamedTextColor.DARK_GRAY).append(it)) }
        }
    }

    /**
     * The item, as a card the client renders.
     *
     * Paper builds it from the stack itself, so the reader sees the genuine tooltip: the real
     * name, the real lore, the enchantments, the attributes. Where the server cannot build that
     * card, the item still goes on the line — the vanilla card of the same item and amount is
     * better than no card, and the name and the lore are on the line either way.
     */
    private fun itemCard(item: ItemStack): HoverEvent<*> =
        try {
            item.asHoverEvent()
        } catch (error: RuntimeException) {
            HoverEvent.showItem(Key.key(item.type.key.toString()), item.amount)
        }

    private fun runChatShortcut(player: Player, command: String) {
        if (!host.commands.isVisible(player, command)) {
            host.messages.send(player, if (host.commands.hasRoute(command)) "no-permission" else "menu-unavailable")
            return
        }
        player.closeInventory()
        player.performCommand("meowo $command")
    }

    private fun genderService() = Bukkit.getServicesManager().load(PlayerGenderAPI::class.java)

    private fun setGender(player: Player, value: String?) {
        val service = genderService()
        val gender = if (value == "cycle" && service != null) {
            val current = service.genderOf(player.uniqueId)
            PlayerGender.entries[(current.ordinal + 1) % PlayerGender.entries.size]
        } else PlayerGender.entries.firstOrNull { it.name.lowercase(Locale.ROOT) == value }
        if (gender == null || service == null) {
            host.messages.send(player, "menu-unavailable")
            return
        }
        service.setGender(player.uniqueId, gender)
        ui()?.refresh(player.uniqueId, Section.SETTINGS.screen, genderCells(player))
    }

    private fun genderCells(player: Player): Map<Int, UIAPI.UIElement> {
        val selected = genderService()?.genderOf(player.uniqueId) ?: return mapOf(21 to hidden)
        val element = when (selected) {
            PlayerGender.MALE -> genderCell("LIGHT_BLUE_DYE", "menu-gender-male", 0x9BD8FA)
            PlayerGender.FEMALE -> genderCell("PINK_DYE", "menu-gender-female", 0xF5B5D3)
            PlayerGender.NONE -> genderCell("PURPLE_DYE", "menu-gender-none", 0xC9ADF5)
        }
        return mapOf(21 to element)
    }

    private fun genderCell(icon: String, name: String, color: Int): UIAPI.UIElement =
        UIAPI.UIElement(icon, name, listOf("$name-lore", "menu-atlas-toggle"), action = "meowo menu gender cycle", color = color)

    /**
     * The two cells whose **content** depends on the player's own avatar.
     *
     * The layout, the icons and the actions are the config's; what changes from one player to the next
     * is whether the night phantoms are looking for them and how big the player is. That is state the
     * config cannot know, so the context supplies it — and only it, so the screen stays editable in
     * `ui.yml`.
     *
     * When the `avatar` context is not running there is no service to ask, and the two cells are
     * **hidden** rather than left showing a state nobody can change: a button that answers "unknown
     * command" teaches a player that the menu lies.
     *
     * ### Why the names are keys and not text
     *
     * A name that looks like a language key is resolved by the UI module, and **that** is the path
     * that understands the `§` colour codes. A name handed over as finished text goes down the
     * literal path instead, which reads `&` codes — so a resolved `§`-coded string would reach the
     * player with its codes still in it. The keys are therefore passed as keys, exactly as the
     * pomodoro screen passes its toggle labels.
     */
    private fun avatarCells(player: Player): Map<Int, UIAPI.UIElement> {
        val avatar = Bukkit.getServicesManager().load(AvatarAPI::class.java)
            ?: return mapOf(
                // Hidden, not blank: a hidden cell is not drawn at all, so the slot goes back to the
                // chrome. The icon and the name are placeholders that are never read.
                CELL_PHANTOM to hidden,
                CELL_SIZE to hidden,
            )
        val blocked = avatar.phantomsBlocked(player.uniqueId)
        val scale = avatar.scaleOf(player.uniqueId)
        return mapOf(
            CELL_PHANTOM to UIAPI.UIElement(
                icon = "PHANTOM_MEMBRANE",
                name = if (blocked) "menu-phantom-spawn-blocked" else "menu-phantom-spawn-normal",
                lore = listOf("menu-phantom-spawn-lore", "menu-item-phantom-hint"),
            ),
            CELL_SIZE to UIAPI.UIElement(
                icon = "SLIME_BLOCK",
                name = "menu-item-size",
                // The one line that carries a number, and therefore the one line that cannot be a key:
                // a key is looked up without arguments. Its text is plain, because a line that is
                // resolved here goes down the literal path, where `&` — not `§` — is the colour code.
                lore = listOf(text(player, "menu-item-size-lore", format(scale)), "menu-item-size-hint"),
            ),
        )
    }

    /** The size as a player reads it: `1`, `1.25`, `2.5` — and never a bare `1.00`. */
    private fun format(value: Double): String =
        java.math.BigDecimal.valueOf(value).setScale(2, java.math.RoundingMode.HALF_UP)
            .stripTrailingZeros().toPlainString()

    /**
     * The homes overview.
     *
     * A list, so it goes through `openList`: the config owns the frame, the paging and the rail; this builds
     * one element per home slot. Empty-but-owned slots are shown as placeholders that set a home, and slots
     * beyond the player's capacity are not shown at all — a list of things a player cannot have is noise.
     */
    override fun openHomes(owner: UUID, page: Int) {
        val player = Bukkit.getPlayer(owner) ?: return
        if (!player.hasPermission("meowo.home")) {
            host.messages.send(player, "no-permission")
            return
        }
        val service = Bukkit.getServicesManager().load(HomeMenuAPI::class.java)
            ?: run { host.messages.send(player, "menu-unavailable"); return }
        val entries = service.entries(owner).associateBy { it.slot }
        val capacity = service.capacity(owner)
        val count = maxOf(capacity, entries.keys.maxOrNull() ?: 0)
        val pages = ((count + PER_PAGE - 1) / PER_PAGE).coerceAtLeast(1)
        val current = page.coerceIn(0, pages - 1)

        // Every home, not just this page's: the framework owns paging, and it can only do that — including
        // counting the pages for the title — if it is given the whole list. Handing it one page made the
        // title read "3/1" and left nothing to turn to.
        val elements = (1..count).map { slot ->
            val home = entries[slot]
            // `if`, not a subject-less `when`: without an `else` that is a *statement* in Kotlin, so the
            // lambda would type as Unit and the list would arrive empty.
            if (home == null) UIAPI.UIElement(
                    icon = "LIGHT_GRAY_DYE",
                    name = text(player, "menu-homes-empty", slot),
                    lore = listOf(text(player, "menu-homes-empty-lore1"), text(player, "menu-homes-empty-lore2")),
                    action = "meowo home gui set $slot",
                )
            else UIAPI.UIElement(
                    icon = home.item,
                    name = text(player, "menu-homes-entry", slot, home.name),
                    // The distance line differs by world, so the key is chosen first and the numbers stay
                    // placeholders rather than formatted text glued into the language file.
                    lore = buildList {
                        add(text(player, "menu-homes-lore-coords", home.world, home.x.toInt(), home.y.toInt(), home.z.toInt()))
                        if (home.world == player.world.name) {
                            add(
                                text(
                                    player, "menu-homes-lore-sameworld",
                                    kotlin.math.hypot(home.x - player.location.x, home.z - player.location.z).toInt(),
                                    (home.y - player.location.y).toInt(),
                                ),
                            )
                        } else {
                            add(text(player, "menu-homes-lore-crossworld"))
                        }
                        add(text(player, if (home.visible) "menu-homes-visible" else "menu-homes-hidden"))
                        add(text(player, if (home.style == "bowtie") "menu-homes-style-bowtie" else "menu-homes-style-default"))
                        add(text(player, "menu-homes-lore-hint"))
                    },
                    action = "meowo home gui $slot",
                    actionRight = "meowo home gui edit $slot",
                    // The colour the owner chose for this home; the config cannot carry it per element.
                    color = home.color,
            )
        }

        ui()?.openList(
            owner, SCREEN_HOMES, elements, page = current,
            overrides = buildMap {
                put(
                    CELL_SUMMARY,
                    UIAPI.UIElement(
                        icon = "PAPER",
                        name = text(player, "menu-atlas-home-count", entries.size, capacity),
                        lore = listOf(text(player, "menu-homes-capacity", "<N>")),
                        action = "@none",
                    ),
                )
                put(
                    CELL_NAV_OFF,
                    UIAPI.UIElement("COMPASS", "menu-item-nav-off", listOf("menu-atlas-nav-off"), "meowo home nav off"),
                )
            },
            values = mapOf("section" to "homes"),
            bindings = UIBindings(
                // No `onBack`: the UI module knows which screen the reader came from and reopens it as
                // it was. This context used to keep that answer itself, and it was one of four.
                onMainMenu = { main(player) },
                onClose = { player.closeInventory() },
            ),
        )
    }

    @EventHandler(ignoreCancelled = true)
    fun swap(event: PlayerSwapHandItemsEvent) {
        if (!event.player.isSneaking || !event.player.hasPermission("meowo.menu")) return
        event.isCancelled = true
        main(event.player)
    }

    override fun close() {
        active.set(false)
        lastShared.clear()
        resources.asReversed().forEach { it.close() }
        resources.clear()
    }

    private fun text(player: Player, key: String, vararg args: Any): String = host.messages.text(player, key, *args)

    private enum class Section(val slug: String, val label: String) {
        OVERVIEW("overview", "menu-section-overview"),
        EXPLORE("explore", "menu-section-explore"),
        ECONOMY("economy", "menu-section-economy"),
        HELP("help", "menu-section-help"),
        SETTINGS("settings", "menu-section-settings"),
        PROFILE("profile", "menu-section-profile");

        val screen: String get() = "menu-$slug"

        /**
         * Whether the section opens as a **backpack page** rather than as a screen of its own.
         *
         * The backpack is the player's own space beside the menu: the settings and the profile
         * belong to the player rather than to the server, and they open where the menu stays.
         */
        val backpack: Boolean get() = this == SETTINGS || this == PROFILE

        companion object {
            fun of(slug: String?): Section? = entries.firstOrNull { it.slug == slug }
        }
    }

    private companion object {
        val hidden = UIAPI.UIElement(icon = "STONE", name = "", hidden = true)
        const val SHARE_COOLDOWN_MILLIS = 5_000L
        const val SCREEN_HOMES = "menu-homes"

        /** How many homes one page shows; must match `content-slots` in `ui.yml`. */
        const val PER_PAGE = 20

        /** The homes screen's own readouts, supplied by this context rather than the config. */
        const val CELL_SUMMARY = 20
        const val CELL_NAV_OFF = 38

        const val CELL_PHANTOM = 30
        const val CELL_SIZE = 32
        const val CELL_NICKNAME = 34

        /** The two focus readouts, in the personal-settings panel. */
        const val CELL_BOSSBAR = 22
        const val CELL_TITLE = 23

        /** The profile panel's single card; the mailbox is the screen's other button. */
        const val CELL_PROFILE = 22
    }
}
