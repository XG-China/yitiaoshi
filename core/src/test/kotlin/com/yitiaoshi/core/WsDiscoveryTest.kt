package com.yitiaoshi.core

import com.yitiaoshi.core.discover.WsDiscovery
import com.yitiaoshi.core.model.Vendor
import java.net.InetAddress
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class WsDiscoveryTest {

    private val probeMatch = """<?xml version="1.0" encoding="UTF-8"?>
<env:Envelope xmlns:env="http://www.w3.org/2003/05/soap-envelope"
              xmlns:dn="http://www.onvif.org/ver10/network/wsdl"
              xmlns:d="http://schemas.xmlsoap.org/ws/2005/04/discovery">
  <env:Body>
    <d:ProbeMatches>
      <d:ProbeMatch>
        <a:EndpointReference xmlns:a="http://schemas.xmlsoap.org/ws/2004/08/addressing">
          <a:Address>urn:uuid:6d7f3a2e-1111-2222-3333-444455556666</a:Address>
        </a:EndpointReference>
        <d:Types>dn:NetworkVideoTransmitter</d:Types>
        <d:Scopes>onvif://www.onvif.org/type/video_encoder onvif://www.onvif.org/location/country/China onvif://www.onvif.org/hardware/DS-2CD3T46WDV3-I3 onvif://www.onvif.org/name/HIKVISION%20IPC onvif://www.onvif.org/Profile/Streaming</d:Scopes>
        <d:XAddrs>http://192.168.1.64/onvif/device_service</d:XAddrs>
        <d:MetadataVersion>1</d:MetadataVersion>
      </d:ProbeMatch>
    </d:ProbeMatches>
  </env:Body>
</env:Envelope>"""

    @Test
    fun parsesProbeMatch() {
        val device = WsDiscovery.parse(probeMatch, InetAddress.getByName("192.168.1.64"))
        assertNotNull(device)
        assertEquals("192.168.1.64", device.ip)
        assertEquals("http://192.168.1.64/onvif/device_service", device.onvifXAddr)
        assertEquals("DS-2CD3T46WDV3-I3", device.model)
        assertEquals("HIKVISION IPC", device.name)
        assertEquals(Vendor.HIKVISION, device.vendor)
        assertTrue(device.sources.contains(com.yitiaoshi.core.model.DiscoveryProtocol.ONVIF_WS))
    }

    @Test
    fun ignoresNonDiscoveryXml() {
        assertEquals(null, WsDiscovery.parse("<Response><Result>success</Result></Response>", null))
    }
}
