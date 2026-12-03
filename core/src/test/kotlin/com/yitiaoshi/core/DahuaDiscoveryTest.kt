package com.yitiaoshi.core

import com.yitiaoshi.core.discover.DahuaDiscovery
import com.yitiaoshi.core.model.Vendor
import java.net.InetAddress
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class DahuaDiscoveryTest {

    private val reply = """
        {"id":10000,"method":"client.notifyDevInfo","params":{"deviceInfo":{
        "AlarmInputChannels":0,"AlarmOutputChannels":0,"DeviceClass":"IPC",
        "DeviceType":"IPC-HDW2431T-AS","HttpPort":80,
        "IPv4Address":{"DefaultGateway":"192.168.1.1","DhcpEnable":false,
        "IPAddress":"192.168.1.108","SubnetMask":"255.255.255.0"},
        "MachineName":"IPC-HDW2431T-AS","Manufacturer":"Private","Port":37777,
        "SerialNo":"4L08C3FPAZ00001","Vendor":"Dahua","Version":"2.800.00.0"}}}
    """.trimIndent()

    @Test
    fun probeHeaderLayout() {
        val packet = DahuaDiscovery.probePacket()
        val buffer = ByteBuffer.wrap(packet).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(32, buffer.getInt())
        val magic = ByteArray(4).also { buffer.get(it) }
        assertEquals("DHIP", String(magic, Charsets.US_ASCII))
        buffer.getLong()
        val bodyLength = buffer.getLong()
        assertEquals(packet.size - 32L, bodyLength)
        assertTrue(String(packet, Charsets.UTF_8).endsWith("DHDiscover.search\",\"params\":{\"mac\":\"\",\"uni\":1}}"))
    }

    @Test
    fun parsesReply() {
        val device = DahuaDiscovery.parse(reply, InetAddress.getByName("192.168.1.108"))
        assertNotNull(device)
        assertEquals("192.168.1.108", device.ip)
        assertEquals(Vendor.DAHUA, device.vendor)
        assertEquals("IPC-HDW2431T-AS", device.model)
        assertEquals("4L08C3FPAZ00001", device.serial)
        assertEquals(37777, device.sdkPort)
        assertEquals("192.168.1.1", device.network?.gateway)
        assertEquals("255.255.255.0", device.network?.netmask)
    }

    @Test
    fun ignoresEchoedProbe() {
        val echoed = String(DahuaDiscovery.probePacket(), Charsets.UTF_8)
        assertEquals(null, DahuaDiscovery.parse(echoed, null))
    }
}
