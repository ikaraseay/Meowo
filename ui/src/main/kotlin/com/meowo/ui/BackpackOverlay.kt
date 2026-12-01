package com.meowo.ui

import org.bukkit.entity.Player
import org.bukkit.inventory.ItemStack
import org.bukkit.plugin.Plugin
import java.lang.reflect.Proxy
import java.util.logging.Level

internal class BackpackOverlay(private val plugin: Plugin) {
    private var failed = false

    fun attach(player: Player, firstSlot: Int, items: List<ItemStack>): (() -> Unit)? {
        if (failed) return null
        return try {
            val handle = player.javaClass.getMethod("getHandle").invoke(player)
            val menu = handle.javaClass.getField("containerMenu").get(handle)
            val original = handle.javaClass.getField("containerSynchronizer").get(handle)
            val type = Class.forName("net.minecraft.world.inventory.ContainerSynchronizer")
            val craftStack = Class.forName("org.bukkit.craftbukkit.inventory.CraftItemStack")
            val convert = craftStack.getMethod("asNMSCopy", ItemStack::class.java)
            val overlay = items.map { convert.invoke(null, it) }
            val slots = firstSlot until firstSlot + overlay.size
            val proxy = Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, method, incoming ->
                val arguments = incoming ?: emptyArray()
                when (method.name) {
                    "sendInitialData" -> {
                        val contents = (arguments[1] as List<*>).toMutableList()
                        slots.forEach { contents[it] = overlay[it - firstSlot] }
                        arguments[1] = contents
                    }
                    "sendSlotChange" -> {
                        val slot = arguments[1] as Int
                        if (slot in slots) arguments[2] = overlay[slot - firstSlot]
                    }
                }
                method.invoke(original, *arguments)
            }
            val sync = menu.javaClass.getMethod("sendAllDataToRemote")
            menu.javaClass.getMethod("setSynchronizer", type).invoke(menu, proxy)
            val repaint: () -> Unit = { sync.invoke(menu) }
            repaint
        } catch (error: ReflectiveOperationException) {
            failed = true
            plugin.logger.log(Level.WARNING, "Could not attach the menu backpack display", error)
            null
        }
    }
}
