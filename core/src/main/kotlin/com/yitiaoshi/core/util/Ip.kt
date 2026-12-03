package com.yitiaoshi.core.util

/** IPv4 地址 / 掩码工具。 */
object Ip {

    fun isValid(address: String): Boolean {
        val parts = address.trim().split('.')
        if (parts.size != 4) return false
        return parts.all { part ->
            part.isNotEmpty() && part.all(Char::isDigit) && part.toIntOrNull()?.let { it in 0..255 } == true
        }
    }

    fun toLong(address: String): Long? {
        if (!isValid(address)) return null
        return address.split('.').fold(0L) { acc, part -> (acc shl 8) or part.toLong() }
    }

    fun fromLong(value: Long): String =
        listOf(24, 16, 8, 0).joinToString(".") { shift -> ((value shr shift) and 0xFF).toString() }

    /** 255.255.255.0 -> 24，非法或非连续掩码返回 null。 */
    fun prefixLength(netmask: String): Int? {
        val value = toLong(netmask) ?: return null
        val bits = value.toString(2).padStart(32, '0')
        val firstZero = bits.indexOf('0')
        if (firstZero == -1) return 32
        if (bits.substring(firstZero).any { it == '1' }) return null
        return firstZero
    }

    fun netmask(prefixLength: Int): String {
        val prefix = prefixLength.coerceIn(0, 32)
        val value = if (prefix == 0) 0L else (0xFFFFFFFFL shl (32 - prefix)) and 0xFFFFFFFFL
        return fromLong(value)
    }

    fun sameSubnet(a: String, b: String, netmask: String): Boolean {
        val mask = toLong(netmask) ?: return false
        val x = toLong(a) ?: return false
        val y = toLong(b) ?: return false
        return (x and mask) == (y and mask)
    }
}
