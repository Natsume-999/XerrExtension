package com.beautiful.xerr.extension.chemdah

import org.bukkit.configuration.file.YamlConfiguration
import org.bukkit.plugin.java.JavaPlugin
import java.io.File
import java.util.UUID

/** Loads the optional Chemdah-dependent bridge only when Chemdah itself is present. */
internal class ChemdahIntegration(private val plugin: JavaPlugin) {
    private val configFile = File(plugin.dataFolder, "chemdah.yml")
    @Volatile private var bridge: ChemdahBridge? = null
    private var lastWarning: String? = null
    private var announced = false

    fun enable() {
        ensureConfig()
        reload()
    }

    fun reload() {
        ensureConfig()
        val config = YamlConfiguration.loadConfiguration(configFile)
        if (!config.getBoolean("enabled", true)) {
            bridge?.disable()
            bridge = null
            return
        }
        val provider = plugin.server.pluginManager.getPlugin("Chemdah")?.takeIf { it.isEnabled }
        if (provider == null) {
            bridge?.disable()
            bridge = null
            return
        }
        try {
            bridge?.disable()
            bridge = null
            val type = Class.forName("com.beautiful.xerr.extension.chemdah.ChemdahXerrTheme", true,
                plugin.javaClass.classLoader)
            val constructor = type.getConstructor(JavaPlugin::class.java, org.bukkit.configuration.file.FileConfiguration::class.java)
            val current = (constructor.newInstance(plugin, config) as ChemdahBridge).also { bridge = it }
            current.enable()
            if (lastWarning != null || !announced) {
                announced = true
                plugin.logger.info("Chemdah 对话主题已启用 · ${config.getString("theme-name", "xerr")}")
            }
            lastWarning = null
        } catch (failure: ReflectiveOperationException) {
            report("${failure.javaClass.simpleName}: ${failure.cause?.message ?: failure.message}")
        } catch (failure: LinkageError) {
            report("${failure.javaClass.simpleName}: ${failure.message}")
        }
    }

    fun disable() {
        bridge?.disable()
        bridge = null
    }

    /** Called by the PacketEvents held-slot gate before it enforces 5–9 restrictions. */
    fun onSlotPacket(player: UUID, currentSlot: Int, requestedSlot: Int): Boolean =
        bridge?.onSlotPacket(player, currentSlot, requestedSlot) ?: false

    private fun ensureConfig() {
        if (!configFile.isFile) plugin.saveResource("chemdah.yml", false)
    }

    private fun report(detail: String) {
        if (detail == lastWarning) return
        lastWarning = detail
        plugin.logger.warning("Chemdah 对话主题无法初始化 · $detail")
    }
}
