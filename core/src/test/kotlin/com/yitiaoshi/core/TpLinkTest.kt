package com.yitiaoshi.core

import com.yitiaoshi.core.discover.WsDiscovery
import com.yitiaoshi.core.model.Device
import com.yitiaoshi.core.model.Vendor
import com.yitiaoshi.core.rtsp.Rtsp
import java.net.InetAddress
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class TpLinkTest {

    @Test
    fun guessesVendorFromModel() {
        assertEquals(Vendor.TPLINK, Vendor.guess("Tapo", "C200"))
        assertEquals(Vendor.TPLINK, Vendor.guess("TP-LINK", "VIGI C340"))
        assertEquals(Vendor.TPLINK, Vendor.guess("Kasa", "KC410S"))
        assertEquals(Vendor.HIKVISION, Vendor.guess("HIKVISION", "DS-2CD3T46"))
    }

    @Test
    fun rtspPaths() {
        val tapo = Device(ip = "192.168.1.50", vendor = Vendor.TPLINK)
        assertEquals("rtsp://192.168.1.50:554/stream1", Rtsp.defaultUri(tapo))
        assertEquals("rtsp://192.168.1.50:554/stream2", Rtsp.subStreamUri(tapo))
    }

    @Test
    fun httpsWebUrl() {
        assertEquals(
            "https://192.168.1.50",
            Device(ip = "192.168.1.50", httpPort = 443).webUrl,
        )
        assertEquals(
            "https://192.168.1.50:8443",
            Device(ip = "192.168.1.50", httpPort = 8443).webUrl,
        )
        assertEquals(
            "http://192.168.1.50",
            Device(ip = "192.168.1.50", httpPort = 80).webUrl,
        )
    }

    @Test
    fun wsDiscoveryRecognizesTapo() {
        val probeMatch = """<?xml version="1.0" encoding="UTF-8"?>
        <env:Envelope xmlns:env="http://www.w3.org/2003/05/soap-envelope"
                      xmlns:d="http://schemas.xmlsoap.org/ws/2005/04/discovery">
          <env:Body><d:ProbeMatches><d:ProbeMatch>
            <d:Scopes>onvif://www.onvif.org/name/TP-LINK%20Tapo%20Camera onvif://www.onvif.org/hardware/Tapo_C200 onvif://www.onvif.org/Profile/Streaming</d:Scopes>
            <d:XAddrs>http://192.168.1.50:2020/onvif/device_service</d:XAddrs>
          </d:ProbeMatch></d:ProbeMatches></env:Body>
        </env:Envelope>"""

        val device = WsDiscovery.parse(probeMatch, InetAddress.getByName("192.168.1.50"))
        assertNotNull(device)
        assertEquals(Vendor.TPLINK, device.vendor)
        assertEquals("Tapo_C200", device.model)
        assertEquals("http://192.168.1.50:2020/onvif/device_service", device.onvifXAddr)
    }
}
