package com.wy.openx.plugin

import android.content.Context

/**
 * 服务型插件的「App 启动时自动启动」开关。
 *
 * 存宿主 prefs 而不是插件的 env：env 是插件自己的配置，
 * 而「要不要在 App 启动时把它拉起来」是用户对宿主的偏好
 * （与 `PluginOverlayWindow` 的浮窗自启开关同一套思路）。
 *
 * 默认关闭。插件可以用清单 `serviceAutoStart: true` 声明默认值。
 */
object PluginServiceAutoStart {

    private const val PREFS = "openx_plugin_service_autostart"
    private const val KEY_PREFIX = "enabled_"

    fun isEnabled(context: Context, manifest: PluginManifest): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val key = KEY_PREFIX + manifest.id
        return if (prefs.contains(key)) {
            prefs.getBoolean(key, false)
        } else {
            manifest.serviceAutoStart
        }
    }

    fun setEnabled(context: Context, pluginId: String, on: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_PREFIX + pluginId, on)
            .apply()
    }

    /**
     * App 启动时把勾了自启的服务拉起来。
     *
     * 只处理「有 service 脚本」的插件；单靠定时任务的插件由宿主自己的调度器负责，
     * 不在这里重复启动。
     *
     * 返回成功启动的插件 id，供调用方记日志。
     */
    fun restoreAll(context: Context, store: PluginStore): List<String> {
        val started = mutableListOf<String>()
        val plugins = runCatching { store.load() }.getOrElse { return started }
        for (plugin in plugins) {
            val manifest = plugin.manifest
            if (manifest.service.isBlank()) continue
            if (!isEnabled(context, manifest)) continue
            if (PluginServiceManager.isRunning(manifest.id)) continue
            val result = runCatching {
                val src = store.readServiceSource(plugin)
                    ?: error("服务脚本不存在：${manifest.service}")
                val bridge = PluginHostActionsBridge(
                    context, manifest.id, manifest.grantedPermissions
                )
                PluginServiceManager.start(manifest, src, bridge)
            }
            result.onSuccess { started.add(manifest.id) }
        }
        return started
    }
}
