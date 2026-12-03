package com.yitiaoshi.core

import com.yitiaoshi.core.model.Device
import com.yitiaoshi.core.model.Vendor
import com.yitiaoshi.core.rtsp.Rtsp
import kotlin.test.Test
import kotlin.test.assertEquals

class RtspTest {

    @Test
    fun addsCredentials() {
        val uri = Rtsp.withCredentials("rtsp://192.168.1.64:554/Streaming/Channels/101", "admin", "p@ss:1")
        assertEquals("rtsp://admin:p%40ss%3A1@192.168.1.64:554/Streaming/Channels/101", uri)
    }

    @Test
    fun keepsExistingCredentials() {
        val original = "rtsp://admin:admin@192.168.1.64:554/Streaming/Channels/101"
        assertEquals(original, Rtsp.withCredentials(original, "other", "other"))
    }

    @Test
    fun buildsVendorDefaults() {
        val hik = Device(ip = "192.168.1.64", vendor = Vendor.HIKVISION)
        assertEquals("rtsp://192.168.1.64:554/Streaming/Channels/101", Rtsp.defaultUri(hik))

        val dahua = Device(ip = "192.168.1.108", vendor = Vendor.DAHUA)
        assertEquals("rtsp://192.168.1.108:554/cam/realmonitor?channel=1&subtype=0", Rtsp.defaultUri(dahua))
    }
}
