package com.yitiaoshi.core.vigi

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.yitiaoshi.core.onvif.OnvifPreset
import com.yitiaoshi.core.onvif.OnvifPtzInfo
import com.yitiaoshi.core.util.Mac

/** VIGI OpenAPI 响应解析。 */
object VigiParser {

    fun parseDeviceInfo(result: JsonObject): VigiDeviceInfo = VigiDeviceInfo(
        alias = result.stringOr("alias"),
        type = result.stringOr("type"),
        model = result.stringOr("model"),
        mac = Mac.normalize(result.stringOr("mac")),
        firmware = result.stringOr("swVer"),
        serial = result.stringOr("deviceId"),
    )

    fun parsePtzCapability(result: JsonObject): OnvifPtzInfo {
        val zoom = result.has("speed_z_max") && result.get("speed_z_max").isJsonPrimitive
        return OnvifPtzInfo(
            supported = true,
            continuous = true,
            absolute = true,
            zoom = zoom,
        )
    }

    fun parsePresets(response: JsonObject): List<OnvifPreset> {
        val result = response.resultOrNull() ?: return emptyList()
        val ids = result.get("id")?.takeIf { it.isJsonArray }?.asJsonArray ?: return emptyList()
        val names = result.get("name")?.takeIf { it.isJsonArray }?.asJsonArray
        return ids.mapIndexedNotNull { index, element ->
            val id = element.stringOrNull()?.takeIf { it.isNotBlank() } ?: return@mapIndexedNotNull null
            OnvifPreset(token = id, name = names?.getOrNull(index)?.stringOrNull().orEmpty())
        }
    }
}

internal fun JsonObject.stringOr(name: String): String =
    get(name)?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()

internal fun JsonObject.intOr(name: String, default: Int): Int {
    val element = get(name) ?: return default
    if (!element.isJsonPrimitive) return default
    return runCatching { element.asInt }.getOrDefault(default)
}

internal fun JsonObject.resultOrNull(): JsonObject? =
    get("result")?.takeIf { it.isJsonObject }?.asJsonObject

internal fun JsonElement.stringOrNull(): String? =
    if (isJsonPrimitive) runCatching { asString }.getOrNull() else null

private fun JsonArray.getOrNull(index: Int): JsonElement? =
    if (index in 0 until size()) get(index) else null
