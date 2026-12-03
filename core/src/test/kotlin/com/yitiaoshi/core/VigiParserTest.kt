package com.yitiaoshi.core

import com.google.gson.JsonParser
import com.yitiaoshi.core.vigi.VigiParser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class VigiParserTest {

    @Test
    fun parsesDeviceInfo() {
        val response = JsonParser.parseString(
            """{
              "method": "getDeviceInfo",
              "errCode": 0,
              "result": {
                "alias": "openapi-test",
                "type": "SECUR.IPCAM",
                "model": "VIGI C540S",
                "mac": "00-0A-EB-01-88-11",
                "deviceId": "80217D4B87B119E91F1EB085EE1000C100112001",
                "hwVer": "1.0",
                "swVer": "1.0.0 Build 202011 Rel.65962n"
              }
            }""",
        ).asJsonObject

        val info = VigiParser.parseDeviceInfo(response.getAsJsonObject("result"))
        assertEquals("openapi-test", info.alias)
        assertEquals("VIGI C540S", info.model)
        assertEquals("00:0A:EB:01:88:11", info.mac)
        assertEquals("1.0.0 Build 202011 Rel.65962n", info.firmware)
        assertEquals("80217D4B87B119E91F1EB085EE1000C100112001", info.serial)
    }

    @Test
    fun parsesPtzCapabilityWithZoom() {
        val response = JsonParser.parseString(
            """{"method":"getPTZCapability","errCode":0,"result":{
                "speed_x_max":"1.000000","speed_y_max":"1.000000","speed_z_max":"1.000000"
            }}""",
        ).asJsonObject

        val info = VigiParser.parsePtzCapability(response.getAsJsonObject("result"))
        assertTrue(info.supported)
        assertTrue(info.continuous)
        assertTrue(info.absolute)
        assertTrue(info.zoom)
    }

    @Test
    fun parsesPtzCapabilityWithoutZoom() {
        val response = JsonParser.parseString(
            """{"method":"getPTZCapability","errCode":0,"result":{
                "speed_x_max":"1.000000","speed_y_max":"1.000000"
            }}""",
        ).asJsonObject

        val info = VigiParser.parsePtzCapability(response.getAsJsonObject("result"))
        assertTrue(info.supported)
        assertFalse(info.zoom)
    }

    @Test
    fun parsesPresets() {
        val response = JsonParser.parseString(
            """{"method":"getPresetPoint","errCode":0,"result":{
                "id":["3"],
                "name":["vigi-test"],
                "position_pan":["0.200000"],
                "position_tilt":["0.600000"]
            }}""",
        ).asJsonObject

        val presets = VigiParser.parsePresets(response)
        assertEquals(1, presets.size)
        assertEquals("3", presets[0].token)
        assertEquals("vigi-test", presets[0].name)
    }
}
