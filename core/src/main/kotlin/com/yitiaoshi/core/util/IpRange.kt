package com.yitiaoshi.core.util

/**
 * 把用户输入的网段描述展开成 IP 列表。
 *
 * 支持：
 *  - 单个 IP：`192.168.1.64`
 *  - CIDR：`192.168.0.0/24`
 *  - 完整范围：`192.168.0.10-192.168.0.60`
 *  - 末位简写：`192.168.0.10-60`
 */
object IpRange {

    /** 一次最多扫 4096 个地址（/20），避免把现场网络和手机拖死。 */
    const val MAX_HOSTS = 4096

    private sealed interface Spec {
        data class Single(val ip: String) : Spec
        data class Range(val start: String, val end: String) : Spec
        data class Cidr(val network: String, val prefix: Int) : Spec
    }

    fun parse(input: String): Result<List<String>> {
        val text = input.trim()
        if (text.isEmpty()) return Result.failure(IllegalArgumentException("请输入网段或 IP"))

        return runCatching {
            val spec = when {
                text.contains('/') -> parseCidr(text)
                text.contains('-') -> parseRange(text)
                Ip.isValid(text) -> Spec.Single(text)
                else -> error("格式不正确，支持 192.168.0.0/24、192.168.0.10-60、单个 IP")
            }
            expand(spec)
        }
    }

    /**
     * 多网段输入：用逗号、分号、空格或换行分隔，例如
     * `192.168.1.0/24, 192.168.2.0/24, 10.0.0.10-60`。
     * 合计最多 maxTotal 个地址，自动去重。
     */
    fun parseMany(input: String, maxTotal: Int = MAX_HOSTS): Result<List<String>> {
        val tokens = input.split(Regex("[,;\\s]+")).filter { it.isNotBlank() }
        if (tokens.isEmpty()) return Result.failure(IllegalArgumentException("请输入网段或 IP"))
        if (maxTotal <= 0) return Result.failure(IllegalArgumentException("地址上限不正确"))

        val result = LinkedHashSet<String>()
        for (token in tokens) {
            val list = parse(token).getOrElse { return Result.failure(it) }
            result.addAll(list)
            if (result.size > maxTotal) {
                return Result.failure(
                    IllegalArgumentException("多个网段合计最多 $maxTotal 个地址，请减少范围"),
                )
            }
        }
        return Result.success(result.toList())
    }

    private fun parseCidr(text: String): Spec {
        val parts = text.split('/')
        if (parts.size != 2) error("CIDR 格式应为 192.168.0.0/24")
        val network = parts[0].trim()
        if (!Ip.isValid(network)) error("网段地址不合法：$network")
        val prefix = parts[1].trim().toIntOrNull() ?: error("前缀长度不合法")
        if (prefix !in 0..32) error("前缀长度需在 0-32 之间")
        return Spec.Cidr(network, prefix)
    }

    private fun parseRange(text: String): Spec {
        val parts = text.split('-', limit = 2).map { it.trim() }
        if (parts.size != 2) error("范围格式应为 192.168.0.10-192.168.0.60")
        val start = parts[0]
        if (!Ip.isValid(start)) error("起始地址不合法：$start")

        val end = if (Ip.isValid(parts[1])) {
            parts[1]
        } else {
            val last = parts[1].toIntOrNull() ?: error("结束地址不合法：${parts[1]}")
            if (last !in 0..255) error("结束地址最后一段需在 0-255 之间")
            val octets = start.split('.')
            "${octets[0]}.${octets[1]}.${octets[2]}.$last"
        }
        if (!Ip.isValid(end)) error("结束地址不合法：$end")
        if ((Ip.toLong(end) ?: 0) < (Ip.toLong(start) ?: 0)) error("结束地址不能小于起始地址")
        return Spec.Range(start, end)
    }

    private fun expand(spec: Spec): List<String> = when (spec) {
        is Spec.Single -> listOf(spec.ip)

        is Spec.Range -> {
            val start = Ip.toLong(spec.start) ?: error("起始地址不合法")
            val end = Ip.toLong(spec.end) ?: error("结束地址不合法")
            val count = end - start + 1
            if (count > MAX_HOSTS) error("范围太大，一次最多 $MAX_HOSTS 个地址")
            (start..end).map { Ip.fromLong(it) }
        }

        is Spec.Cidr -> {
            val address = Ip.toLong(spec.network) ?: error("网段地址不合法")
            val mask = if (spec.prefix == 0) 0L else (0xFFFFFFFFL shl (32 - spec.prefix)) and 0xFFFFFFFFL
            val network = address and mask
            val broadcast = network or (0xFFFFFFFFL xor mask)
            val hostCount = if (spec.prefix >= 31) {
                broadcast - network + 1
            } else {
                broadcast - network - 1
            }
            if (hostCount > MAX_HOSTS) {
                error("网段太大（$hostCount 个地址），一次最多 $MAX_HOSTS 个，可拆成多个 /20")
            }
            if (spec.prefix >= 31) {
                (network..broadcast).map { Ip.fromLong(it) }
            } else {
                ((network + 1) until broadcast).map { Ip.fromLong(it) }
            }
        }
    }
}
