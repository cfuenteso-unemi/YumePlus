/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r74

import dev.asfakul.yumeiro.netrules.AddressRules
import dev.asfakul.yumeiro.network.PublicOnly
import dev.asfakul.yumeiro.network.SmartDns
import org.junit.Assert.assertEquals
import org.junit.Test
import java.net.InetAddress

/** 22-Dec item 74: the address rules moved to :core-network give the answers the app gave before the move. */
class R74CoreNetworkTest {
    private fun ip(s: String) = InetAddress.getByName(s)

    private val own = listOf(
        "0.0.0.0", "127.0.0.1", "10.1.2.3", "192.168.1.1", "172.16.0.1", "172.31.255.255", "100.64.0.1", "100.127.1.1",
        "169.254.10.10", "::1", "::", "fe80::1", "fc00::1", "fd12:3456::1",
    )
    private val public = listOf("8.8.8.8", "1.1.1.1", "172.15.0.1", "172.32.0.1", "100.63.0.1", "100.128.0.1", "192.169.0.1", "2606:4700::1111")

    @Test fun bogonsAreTheUsersOwnNetwork() {
        own.forEach { assertEquals(it, true, AddressRules.isBogon(ip(it))) }
        public.forEach { assertEquals(it, false, AddressRules.isBogon(ip(it))) }
    }

    @Test fun multicastIsPrivateButNotBogon() {
        assertEquals(false, AddressRules.isBogon(ip("224.0.0.1")))
        assertEquals(true, AddressRules.isPrivate(ip("224.0.0.1")))
        assertEquals(true, AddressRules.isPrivate(ip("ff02::1")))
    }

    @Test fun appDelegatesGiveTheSameAnswers() {
        (own + public + listOf("224.0.0.1", "ff02::1")).map(::ip).forEach { a ->
            assertEquals("$a", AddressRules.isBogon(a), SmartDns.isBogon(a))
            assertEquals("$a", AddressRules.isPrivate(a), PublicOnly.isPrivate(a))
        }
    }

    @Test fun lanNames() {
        listOf("nas", "localhost", "tv.local", "router.lan", "box.home", "srv.internal", "pc.localdomain", "a.home.arpa", "x.localhost")
            .forEach { assertEquals(it, true, AddressRules.isLocalName(it)) }
        listOf("example.com", "local.example.com", "lan.io").forEach {
            assertEquals(it, false, AddressRules.isLocalName(it))
            assertEquals(it, AddressRules.isLocalName(it), SmartDns.isLocalName(it))
        }
    }
}
