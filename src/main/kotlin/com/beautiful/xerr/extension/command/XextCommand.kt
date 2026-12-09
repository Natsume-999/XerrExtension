package com.beautiful.xerr.extension.command

import com.beautiful.xerr.extension.XerrExtensionRuntime
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer
import org.bukkit.command.Command
import org.bukkit.command.CommandSender
import java.util.Locale

/** Command is registered with Bukkit's CommandMap from the TabooLib bootstrap. */
class XextCommand(private val plugin: XerrExtensionRuntime) :
    Command("xext", "XerrExtension management", "/xext help", listOf("xerrenterval", "xe")) {

    private val serializer = LegacyComponentSerializer.legacyAmpersand()

    private fun commands(sender: CommandSender): List<String> =
        if (sender.hasPermission("xerrenterval.command")) listOf("reload", "status", "pack", "help")
        else listOf("help")

    override fun execute(sender: CommandSender, label: String, args: Array<out String>): Boolean {
        val available = commands(sender)
        val name = args.firstOrNull()?.lowercase(Locale.ROOT)
        if (name !in available || name == "help") {
            usage(sender, available)
        } else if (args.size != 1) {
            usage(sender, listOfNotNull(name))
        } else when (name) {
            "reload" -> runCatching { plugin.reloadAll(strict = true) }
                .onSuccess { sendMessage(sender, "reload-complete") }
                .onFailure { sendMessage(sender, "reload-failed", "reason" to (it.message ?: it.javaClass.simpleName)) }
            "status" -> plugin.statusSummary().forEach { send(sender, it) }
            "pack" -> buildPack(sender)
        }
        return true
    }

    private fun buildPack(sender: CommandSender) {
        sendMessage(sender, "pack-start")
        val start = System.nanoTime()
        val result = runCatching { plugin.rebuildPack() }
        val file = result.getOrNull()
        if (file == null) {
            val reason = result.exceptionOrNull()?.message ?: plugin.message("command.see-console")
            sendMessage(sender, "pack-failed", "reason" to reason)
            return
        }
        val seconds = String.format(Locale.ROOT, "%.1f", (System.nanoTime() - start) / 1_000_000_000.0)
        sendMessage(sender, "pack-complete", "file" to file.name, "seconds" to seconds)
    }

    private fun usage(sender: CommandSender, commands: List<String>) {
        sender.sendMessage(Component.text(plugin.message("command.usage", "command" to "/xext"), NamedTextColor.RED))
        commands.forEachIndexed { index, command ->
            val branch = if (index == commands.lastIndex) "  └── " else "  ├── "
            sender.sendMessage(Component.text(branch, NamedTextColor.GRAY).append(Component.text(command, NamedTextColor.RED)))
        }
    }

    private fun sendMessage(sender: CommandSender, key: String, vararg values: Pair<String, Any>) {
        send(sender, plugin.message("command.$key", *values))
    }

    private fun send(sender: CommandSender, message: String) {
        sender.sendMessage(serializer.deserialize(message))
    }

    override fun tabComplete(sender: CommandSender, alias: String, args: Array<out String>): List<String> {
        if (args.size > 1) return emptyList()
        return commands(sender).filter { it.startsWith(args.firstOrNull().orEmpty(), ignoreCase = true) }
    }
}
