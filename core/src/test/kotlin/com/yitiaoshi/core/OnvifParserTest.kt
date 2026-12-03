package com.yitiaoshi.core

import com.yitiaoshi.core.onvif.OnvifParser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class OnvifParserTest {

    @Test
    fun parsesDeviceInformation() {
        val doc = OnvifParser.parse(
            """<?xml version="1.0" encoding="UTF-8"?>
            <s:Envelope xmlns:s="http://www.w3.org/2003/05/soap-envelope"
                        xmlns:tds="http://www.onvif.org/ver10/device/wsdl">
              <s:Body>
                <tds:GetDeviceInformationResponse>
                  <tds:Manufacturer>HIKVISION</tds:Manufacturer>
                  <tds:Model>DS-2CD3T46WDV3-I3</tds:Model>
                  <tds:FirmwareVersion>V5.7.3 build 230313</tds:FirmwareVersion>
                  <tds:SerialNumber>DS-2CD3T46WDV3-I3</tds:SerialNumber>
                  <tds:HardwareId>88</tds:HardwareId>
                </tds:GetDeviceInformationResponse>
              </s:Body>
            </s:Envelope>""",
        )
        assertNotNull(doc)
        val info = OnvifParser.parseDeviceInfo(doc)
        assertEquals("HIKVISION", info.manufacturer)
        assertEquals("DS-2CD3T46WDV3-I3", info.model)
        assertEquals("88", info.hardwareId)
    }

    @Test
    fun parsesNetworkInterfaces() {
        val doc = OnvifParser.parse(
            """<?xml version="1.0" encoding="UTF-8"?>
            <s:Envelope xmlns:s="http://www.w3.org/2003/05/soap-envelope"
                        xmlns:tds="http://www.onvif.org/ver10/device/wsdl"
                        xmlns:tt="http://www.onvif.org/ver10/schema">
              <s:Body>
                <tds:GetNetworkInterfacesResponse>
                  <tds:NetworkInterfaces token="eth0">
                    <tt:Enabled>true</tt:Enabled>
                    <tt:Info>
                      <tt:Name>eth0</tt:Name>
                      <tt:HwAddress>C0:56:E3:11:22:33</tt:HwAddress>
                    </tt:Info>
                    <tt:IPv4>
                      <tt:Enabled>true</tt:Enabled>
                      <tt:Config>
                        <tt:DHCP>false</tt:DHCP>
                        <tt:Manual>
                          <tt:Address>192.168.1.64</tt:Address>
                          <tt:PrefixLength>24</tt:PrefixLength>
                        </tt:Manual>
                      </tt:Config>
                    </tt:IPv4>
                  </tds:NetworkInterfaces>
                </tds:GetNetworkInterfacesResponse>
              </s:Body>
            </s:Envelope>""",
        )
        assertNotNull(doc)
        val interfaces = OnvifParser.parseNetworkInterfaces(doc)
        assertEquals(1, interfaces.size)
        assertEquals("eth0", interfaces[0].token)
        assertEquals("192.168.1.64", interfaces[0].ip)
        assertEquals("255.255.255.0", interfaces[0].netmask)
        assertEquals("C0:56:E3:11:22:33", interfaces[0].hwAddress)
    }

    @Test
    fun parsesProfilesAndStreamUri() {
        val profilesDoc = OnvifParser.parse(
            """<?xml version="1.0" encoding="UTF-8"?>
            <s:Envelope xmlns:s="http://www.w3.org/2003/05/soap-envelope"
                        xmlns:trt="http://www.onvif.org/ver10/media/wsdl"
                        xmlns:tt="http://www.onvif.org/ver10/schema">
              <s:Body>
                <trt:GetProfilesResponse>
                  <trt:Profiles token="Profile_1" fixed="true">
                    <tt:Name>mainStream</tt:Name>
                    <tt:VideoEncoderConfiguration token="VideoEncoder_1">
                      <tt:Encoding>H264</tt:Encoding>
                      <tt:Resolution><tt:Width>1920</tt:Width><tt:Height>1080</tt:Height></tt:Resolution>
                      <tt:RateControl>
                        <tt:FrameRateLimit>25</tt:FrameRateLimit>
                        <tt:BitrateLimit>4096</tt:BitrateLimit>
                      </tt:RateControl>
                    </tt:VideoEncoderConfiguration>
                  </trt:Profiles>
                </trt:GetProfilesResponse>
              </s:Body>
            </s:Envelope>""",
        )
        assertNotNull(profilesDoc)
        val profiles = OnvifParser.parseProfiles(profilesDoc)
        assertEquals(1, profiles.size)
        assertEquals("Profile_1", profiles[0].token)
        assertEquals("1920x1080", profiles[0].resolutionLabel)
        assertEquals(25, profiles[0].fps)

        val uriDoc = OnvifParser.parse(
            """<s:Envelope xmlns:s="http://www.w3.org/2003/05/soap-envelope"
               xmlns:trt="http://www.onvif.org/ver10/media/wsdl"
               xmlns:tt="http://www.onvif.org/ver10/schema">
              <s:Body><trt:GetStreamUriResponse>
                <trt:MediaUri>
                  <tt:Uri>rtsp://192.168.1.64:554/Streaming/Channels/101</tt:Uri>
                </trt:MediaUri>
              </trt:GetStreamUriResponse></s:Body>
            </s:Envelope>""",
        )
        assertEquals("rtsp://192.168.1.64:554/Streaming/Channels/101", OnvifParser.parseStreamUri(uriDoc!!))
    }

    @Test
    fun parsesFault() {
        val doc = OnvifParser.parse(
            """<s:Envelope xmlns:s="http://www.w3.org/2003/05/soap-envelope">
              <s:Body><s:Fault>
                <s:Code><s:Value>s:Sender</s:Value></s:Code>
                <s:Reason><s:Text xml:lang="en">Sender not Authorized</s:Text></s:Reason>
              </s:Fault></s:Body></s:Envelope>""",
        )
        assertEquals("s:Sender: Sender not Authorized", OnvifParser.parseFault(doc!!))
    }

    @Test
    fun parsesPtzServiceAndNodes() {
        val services = OnvifParser.parse(
            """<s:Envelope xmlns:s="http://www.w3.org/2003/05/soap-envelope"
                         xmlns:tds="http://www.onvif.org/ver10/device/wsdl">
              <s:Body><tds:GetServicesResponse>
                <tds:Service>
                  <tds:Namespace>http://www.onvif.org/ver10/media/wsdl</tds:Namespace>
                  <tds:XAddr>http://192.168.1.50/onvif/media_service</tds:XAddr>
                </tds:Service>
                <tds:Service>
                  <tds:Namespace>http://www.onvif.org/ver20/ptz/wsdl</tds:Namespace>
                  <tds:XAddr>http://192.168.1.50/onvif/ptz_service</tds:XAddr>
                </tds:Service>
              </tds:GetServicesResponse></s:Body>
            </s:Envelope>""",
        )
        assertEquals("http://192.168.1.50/onvif/ptz_service", OnvifParser.parsePtzServiceXAddr(services!!))

        val nodes = OnvifParser.parse(
            """<s:Envelope xmlns:s="http://www.w3.org/2003/05/soap-envelope"
                         xmlns:tptz="http://www.onvif.org/ver20/ptz/wsdl"
                         xmlns:tt="http://www.onvif.org/ver10/schema">
              <s:Body><tptz:GetNodesResponse>
                <tptz:PTZNode token="ptz1">
                  <tt:HomeSupported>true</tt:HomeSupported>
                  <tt:SupportedPTZSpaces>
                    <tt:ContinuousPanTiltVelocitySpace>
                      <tt:URI>http://www.onvif.org/ver10/tptz/PanTiltSpaces/VelocityGenericSpace</tt:URI>
                    </tt:ContinuousPanTiltVelocitySpace>
                    <tt:ContinuousZoomVelocitySpace>
                      <tt:URI>http://www.onvif.org/ver10/tptz/ZoomSpaces/VelocityGenericSpace</tt:URI>
                    </tt:ContinuousZoomVelocitySpace>
                    <tt:AbsolutePanTiltPositionSpace>
                      <tt:URI>http://www.onvif.org/ver10/tptz/PanTiltSpaces/PositionGenericSpace</tt:URI>
                    </tt:AbsolutePanTiltPositionSpace>
                  </tt:SupportedPTZSpaces>
                </tptz:PTZNode>
              </tptz:GetNodesResponse></s:Body>
            </s:Envelope>""",
        )
        val info = OnvifParser.parsePtzNodes(nodes!!, "http://192.168.1.50/onvif/ptz_service")
        assertEquals(true, info.supported)
        assertEquals(true, info.continuous)
        assertEquals(true, info.absolute)
        assertEquals(true, info.zoom)
        assertEquals(true, info.home)
        assertEquals("http://192.168.1.50/onvif/ptz_service", info.xaddr)
    }

    @Test
    fun parsesPresets() {
        val doc = OnvifParser.parse(
            """<s:Envelope xmlns:s="http://www.w3.org/2003/05/soap-envelope"
                         xmlns:tptz="http://www.onvif.org/ver20/ptz/wsdl"
                         xmlns:tt="http://www.onvif.org/ver10/schema">
              <s:Body><tptz:GetPresetsResponse>
                <tptz:Preset token="1"><tt:Name>Home</tt:Name></tptz:Preset>
                <tptz:Preset token="2"><tt:Name>Gate</tt:Name></tptz:Preset>
              </tptz:GetPresetsResponse></s:Body>
            </s:Envelope>""",
        )
        val presets = OnvifParser.parsePresets(doc!!)
        assertEquals(2, presets.size)
        assertEquals("Home", presets[0].name)
        assertEquals("2", presets[1].token)
    }
}
