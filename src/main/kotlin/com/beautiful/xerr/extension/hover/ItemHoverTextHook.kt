package com.beautiful.xerr.extension.hover

import com.github.retrooper.packetevents.PacketEvents
import com.github.retrooper.packetevents.event.PacketListenerAbstract
import com.github.retrooper.packetevents.event.PacketListenerPriority
import com.github.retrooper.packetevents.event.PacketSendEvent
import com.github.retrooper.packetevents.protocol.packettype.PacketType
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerActionBar
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSetTitleSubtitle
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSetTitleText
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSystemChatMessage
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener
import io.papermc.paper.event.player.AsyncChatEvent
import org.bukkit.plugin.Plugin

/** Applies text image references to chat, actionbar and title packets. */
class ItemHoverTextHook(
    private val resolver: ItemHoverText
) : Listener {
    private val packetListener = object : PacketListenerAbstract(PacketListenerPriority.NORMAL) {
        override fun onPacketSend(event: PacketSendEvent) {
            if (!resolver.hasReferences()) return
            when (event.packetType) {
                PacketType.Play.Server.SYSTEM_CHAT_MESSAGE -> {
                    val wrapper = WrapperPlayServerSystemChatMessage(event)
                    val before = wrapper.message
                    val after = resolver.replace(before)
                    if (before != after) {
                        wrapper.message = after
                        wrapper.write()
                    }
                }
                PacketType.Play.Server.ACTION_BAR -> {
                    val wrapper = WrapperPlayServerActionBar(event)
                    val before = wrapper.actionBarText
                    val after = resolver.replace(before)
                    if (before != after) {
                        wrapper.actionBarText = after
                        wrapper.write()
                    }
                }
                PacketType.Play.Server.SET_TITLE_TEXT -> {
                    val wrapper = WrapperPlayServerSetTitleText(event)
                    val before = wrapper.title
                    val after = resolver.replace(before)
                    if (before != after) {
                        wrapper.title = after
                        wrapper.write()
                    }
                }
                PacketType.Play.Server.SET_TITLE_SUBTITLE -> {
                    val wrapper = WrapperPlayServerSetTitleSubtitle(event)
                    val before = wrapper.subtitle
                    val after = resolver.replace(before)
                    if (before != after) {
                        wrapper.subtitle = after
                        wrapper.write()
                    }
                }
            }
        }
    }

    fun enable(plugin: Plugin) {
        PacketEvents.getAPI().eventManager.registerListener(packetListener)
        plugin.server.pluginManager.registerEvents(this, plugin)
    }

    fun disable() {
        runCatching { PacketEvents.getAPI()?.eventManager?.unregisterListener(packetListener) }
    }

    @EventHandler
    fun onAsyncChat(event: AsyncChatEvent) {
        if (!resolver.hasReferences()) return
        val message = event.message()
        // 常见情况无占位符，避免 Adventure 组件树重建。
        if (!message.toString().contains("<<item_hover:")) return
        event.message(resolver.replace(message))
    }
}
