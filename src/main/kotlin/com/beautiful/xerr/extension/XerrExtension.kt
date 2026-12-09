package com.beautiful.xerr.extension

import com.beautiful.xerr.extension.chemdah.ChemdahIntegration
import com.beautiful.xerr.extension.command.LanguageFiles
import com.beautiful.xerr.extension.hook.CraftEngineHook
import com.beautiful.xerr.extension.hook.XerrHook
import com.beautiful.xerr.extension.hotbar.HotbarLayout
import com.beautiful.xerr.extension.hotbar.HotbarRestrictions
import com.beautiful.xerr.extension.hotbar.SlotAdmission
import com.beautiful.xerr.extension.hotbar.SlotRules
import com.beautiful.xerr.extension.hover.ImageRegistry
import com.beautiful.xerr.extension.hover.ItemHoverText
import com.beautiful.xerr.extension.hover.ItemHoverTextHook
import com.beautiful.xerr.extension.pack.PackBuilder
import org.bukkit.Bukkit
import org.bukkit.plugin.java.JavaPlugin
import taboolib.common.platform.Plugin
import taboolib.platform.BukkitPlugin
import java.io.File

/** TabooLib 6.5 shared-runtime entry point. */
object XerrExtension : Plugin() {
    private var runtime: XerrExtensionRuntime? = null

    override fun onEnable() {
        val host = BukkitPlugin.getInstance()
        runtime = XerrExtensionRuntime(host).also { it.enable() }
    }

    override fun onDisable() {
        runtime?.disable()
        runtime = null
    }
}

/**
 * XerrExtension —— Xerr 悬停贴图、文本引用与快捷栏扩展
 *
 * XerrExtension 的贴图位于 plugins/XerrExtension/assets/，支持子目录。
 * `<<item_hover:名称>>` 可在聊天、ActionBar、Title、Subtitle 中引用贴图。
 *
 * CE 物品的客户端 hover 字形片段导出到 generated/client-bound-data.yml，
 * 将对应片段合并进物品定义的 client_bound_data.lore 后由 CE 自动仅发送给客户端；
 * 插件不读取 CE 物品定义，也不改服务端物品。
 *
 * Xerr 资源包变化后自动重建，由 CraftEngine 合并下发。
 */
class XerrExtensionRuntime(private val plugin: JavaPlugin) {
    private val server get() = plugin.server
    private val dataFolder get() = plugin.dataFolder
    private val logger get() = plugin.logger
    private val config get() = plugin.config
    private val isEnabled get() = plugin.isEnabled

    lateinit var registry: ImageRegistry
        private set

    private val chemdah = ChemdahIntegration(plugin)
    private lateinit var builder: PackBuilder
    @Volatile private var hotbarLayout: HotbarLayout? = null
    private val hotbarRestrictions = HotbarRestrictions(plugin, { hotbarLayout?.blockedSlots.orEmpty() }, chemdah::onSlotPacket)
    @Volatile private var slotRules: SlotRules = SlotRules.disabled()
    private val slotAdmission = SlotAdmission { slotRules }
    @Volatile private var language: LanguageFiles? = null
    private val languagePlaceholder = Regex("""\{([A-Za-z0-9_-]+)}""")

    private fun saveDefaultConfig() = plugin.saveDefaultConfig()
    private fun reloadConfig() = plugin.reloadConfig()
    private fun saveResource(path: String, replace: Boolean) = plugin.saveResource(path, replace)

    fun message(key: String, vararg values: Pair<String, Any>): String {
        val replacements = values.toMap()
        return languagePlaceholder.replace(language?.text(key) ?: key) { match ->
            replacements[match.groupValues[1]]?.toString() ?: match.value
        }
    }

    private val itemHoverText = ItemHoverText()
    private val itemHoverTextHook = ItemHoverTextHook(itemHoverText)

    /** 构建串行化：CE 的异步线程和主线程都可能来要包 */
    private val buildLock = Any()

    @Volatile
    private var debugEnabled = false

    @Volatile
    private var lastPack: File? = null

    /** 上一次构建使用的 Xerr 包指纹 */
    @Volatile
    private var builtStamp: Long = -1L

    /** 是否需要强制重建（配置 / 贴图 / NI 配置变了） */
    @Volatile
    private var dirty = true

    @Volatile
    private var ceReloadPending = false

    @Volatile
    private var packRegisteredWithCe = false

    /** 最近一次构建耗时（毫秒）与内容是否真的变了，只用于日志 */
    @Volatile
    private var lastBuildMs = 0L

    @Volatile
    private var lastBuildChanged = false

    @Volatile
    private var watchTask: Any? = null

    // ------------------------------------------------------------------ 生命周期

    fun enable() {
        registerCommands()

        // 硬依赖：两个插件都必须正常启用
        val missing = buildList {
            if (!XerrHook.available()) add("Xerr")
            if (!CraftEngineHook.packEventAvailable()) add("CraftEngine")
        }
        if (missing.isNotEmpty()) {
            logger.severe("缺少依赖插件: ${missing.joinToString()}，XerrExtension 无法工作")
            Bukkit.getPluginManager().disablePlugin(plugin)
            return
        }

        saveDefaultConfig()
        reloadConfig()
        debugEnabled = config.getBoolean("debug", false)
        val previousPackExists = File(File(dataFolder, "generated"),
            config.getString("resource-pack.output") ?: "resource_pack.zip").isFile
        if (!File(dataFolder, "hotbar-rules.yml").isFile) saveResource("hotbar-rules.yml", false)
        reloadAll()
        hotbarRestrictions.enable()
        itemHoverTextHook.enable(plugin)
        server.pluginManager.registerEvents(slotAdmission, plugin)
        val refreshExistingPack = previousPackExists && lastBuildChanged

        // 构建结果交给 CraftEngine（它的 cache 事件在生成资源包之前触发）
        if (CraftEngineHook.packEventAvailable()) {
            CraftEngineHook.register(plugin, { providePack() }, { packRegisteredWithCe = true }, ::debug)
        }

        startWatchingXerr()

        // CE 可能在启动时沿用上次下发的 ZIP。已有资源包内容变动时补跑一次工作流。
        if (CraftEngineHook.registered) {
            Bukkit.getScheduler().runTaskLater(plugin, Runnable {
                if (refreshExistingPack || !packRegisteredWithCe) {
                    scheduleCeReload("启动自检", startupOnly = !refreshExistingPack)
                }
            }, 80L)
        }

        debug("已启用 · 悬停图 ${registry.entries.size} 张 · 文本引用 ${itemHoverText.hasReferences()} · ${XerrHook.status()} · ${CraftEngineHook.status()}")
        CraftEngineHook.conflictingMergeEntries().forEach {
            logger.warning("CraftEngine 的 config.yml 里还写着 Xerr 自己的资源包（$it）")
            logger.warning("它会把 Xerr 原始着色器也并进去，和我们注入版冲突，建议删掉那一行")
        }
    }

    fun disable() {
        registeredCommand?.unregister(server.commandMap)
        registeredCommand = null
        itemHoverTextHook.disable()
        chemdah.disable()
        hotbarRestrictions.disable()
        stopWatchingXerr()
    }

    private var registeredCommand: com.beautiful.xerr.extension.command.XextCommand? = null

    private fun registerCommands() {
        val command = com.beautiful.xerr.extension.command.XextCommand(this)
        server.commandMap.getCommand("xext")?.takeIf { it is com.beautiful.xerr.extension.command.XextCommand }
            ?.unregister(server.commandMap)
        server.commandMap.register("xerrenterval", command)
        registeredCommand = command
    }

    /**
     * `/xext status` 的输出。一行一条，格式和 Xerr 一样：
     * 成功 `&a`、进度 `&6`、错误 `&c`，前缀后 `&r` 复位。
     */
    fun statusSummary(): List<String> {
        val zip = File(File(dataFolder, "generated"), config.getString("resource-pack.output") ?: "resource_pack.zip")
        return listOf(
            message("status.hovers", "images" to registry.entries.size),
            message("status.pack", "file" to zip.name,
                "size" to if (zip.isFile) "${zip.length() / 1024} KB" else message("status.not-generated")),
            message("status.integrations", "xerr" to XerrHook.status(), "craftengine" to CraftEngineHook.status())
        )
    }

    // ------------------------------------------------------------------ 重载

    fun reloadAll(strict: Boolean = false) {
        val admissionFile = File(dataFolder, "hotbar-rules.yml")
        val admission = try {
            SlotRules.load(admissionFile)
        } catch (failure: Exception) {
            if (strict) throw IllegalArgumentException("hotbar-rules.yml: ${failure.message}", failure)
            logger.warning("无法读取快捷栏规则，沿用上次设置: ${failure.message}")
            slotRules
        }
        reloadConfig()
        chemdah.reload()
        language = LanguageFiles.load(plugin, "lang", config.getString("language"), null)
        debugEnabled = config.getBoolean("debug", false)
        registry = ImageRegistry(dataFolder).reload(logger::warning)
        itemHoverText.reload(registry, config.getBoolean("text-hover.enable", true), logger::warning)
        if (debugEnabled) debug("image.yml 定义 ${registry.entries.size} 个贴图")

        val layout = HotbarLayout.read(config, logger::warning)
        val newBuilder = PackBuilder(
            outputDir = File(dataFolder, "generated"),
            registry = registry,
            options = PackBuilder.Options(
                output = config.getString("resource-pack.output") ?: "resource_pack.zip",
                compression = config.getBoolean("resource-pack.compression", true)
            ),
            debug = ::debug,
            hotbar = layout
        )

        synchronized(buildLock) {
            builder = newBuilder
            hotbarLayout = layout
            dirty = true
        }
        slotRules = admission
        server.onlinePlayers.forEach(hotbarRestrictions::reconcileSelection)
        dumpConfig()
        ensurePack("重载", reload = true)
    }

    private fun currentStamp(): Long = XerrHook.stamp()

    private fun dumpConfig() {
        if (!debugEnabled) return
        debug("悬停图 ${registry.entries.size} 张 · 文本引用 ${itemHoverText.hasReferences()}")
    }

    // ------------------------------------------------------------------ 构建

    /**
     * 需要时重建，返回可以交给 CE 的包。
     *
     * 可能被 CE 的异步线程调用，所以这里不加锁去碰 Bukkit API。
     *
     * @param reason 触发原因，只用于日志
     * @param force  忽略指纹强制重建
     */
    fun providePack(reason: String = "CraftEngine 生成", force: Boolean = false): File? {
        val file = ensurePack(reason, force)

        // 正常模式只留这一行：CE 每合并一次报一次
        if (file != null) {
            info(
                "已重载 CE 材质包 · 构建耗时 ${if (lastBuildChanged) lastBuildMs else 0} ms"
            )
        } else {
            logger.warning("没有可交给 CraftEngine 的材质包（读不到 Xerr 资源包），本次沿用 CE 自己的内容")
        }
        return file
    }

    /**
     * @param reload 内容变化后要不要再叫 CE 重新合并。
     *               CE 的 cache 事件里调用时必须是 false —— 那本来就在生成过程中，
     *               再触发一次只会多绕一圈。
     * @return 构建出来（或上一次）的包
     */
    private fun ensurePack(reason: String, force: Boolean = false, reload: Boolean = false): File? {
        var changed = false
        val file = synchronized(buildLock) {
            val stamp = currentStamp()
            if (!force && !dirty && stamp == builtStamp) {
                lastBuildChanged = false
                return@synchronized lastPack?.takeIf { it.isFile }
            }

            val t0 = System.currentTimeMillis()
            val result = builder.build(XerrHook.pack())
            if (result == null) {
                // 读不到 Xerr 的包时保留旧的：宁可旧也不能把 Xerr 的内容弄丢
                lastBuildChanged = false
                return@synchronized lastPack?.takeIf { it.isFile }
            }

            builtStamp = stamp
            dirty = false
            lastPack = result.file
            lastBuildMs = System.currentTimeMillis() - t0
            lastBuildChanged = result.changed
            changed = result.changed

            if (result.changed) {
                debug(
                    "已重建 ${result.file.name} · ${result.entries} 个文件 · ${result.bytes} bytes · " +
                        "${result.millis} ms · 悬停着色器 ${result.injected} · " +
                        "悬停图 ${result.hovers}"
                )
            }
            result.file
        }

        if (changed && reload && CraftEngineHook.registered) scheduleCeReload(reason)
        return file
    }

    fun packFile(): File? = lastPack?.takeIf { it.isFile }

    // ------------------------------------------------------------------ 让 CE 重新生成

    private fun scheduleCeReload(reason: String, startupOnly: Boolean = false) {
        val enqueue = Runnable {
            if (!ceReloadPending && isEnabled) {
                ceReloadPending = true
                Bukkit.getScheduler().runTaskLater(plugin, Runnable {
                    ceReloadPending = false
                    if (startupOnly && packRegisteredWithCe) return@Runnable
                    runCatching {
                        Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "ce workflow default")
                    }.onFailure { debug("CraftEngine 材质包工作流失败（$reason） · ${it.message}") }
                }, 60L)
            }
        }
        if (Bukkit.isPrimaryThread()) enqueue.run() else Bukkit.getScheduler().runTask(plugin, enqueue)
    }

    fun rebuildPack(): File? = ensurePack("命令重建", force = true, reload = true)

    // ------------------------------------------------------------------ 监听 Xerr

    private fun startWatchingXerr() {
        stopWatchingXerr()
        var last = currentStamp()

        val task = Bukkit.getScheduler().runTaskTimerAsynchronously(plugin, Runnable {
            val now = currentStamp()
            if (now > 0 && now != last) {
                last = now
                // Xerr 刚打完包，我们跟着重建一次（这里已经在异步线程）
                runCatching { ensurePack("Xerr 重载", force = true, reload = true) }
            }
        }, 100L, 100L)

        watchTask = task
        debug("已开始监听 Xerr 资源包变化（每 5 秒）")
    }

    private fun stopWatchingXerr() {
        (watchTask as? org.bukkit.scheduler.BukkitTask)?.cancel()
        watchTask = null
    }

    // ------------------------------------------------------------------ 日志

    fun debug(msg: String) {
        if (debugEnabled) logger.info(msg)
    }

    fun info(msg: String) = logger.info(msg)
}