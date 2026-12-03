package com.yitiaoshi.core.discover

import com.yitiaoshi.core.model.Device
import com.yitiaoshi.core.model.DiscoveryProtocol
import com.yitiaoshi.core.model.Vendor
import com.yitiaoshi.core.net.LocalInterface
import com.yitiaoshi.core.net.UdpProbe
import com.yitiaoshi.core.util.Xml
import com.yitiaoshi.core.util.Xml.attr
import com.yitiaoshi.core.util.Xml.child
import com.yitiaoshi.core.util.Xml.childText
import com.yitiaoshi.core.util.Xml.descendants
import com.yitiaoshi.core.util.Xml.name
import java.net.InetAddress
import java.net.URI
import java.net.URLDecoder
import java.util.UUID
import org.w3c.dom.Document

/**
 * ONVIF WS-Discovery（组播 239.255.255.250:3702）。
 */
object WsDiscovery {

    const val MULTICAST_ADDRESS = "239.255.255.250"
    const val PORT = 3702

    fun probeText(): String {
        val messageId = "urn:uuid:${UUID.randomUUID()}"
        return """<?xml version="1.0" encoding="UTF-8"?>
<s:Envelope xmlns:s="http://www.w3.org/2003/05/soap-envelope" xmlns:a="http://schemas.xmlsoap.org/ws/2004/08/addressing">
  <s:Header>
    <a:Action s:mustUnderstand="1">http://schemas.xmlsoap.org/ws/2005/04/discovery/Probe</a:Action>
    <a:MessageID>$messageId</a:MessageID>
    <a:ReplyTo><a:Address>http://schemas.xmlsoap.org/ws/2004/08/addressing/role/anonymous</a:Address></a:ReplyTo>
    <a:To s:mustUnderstand="1">urn:schemas-xmlsoap-org:ws:2005:04:discovery</a:To>
  </s:Header>
  <s:Body>
    <Probe xmlns="http://schemas.xmlsoap.org/ws/2005/04/discovery">
      <d:Types xmlns:d="http://schemas.xmlsoap.org/ws/2005/04/discovery" xmlns:dn="http://www.onvif.org/ver10/network/wsdl">dn:NetworkVideoTransmitter</d:Types>
    </Probe>
  </s:Body>
</s:Envelope>"""
    }

    fun scan(iface: LocalInterface, timeoutMs: Long, emit: (Device) -> Unit) {
        UdpProbe(iface).use { probe ->
            probe.send(probeText().toByteArray(Charsets.UTF_8), MULTICAST_ADDRESS, PORT)
            probe.receive(timeoutMs) { bytes, sender ->
                parse(bytes, sender)?.let(emit)
            }
        }
    }

    fun parse(payload: ByteArray, sender: InetAddress): Device? =
        runCatching { parse(String(payload, Charsets.UTF_8), sender) }.getOrNull()

    fun parse(text: String, sender: InetAddress? = null): Device? {
        val doc: Document = Xml.parse(text) ?: return null
        val match = doc.descendants("ProbeMatch").firstOrNull() ?: return null

        val xaddrs = match.childText("XAddrs")
            ?.split(Regex("\\s+"))
            ?.firstOrNull { it.startsWith("http", ignoreCase = true) }
            ?: return null

        val uri = runCatching { URI(xaddrs) }.getOrNull()
        val host = uri?.host ?: sender?.hostAddress ?: return null
        if (!host.contains('.')) return null

        val scopes = match.childText("Scopes")
            ?.split(Regex("\\s+"))
            ?.mapNotNull { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrNull() }
            ?: emptyList()

        fun scope(fragment: String): String? =
            scopes.firstOrNull { it.contains(fragment, ignoreCase = true) }?.substringAfter(fragment)

        val name = scope("/name/")
        val hardware = scope("/hardware/")
        val location = scope("/location/")

        val endpoint = match.child("EndpointReference")
            ?.childText("Address")

        val port = uri?.port?.takeIf { it > 0 } ?: 80
        val hostPart = if (port == 80) host else "$host:$port"
        val normalizedXAddr = if (xaddrs.startsWith("http", true)) xaddrs else "http://$hostPart/onvif/device_service"

        val vendor = Vendor.guess(hardware, name)

        return Device(
            ip = host,
            vendor = if (vendor == Vendor.ONVIF) Vendor.ONVIF else vendor,
            name = name.orEmpty(),
            model = hardware.orEmpty(),
            httpPort = port,
            onvifXAddr = normalizedXAddr,
            ptzSupported = scopes.any { it.contains("/type/ptz", ignoreCase = true) },
            sources = setOf(DiscoveryProtocol.ONVIF_WS),
            extra = buildMap {
                put("EndPoint", endpoint.orEmpty())
                put("Scopes", scopes.joinToString(" "))
                location?.let { put("Location", it) }
                scopes.filter { it.contains("/Profile/") }.forEach { put("Profile", it.substringAfterLast('/')) }
            },
        )
    }
}
