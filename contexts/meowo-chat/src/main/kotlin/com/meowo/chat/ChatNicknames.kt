package com.meowo.chat

import com.meowo.platform.PlatformHost
import io.papermc.paper.dialog.Dialog
import io.papermc.paper.registry.data.dialog.ActionButton
import io.papermc.paper.registry.data.dialog.DialogBase
import io.papermc.paper.registry.data.dialog.action.DialogAction
import io.papermc.paper.registry.data.dialog.input.DialogInput
import io.papermc.paper.registry.data.dialog.type.DialogType
import net.kyori.adventure.text.event.ClickCallback
import org.bukkit.NamespacedKey
import org.bukkit.entity.Player
import org.bukkit.persistence.PersistentDataType
import java.text.Normalizer
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

internal class ChatNicknames(
    private val host: PlatformHost,
    private val allowed: (String) -> Boolean,
) : AutoCloseable {
    private val key = NamespacedKey(host.plugin, "chat-nickname")
    private val online = ConcurrentHashMap<UUID, String>()
    private var active = true

    fun load(player: Player) {
        val value = player.persistentDataContainer.get(key, PersistentDataType.STRING)
        val nickname = value?.let(::normalize)?.takeIf { valid(it) && allowed(it) }
        if (nickname == null) forget(player.uniqueId) else online[player.uniqueId] = nickname
    }

    fun forget(player: UUID) {
        online.remove(player)
    }

    fun display(player: UUID?, username: String): String =
        player?.let(online::get) ?: defaultNickname(username)

    fun edit(player: Player) {
        val messages = host.messages
        val owner = player.uniqueId
        val input = DialogInput.text("nickname", messages.component(player, "chat-nickname-field"))
            .initial(online[owner].orEmpty())
            .maxLength(MAX_LENGTH * 2)
            .build()
        val save = DialogAction.customClick({ response, audience ->
            val viewer = audience as? Player
            val value = response.getText("nickname")
            if (viewer?.uniqueId == owner && value != null) {
                host.mainThread({ active && viewer.isOnline && viewer.hasPermission("meowo.chat.use") }) {
                    save(viewer, value)
                }
            }
        }, ClickCallback.Options.builder().uses(1).build())
        val dialog = Dialog.create { factory ->
            factory.empty()
                .base(DialogBase.builder(messages.component(player, "chat-nickname-title")).inputs(listOf(input)).build())
                .type(DialogType.confirmation(
                    ActionButton.builder(messages.component(player, "chat-nickname-save")).action(save).build(),
                    ActionButton.builder(messages.component(player, "chat-nickname-cancel")).build(),
                ))
        }
        player.closeInventory()
        player.showDialog(dialog)
    }

    fun save(player: Player, input: String) {
        val nickname = normalize(input)
        val messages = host.messages
        when {
            nickname.isEmpty() -> {
                player.persistentDataContainer.remove(key)
                forget(player.uniqueId)
                messages.send(player, "chat-nickname-reset", defaultNickname(player.name))
            }
            !valid(nickname) -> messages.send(player, "chat-nickname-invalid")
            !allowed(nickname) -> messages.send(player, "chat-nickname-blocked")
            else -> {
                player.persistentDataContainer.set(key, PersistentDataType.STRING, nickname)
                online[player.uniqueId] = nickname
                messages.send(player, "chat-nickname-saved", nickname)
            }
        }
    }

    override fun close() {
        active = false
        online.clear()
    }

    private fun valid(value: String): Boolean =
        value.codePointCount(0, value.length) in 1..MAX_LENGTH && FORMAT.matches(value)

    private fun normalize(value: String): String = Normalizer.normalize(value.trim(), Normalizer.Form.NFC)

    private companion object {
        const val MAX_LENGTH = 10
        val FORMAT = Regex("(?:[\\p{L}\\p{N}]\\p{M}*|[_-])+")
        fun defaultNickname(username: String): String = username.take(MAX_LENGTH)
    }
}
