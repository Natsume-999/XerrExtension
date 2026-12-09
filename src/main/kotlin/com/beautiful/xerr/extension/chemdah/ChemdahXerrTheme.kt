package com.beautiful.xerr.extension.chemdah

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.hiusers.xerr.api.container.BossbarHudRenderer
import ink.ptms.chemdah.api.ChemdahAPI
import ink.ptms.chemdah.core.conversation.PlayerReply
import ink.ptms.chemdah.core.conversation.Session
import ink.ptms.chemdah.core.conversation.ConversationManager
import ink.ptms.chemdah.core.conversation.theme.Theme
import ink.ptms.chemdah.core.conversation.theme.ThemeSettings
import org.bukkit.Bukkit
import org.bukkit.configuration.file.FileConfiguration
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.block.Action
import org.bukkit.event.player.PlayerAnimationEvent
import org.bukkit.event.player.PlayerAnimationType
import org.bukkit.event.player.PlayerInteractEvent
import org.bukkit.event.player.PlayerQuitEvent
import org.bukkit.event.player.PlayerSwapHandItemsEvent
import org.bukkit.plugin.java.JavaPlugin
import org.bukkit.scheduler.BukkitTask
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap

/** Xerr HUD theme integrated with Chemdah's public Theme API. */
@Suppress("unused")
internal class ChemdahXerrTheme(
    private val plugin: JavaPlugin,
    private val config: FileConfiguration
) : Theme<ThemeSettings>(), Listener, ChemdahBridge {
    private class Display(
        val session: Session,
        val text: String,
        val canReply: Boolean,
        val completion: CompletableFuture<Void>,
        var printed: Int = 0,
        var replies: List<PlayerReply> = emptyList(),
        var selected: Int = 0,
        var repliesLoaded: Boolean = false,
        var task: BukkitTask? = null
    )

    private val themeName = config.getString("theme-name", "dialog")!!.trim().ifBlank { "dialog" }
    private val hudId = config.getString("hud-id", "xession:$themeName")!!.trim().ifBlank { "xession:$themeName" }
    private val format = DialogFormat(config)
    private val displays = ConcurrentHashMap<UUID, Display>()
    private val activeIds = ConcurrentHashMap.newKeySet<UUID>()
    private val scrollDeltas = ConcurrentHashMap<UUID, Int>()
    private val scrollEnabled = config.getBoolean("scroll", true)
    private val maxVisible = config.getInt("max-visible-replies", 4).coerceIn(1, 8)
    private val typeSpeed = config.getInt("animation-ticks-per-character", 1).coerceIn(1, 20)
    private val closeDistance = config.getDouble("close-distance", 1.0).coerceIn(0.0, 16.0)
    private val animationEnabled = config.getBoolean("animation", true)
    private val inputs = config.getStringList("reply-inputs").map { it.trim().lowercase() }.toSet()
    @Volatile private var enabled = false
    private var animationTick = 0L

    override fun createConfig(): ThemeSettings {
        val section = ConversationManager.conf.getConfigurationSection("theme-chat")
            ?: error("Chemdah core/conversation.yml is missing theme-chat")
        return object : ThemeSettings(section) {}
    }

    override fun enable() {
        if (enabled) return
        enabled = true
        register(themeName)
        plugin.server.pluginManager.registerEvents(this, plugin)
        animationTick = 0
        plugin.server.scheduler.runTaskTimer(plugin, Runnable(::tick), 1L, 1L)
    }

    override fun reload() {
        if (enabled) reloadConfig()
    }

    override fun disable() {
        enabled = false
        org.bukkit.event.HandlerList.unregisterAll(this)
        displays.values.toList().forEach { finish(it, remove = true) }
        displays.clear()
        activeIds.clear()
        scrollDeltas.clear()
        ChemdahAPI.conversationTheme.remove(themeName, this)
    }

    override fun onSlotPacket(player: UUID, currentSlot: Int, requestedSlot: Int): Boolean {
        if (!enabled || !scrollEnabled || player !in activeIds) return false
        if (currentSlot !in 0..8 || requestedSlot !in 0..8 || currentSlot == requestedSlot) return true
        var delta = requestedSlot - currentSlot
        if (delta > 4) delta -= 9
        if (delta < -4) delta += 9
        scrollDeltas.merge(player, delta) { old, next -> (old + next).coerceIn(-16, 16) }
        return true
    }

    override fun onBegin(session: Session): CompletableFuture<Void> {
        activeIds.add(session.player.uniqueId)
        return super.onBegin(session)
    }

    override fun onDisplay(session: Session, message: List<String>, canReply: Boolean): CompletableFuture<Void> {
        val completion = CompletableFuture<Void>()
        val action = Runnable { beginDisplay(session, message, canReply, completion) }
        if (Bukkit.isPrimaryThread()) action.run() else Bukkit.getScheduler().runTask(plugin, action)
        return completion
    }

    override fun onClose(session: Session): CompletableFuture<Void> {
        displays.remove(session.player.uniqueId)?.let { finish(it, remove = true) }
        activeIds.remove(session.player.uniqueId)
        scrollDeltas.remove(session.player.uniqueId)
        BossbarHudRenderer.removeLayout(session.player, hudId)
        return super.onClose(session)
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    fun onLeftClick(event: PlayerAnimationEvent) {
        if (!enabled || "left_click" !in inputs || event.animationType != PlayerAnimationType.ARM_SWING) return
        val state = displays[event.player.uniqueId] ?: return
        event.isCancelled = true
        advanceOrSelect(state)
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    fun onRightClick(event: PlayerInteractEvent) {
        if (!enabled || "right_click" !in inputs || event.hand != org.bukkit.inventory.EquipmentSlot.HAND) return
        if (event.action != Action.RIGHT_CLICK_AIR && event.action != Action.RIGHT_CLICK_BLOCK) return
        val state = displays[event.player.uniqueId] ?: return
        event.isCancelled = true
        advanceOrSelect(state)
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    fun onSwap(event: PlayerSwapHandItemsEvent) {
        if (!enabled || "swap" !in inputs) return
        val state = displays[event.player.uniqueId] ?: return
        event.isCancelled = true
        advanceOrSelect(state)
    }

    @EventHandler
    fun onQuit(event: PlayerQuitEvent) {
        val id = event.player.uniqueId
        displays.remove(id)?.let { finish(it, remove = false) }
        activeIds.remove(id)
        scrollDeltas.remove(id)
    }

    private fun beginDisplay(session: Session, lines: List<String>, canReply: Boolean, completion: CompletableFuture<Void>) {
        if (!enabled || !session.isValid) {
            completion.complete(null)
            return
        }
        if (session.distance > closeDistance) {
            session.close()
            completion.complete(null)
            return
        }
        displays.remove(session.player.uniqueId)?.let { finish(it, remove = false) }
        activeIds.add(session.player.uniqueId)
        val display = Display(session, lines.joinToString("\n"), canReply, completion)
        displays[session.player.uniqueId] = display
        session.npcTalking = true
        render(display)
        if (!animationEnabled || display.text.isEmpty()) {
            display.printed = display.text.length
            finishNpcText(display)
        } else {
            display.task = Bukkit.getScheduler().runTaskTimer(plugin, Runnable {
                if (!session.isValid || displays[session.player.uniqueId] !== display) {
                    finish(display, remove = true)
                    return@Runnable
                }
                if (++animationTick % typeSpeed == 0L) display.printed = (display.printed + 1).coerceAtMost(display.text.length)
                if (display.printed >= display.text.length) {
                    display.task?.cancel()
                    display.task = null
                    finishNpcText(display)
                } else {
                    render(display)
                }
            }, 1L, 1L)
        }
    }

    private fun finishNpcText(display: Display) {
        if (!display.canReply) {
            render(display)
            display.completion.complete(null)
            return
        }
        display.session.conversation.playerSide.checkReply(display.session).whenComplete { replies, failure ->
            val action = Runnable {
                if (displays[display.session.player.uniqueId] !== display) return@Runnable
                if (failure == null && replies != null) {
                    display.replies = replies
                    display.session.playerReplyForDisplay.clear()
                    display.session.playerReplyForDisplay.addAll(replies)
                    if (replies.isNotEmpty()) {
                        display.selected = replies.indexOf(display.session.playerReplyOnCursor).coerceAtLeast(0) % replies.size
                        display.session.playerReplyOnCursor = replies[display.selected]
                    }
                }
                display.repliesLoaded = true
                render(display)
                display.completion.complete(null)
            }
            if (Bukkit.isPrimaryThread()) action.run() else Bukkit.getScheduler().runTask(plugin, action)
        }
    }

    private fun advanceOrSelect(display: Display) {
        if (display.session.npcTalking) {
            if (display.session.conversation.hasFlag("NO_SKIP", "FORCE_DISPLAY")) return
            display.session.npcTalking = false
            display.printed = display.text.length
            display.task?.cancel()
            display.task = null
            finishNpcText(display)
            return
        }
        val reply = display.replies.getOrNull(display.selected) ?: return
        reply.check(display.session).thenAccept { allowed -> if (allowed) reply.select(display.session) }
    }

    private fun tick() {
        animationTick++
        for ((uuid, delta) in scrollDeltas.entries) {
            if (!scrollDeltas.remove(uuid, delta)) continue
            val state = displays[uuid] ?: continue
            if (state.session.npcTalking || state.replies.isEmpty()) continue
            state.selected = Math.floorMod(state.selected + delta, state.replies.size)
            state.session.playerReplyOnCursor = state.replies[state.selected]
            render(state)
        }
    }

    private fun render(state: Display) {
        val session = state.session
        if (!session.isValid) return
        val lines = ArrayList<Pair<String, String>>()
        if (format.titleEnabled) lines += format.title(session.title) to format.titleColor
        val body = state.text.take(state.printed)
        if (body.isNotEmpty()) {
            if (format.blankLineAfterTitle && lines.isNotEmpty()) lines += "" to format.bodyColor
            body.split('\n').forEach { lines += format.body(it) to format.bodyColor }
        }
        if (state.repliesLoaded && state.replies.isNotEmpty()) {
            if (format.blankLineBeforeReplies) lines += "" to format.bodyColor
            val start = state.selected / maxVisible * maxVisible
            val end = minOf(start + maxVisible, state.replies.size)
            for (index in start until end) {
                val selected = index == state.selected
                lines += format.reply(index - start, state.replies[index].text, selected) to
                    (if (selected) format.replyColorSelected else format.replyColor)
            }
            if (state.replies.size > maxVisible) lines += format.pageHint to format.pageHintColor
        } else if (session.npcTalking) {
            lines += format.talkingHint to format.talkingHintColor
        }
        BossbarHudRenderer.appendLayoutRaw(session.player, hudId, raw(lines))
    }

    private fun raw(lines: List<Pair<String, String>>): String {
        val extra = JsonArray()
        lines.forEachIndexed { index, (text, color) ->
            extra.add(JsonObject().apply {
                addProperty("text", text)
                addProperty("color", color)
            })
            if (index != lines.lastIndex) extra.add(JsonObject().apply {
                addProperty("text", "\n")
                addProperty("color", color)
            })
        }
        return JsonObject().apply {
            addProperty("text", "")
            addProperty("shadow_color", 0)
            add("extra", extra)
        }.toString()
    }

    private fun finish(display: Display, remove: Boolean) {
        display.task?.cancel()
        display.task = null
        display.completion.complete(null)
        if (remove && display.session.player.isOnline) BossbarHudRenderer.removeLayout(display.session.player, hudId)
    }
}
