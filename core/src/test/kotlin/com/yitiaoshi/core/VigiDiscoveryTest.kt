package com.yitiaoshi.core

import com.yitiaoshi.core.discover.VigiDiscovery
import com.yitiaoshi.core.model.DiscoveryProtocol
import com.yitiaoshi.core.model.Vendor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class VigiDiscoveryTest {

    private val replyJson = """{"error_code":0,"result":{
        "device_name":"VIGI Test",
        "device_type":"IPCAM",
        "device_model":"VIGI C540V",
        "ip":"192.168.1.60",
        "mac":"AA-BB-CC-DD-EE-FF",
        "factory_default":false,
        "openapi_port":20443,
        "openapi_version":"1.3"
    }}"""

    @Test
    fun buildsHeaderVariants() {
        val requests = VigiDiscovery.buildRequests(0x01020304)
        assertEquals(4, requests.size)
        assertTrue(requests.all { it.size == 16 })

        val buffer = ByteBuffer.wrap(requests[0]).order(ByteOrder.BIG_ENDIAN)
        assertEquals(0x01, buffer.get().toInt())
        assertEquals(0x00, buffer.get().toInt())
        assertEquals(0x22, buffer.get().toInt())
        assertEquals(0x01, buffer.get().toInt())
        assertEquals(1, buffer.short.toInt())
        assertEquals(0, buffer.short.toInt())
        assertEquals(0x01020304, buffer.int)
    }

    @Test
    fun buildsUnicastHeader() {
        val request = VigiDiscovery.buildRequests(1, 0x12)[0]
        assertEquals(0x12, request[2].toInt())
    }

    @Test
    fun parsesReplyWithHeaderPrefix() {
        val header = ByteArray(16)
        val payload = header + replyJson.toByteArray(Charsets.UTF_8)

        val device = VigiDiscovery.parse(payload)
        assertNotNull(device)
        assertEquals("192.168.1.60", device.ip)
        assertEquals(Vendor.TPLINK, device.vendor)
        assertEquals("VIGI C540V", device.model)
        assertEquals("AA:BB:CC:DD:EE:FF", device.mac)
        assertEquals(20443, device.openApiPort)
        assertTrue(device.sources.contains(DiscoveryProtocol.VIGI_ODP))
    }

    @Test
    fun ignoresErrorReply() {
        val json = """{"error_code":1,"result":{}}"""
        assertNull(VigiDiscovery.parse(json.toByteArray(Charsets.UTF_8)))
    }

    @Test
    fun ignoresNonJson() {
        assertNull(VigiDiscovery.parse(byteArrayOf(0, 1, 2, 3)))
    }
}
