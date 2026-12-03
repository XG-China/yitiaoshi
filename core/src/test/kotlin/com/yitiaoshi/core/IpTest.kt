package com.yitiaoshi.core

import com.yitiaoshi.core.util.Ip
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class IpTest {

    @Test
    fun validAddresses() {
        assertTrue(Ip.isValid("192.168.1.64"))
        assertTrue(Ip.isValid("0.0.0.0"))
        assertTrue(Ip.isValid("255.255.255.255"))
    }

    @Test
    fun invalidAddresses() {
        assertFalse(Ip.isValid("192.168.1"))
        assertFalse(Ip.isValid("192.168.1.256"))
        assertFalse(Ip.isValid("192.168.1.a"))
        assertFalse(Ip.isValid(""))
    }

    @Test
    fun netmaskToPrefix() {
        assertEquals(24, Ip.prefixLength("255.255.255.0"))
        assertEquals(16, Ip.prefixLength("255.255.0.0"))
        assertEquals(32, Ip.prefixLength("255.255.255.255"))
        assertEquals(null, Ip.prefixLength("255.0.255.0"))
    }

    @Test
    fun prefixToNetmask() {
        assertEquals("255.255.255.0", Ip.netmask(24))
        assertEquals("255.255.0.0", Ip.netmask(16))
        assertEquals("255.255.255.252", Ip.netmask(30))
    }

    @Test
    fun sameSubnet() {
        assertTrue(Ip.sameSubnet("192.168.1.64", "192.168.1.1", "255.255.255.0"))
        assertFalse(Ip.sameSubnet("192.168.2.64", "192.168.1.1", "255.255.255.0"))
    }
}
