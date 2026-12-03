package com.yitiaoshi.app.net

import android.content.Context
import android.net.wifi.WifiManager

/**
 * Android 的 Wi-Fi 驱动默认会丢弃组播包，发现前必须持有 MulticastLock。
 * 用一次扫描拿一次，避免长期占用耗电。
 */
class MulticastLock(private val context: Context) : AutoCloseable {

    private var lock: WifiManager.MulticastLock? = null

    fun acquire() {
        if (lock != null) return
        val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return
        lock = wifi.createMulticastLock("yitiaoshi-discovery").apply {
            setReferenceCounted(false)
            runCatching { acquire() }
        }
    }

    override fun close() {
        runCatching { lock?.release() }
        lock = null
    }
}
