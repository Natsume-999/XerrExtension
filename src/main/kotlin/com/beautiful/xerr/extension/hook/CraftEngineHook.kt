package com.beautiful.xerr.extension.hook

import org.bukkit.Bukkit
import org.bukkit.event.Event
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.plugin.Plugin
import java.io.File
import java.nio.file.Path

/**
 * CraftEngine 对接：只使用官方异步资源包缓存事件注册外部 XerrExtension 包。
 * CE 客户端物品数据由 CE 自己解析；XerrExtension 不读取或修改 CE 物品定义。
 */
object CraftEngineHook {

    private const val EVENT = "net.momirealms.craftengine.bukkit.api.event.AsyncResourcePackCacheEvent"

    // ------------------------------------------------------------------ 资源包合并

    @Volatile
    var registered: Boolean = false
        private set

    @Volatile
    var error: String? = null
        private set

    fun packEventAvailable(): Boolean = try {
        Class.forName(EVENT)
        true
    } catch (_: Throwable) {
        false
    }

    /**
     * @param provider 返回要交给 CE 的资源包；返回 null 表示这一次没有可用的包
     * @return 是否挂接成功
     */
    fun register(plugin: Plugin, provider: () -> File?, onRegistered: () -> Unit, debug: (String) -> Unit): Boolean {
        val cls = try {
            Class.forName(EVENT)
        } catch (t: Throwable) {
            error = "找不到 $EVENT"
            return false
        }

        val method = try {
            cls.getMethod("registerExternalResourcePack", Path::class.java)
        } catch (t: Throwable) {
            error = "找不到 registerExternalResourcePack(Path)"
            return false
        }

        return try {
            Bukkit.getPluginManager().registerEvent(
                cls.asSubclass(Event::class.java),
                object : Listener {},
                EventPriority.MONITOR,
                { _, event ->
                    val file = try {
                        provider()
                    } catch (t: Throwable) {
                        debug("准备资源包失败: ${t.javaClass.simpleName}: ${t.message}")
                        null
                    }
                    if (file != null) {
                        try {
                            method.invoke(event, file.toPath())
                            onRegistered()
                        } catch (t: Throwable) {
                            debug("交给 CraftEngine 失败: ${t.javaClass.simpleName}: ${t.message}")
                        }
                    }
                },
                plugin,
                false
            )
            registered = true
            true
        } catch (t: Throwable) {
            error = "${t.javaClass.simpleName}: ${t.message}"
            false
        }
    }

    fun status(): String = when {
        registered -> "已交给 CraftEngine 合并"
        error != null -> "CraftEngine 对接失败（$error）"
        else -> "未对接（CraftEngine 不在）"
    }

    /**
     * CE 的 config.yml 里如果还写着 Xerr 自己的包，CE 会把两份着色器都并进去，
     * 同名文件只会留一份 —— 我们的注入版可能被它覆盖掉，白忙一场。
     * 这里只做检查并提示，不动用户的配置。
     */
    fun conflictingMergeEntries(): List<String> {
        val ce = try {
            Bukkit.getPluginManager().getPlugin("CraftEngine")?.dataFolder
        } catch (_: Throwable) {
            null
        } ?: return emptyList()

        val config = File(ce, "config.yml")
        if (!config.isFile) return emptyList()

        return try {
            config.readLines()
                .filter { it.contains("Xerr/generated/resource_pack.zip") || it.contains("Xerr\\generated\\resource_pack.zip") }
                .map { it.trim() }
        } catch (_: Throwable) {
            emptyList()
        }
    }
}
