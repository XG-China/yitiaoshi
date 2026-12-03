package com.yitiaoshi.core.util

/** MAC 地址格式化。 */
object Mac {

    /** 统一成 AA:BB:CC:DD:EE:FF，无法识别时返回空串。 */
    fun normalize(raw: String): String {
        val hex = raw.filter(Char::isLetterOrDigit).uppercase()
        if (hex.length != 12 || hex.any { it !in "0123456789ABCDEF" }) return ""
        return hex.chunked(2).joinToString(":")
    }

    /** 只保留十六进制，用于比较不同分隔符写法的 MAC。 */
    fun compact(raw: String): String = raw.filter(Char::isLetterOrDigit).uppercase()
}
