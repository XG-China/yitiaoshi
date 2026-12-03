package com.yitiaoshi.core

import com.yitiaoshi.core.hik.SadpProtocol
import com.yitiaoshi.core.model.Vendor
import java.net.InetAddress
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class SadpProtocolTest {

    private val probeMatch = """<?xml version="1.0" encoding="utf-8"?>
<ProbeMatch>
  <Uuid>2f3c1e26-77b4-4a6d-9b0c-1a2b3c4d5e6f</Uuid>
  <Types>inquiry</Types>
  <DeviceSN>DS-2CD3T46WDV3-I3</DeviceSN>
  <DeviceType>DS-2CD3T46WDV3-I3</DeviceType>
  <DeviceDescription>IPCamera</DeviceDescription>
  <DeviceFactory>HIKVISION</DeviceFactory>
  <Encrypt>true</Encrypt>
  <MAC>c0-56-e3-11-22-33</MAC>
  <IPv4Address>192.168.1.64</IPv4Address>
  <IPv4SubnetMask>255.255.255.0</IPv4SubnetMask>
  <IPv4Gateway>192.168.1.1</IPv4Gateway>
  <HttpPort>80</HttpPort>
  <Port>8000</Port>
  <SDKPort>8000</SDKPort>
  <DHCP>false</DHCP>
  <Activated>false</Activated>
  <SoftwareVersion>V5.7.3</SoftwareVersion>
  <DSPVersion>V7.3</DSPVersion>
</ProbeMatch>"""

    @Test
    fun parsesProbeMatch() {
        val device = SadpProtocol.parseDevice(probeMatch, InetAddress.getByName("192.168.1.64"))
        assertNotNull(device)
        assertEquals("192.168.1.64", device.ip)
        assertEquals(Vendor.HIKVISION, device.vendor)
        assertEquals("C0:56:E3:11:22:33", device.mac)
        assertEquals("DS-2CD3T46WDV3-I3", device.model)
        assertEquals("DS-2CD3T46WDV3-I3", device.serial)
        assertEquals(false, device.activated)
        assertEquals(80, device.httpPort)
        assertEquals(8000, device.sdkPort)
        assertEquals("255.255.255.0", device.network?.netmask)
    }

    @Test
    fun ignoresNonProbeMatch() {
        assertEquals(null, SadpProtocol.parseDevice("<Response><Result>success</Result></Response>", null))
    }

    @Test
    fun updateXmlContainsEscapedValues() {
        val xml = SadpProtocol.updateXml(
            mac = "C0:56:E3:11:22:33",
            password = "p&a<ss",
            ip = "192.168.1.100",
            netmask = "255.255.255.0",
            gateway = "192.168.1.1",
            dhcp = false,
        )
        assertTrue(xml.contains("<Types>update</Types>"))
        assertTrue(xml.contains("<IPv4Address>192.168.1.100</IPv4Address>"))
        assertTrue(xml.contains("<Password>p&amp;a&lt;ss</Password>"))
        assertTrue(xml.contains("<DHCP>false</DHCP>"))
    }

    @Test
    fun parsesSuccessResult() {
        val result = SadpProtocol.parseResult("<Response><Result>success</Result></Response>")
        assertEquals(true, result?.success)
    }

    @Test
    fun parsesDeniedResult() {
        val result = SadpProtocol.parseResult("<Response><Result>denied</Result></Response>")
        assertEquals(false, result?.success)
        assertTrue(result?.message?.contains("密码") == true)
    }
}
