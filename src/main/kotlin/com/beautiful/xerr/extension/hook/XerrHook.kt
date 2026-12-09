package com.beautiful.xerr.extension.hook

import org.bukkit.Bukkit
import java.io.File

/**
 * Xerr 对接
 *
 * ── 着色器共存 ────────────────────────────────────────────────────
 * Xerr 会往客户端下发自己的 text.vsh / text.fsh（26.3 版 1854 行）。
 * 两个包写同一个路径时客户端只认一份，所以我们的包**直接继承**它的着色器：
 * 读 Xerr 生成的 resource_pack.zip，在它自己的路径上注入悬停逻辑，再整体发出去。
 * Xerr 的 HUD / 屏幕效果 / 头像 和我们的悬停图因此能同时工作。
 *
 * ── 重载 ─────────────────────────────────────────────────────────
 * Xerr 没有公开的「重载完成」事件（api 包只有 popup/screen/compass/tooltip，
 * core.loader.* 按官方文档属于内部实现不在兼容范围），所以盯它的产物：
 * generated/resource_pack.zip 一变，就说明它刚打完包。
 */
object XerrHook {

    private const val PLUGIN = "Xerr"

    fun available(): Boolean = try {
        val pm = Bukkit.getPluginManager()
        val p = pm.getPlugin(PLUGIN)
        p != null && pm.isPluginEnabled(p)
    } catch (_: Throwable) {
        false
    }

    fun dataFolder(): File? = try {
        Bukkit.getPluginManager().getPlugin(PLUGIN)?.dataFolder
    } catch (_: Throwable) {
        null
    }

    /** Xerr 生成的资源包 */
    fun pack(): File? = dataFolder()?.let { File(it, "generated/resource_pack.zip") }?.takeIf { it.isFile }

    /** 资源包指纹：修改时间 + 大小（只比时间戳在粗粒度文件系统上会漏） */
    fun stamp(): Long {
        val f = pack() ?: return -1L
        return (f.lastModified() shl 20) xor (f.length() and 0xFFFFF)
    }

    fun status(): String = if (pack() != null) "继承 Xerr 着色器" else "暂时读不到 Xerr 资源包"
}