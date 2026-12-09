package com.beautiful.xerr.extension.hotbar

import com.github.retrooper.packetevents.PacketEvents
import com.github.retrooper.packetevents.event.PacketListenerAbstract
import com.github.retrooper.packetevents.event.PacketListenerPriority
import com.github.retrooper.packetevents.event.PacketReceiveEvent
import com.github.retrooper.packetevents.protocol.packettype.PacketType
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientHeldItemChange
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerHeldItemChange
import io.papermc.paper.event.player.PlayerPickItemEvent
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerItemHeldEvent
import org.bukkit.event.player.PlayerJoinEvent
import org.bukkit.event.player.PlayerQuitEvent
import org.bukkit.plugin.Plugin

/** Locks held-slot selection. Every hotbar slot remains ordinary inventory storage. */
class HotbarRestrictions(
    private val plugin: Plugin,
    private val unselectableSlots: () -> Set<Int>,
    private val slotInput: (UUID, Int, Int) -> Boolean = { _, _, _ -> false }
) : Listener {
    private val pendingCorrections = ConcurrentHashMap.newKeySet<UUID>()
    private val selectedSlot = ConcurrentHashMap<UUID, Int>()
    private val packetListener = object : PacketListenerAbstract(PacketListenerPriority.HIGHEST) {
        override fun onPacketReceive(event: PacketReceiveEvent) {
            if (event.packetType != PacketType.Play.Client.HELD_ITEM_CHANGE) return
            val player = event.getPlayer<Player>() ?: return
            val id = player.uniqueId
            val current = selectedSlot.computeIfAbsent(id) { player.inventory.heldItemSlot }
            val requested = WrapperPlayClientHeldItemChange(event).slot
            if (slotInput(id, current, requested)) {
                event.isCancelled = true
                scheduleCorrection(player, id)
                return
            }
            if (requested !in unselectableSlots()) return
            event.isCancelled = true
            scheduleCorrection(player, id)
        }

        private fun scheduleCorrection(player: Player, id: UUID) {
            if (!plugin.isEnabled || !pendingCorrections.add(id)) return
            try {
                plugin.server.scheduler.runTask(plugin, Runnable {
                    pendingCorrections.remove(id)
                    if (!player.isOnline) return@Runnable
                    reconcileSelection(player)
                    val authoritative = selectedSlot[id] ?: player.inventory.heldItemSlot
                    PacketEvents.getAPI().playerManager.sendPacketSilently(
                        player, WrapperPlayServerHeldItemChange(authoritative)
                    )
                })
            } catch (error: org.bukkit.plugin.IllegalPluginAccessException) {
                pendingCorrections.remove(id)
                if (plugin.isEnabled) throw error
            }
        }
    }

    fun enable() {
        PacketEvents.getAPI().eventManager.registerListener(packetListener)
        plugin.server.pluginManager.registerEvents(this, plugin)
    }

    fun disable() {
        PacketEvents.getAPI()?.eventManager?.unregisterListener(packetListener)
        pendingCorrections.clear()
    }
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    fun onHeld(event: PlayerItemHeldEvent) {
        val player = event.player
        val id = player.uniqueId
        if (slotInput(id, event.previousSlot, event.newSlot) || event.newSlot in unselectableSlots()) {
            event.isCancelled = true
            selectedSlot[id] = player.inventory.heldItemSlot
        } else {
            selectedSlot[id] = event.newSlot
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    fun onPickItem(event: PlayerPickItemEvent) {
        // Pick-block can select a slot without a PlayerItemHeldEvent.
        if (event.targetSlot in unselectableSlots()) event.isCancelled = true
    }

    @EventHandler
    fun onJoin(event: PlayerJoinEvent) = reconcileSelection(event.player)

    @EventHandler
    fun onQuit(event: PlayerQuitEvent) {
        selectedSlot.remove(event.player.uniqueId)
        pendingCorrections.remove(event.player.uniqueId)
    }

    fun reconcileSelection(player: Player) {
        val locked = unselectableSlots()
        val inventory = player.inventory
        if (inventory.heldItemSlot in locked) {
            (0..8).firstOrNull { it !in locked }?.let { inventory.heldItemSlot = it }
        }
        selectedSlot[player.uniqueId] = inventory.heldItemSlot
    }
}
