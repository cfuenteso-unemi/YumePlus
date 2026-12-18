/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.network

import com.wireguard.crypto.KeyPair
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * r58 item 33: the user's WireGuard config is limited to Yumeiro (whatever app lists it names), a config the tunnel
 * can't use is refused with a readable reason, and what the screen shows never includes a key. Keys are made fresh
 * by the WireGuard library on each run (nothing secret is stored in the repository).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class R58WireGuardConfigTest {
    private val pkg = "dev.asfakul.yumeiro.debug"
    private val me = KeyPair()
    private val server = KeyPair()

    private fun conf(extraInterface: String = "", peer: String = "Endpoint = vpn.example.net:51820\nAllowedIPs = 0.0.0.0/0, ::/0") = """
        [Interface]
        PrivateKey = ${me.privateKey.toBase64()}
        Address = 10.66.66.2/32
        DNS = 1.1.1.1
        $extraInterface

        [Peer]
        PublicKey = ${server.publicKey.toBase64()}
        $peer
    """.trimIndent()

    @Test fun onlyYumeiroGoesThroughTheTunnel() {
        val plain = WgConfig.parse(conf(), pkg)
        assertEquals(setOf(pkg), plain.`interface`.includedApplications)
        assertTrue(plain.`interface`.excludedApplications.isEmpty())
        // A file made for the WireGuard app may name other apps; Yumeiro never routes them.
        val other = WgConfig.parse(conf("IncludedApplications = com.android.chrome, org.telegram.messenger"), pkg)
        assertEquals(setOf(pkg), other.`interface`.includedApplications)
        val excl = WgConfig.parse(conf("ExcludedApplications = com.android.chrome"), pkg)
        assertEquals(setOf(pkg), excl.`interface`.includedApplications)
        assertTrue(excl.`interface`.excludedApplications.isEmpty())
        // Keys, addresses and DNS are kept as written.
        assertEquals(me.publicKey, plain.`interface`.keyPair.publicKey)
        assertEquals("10.66.66.2/32", plain.`interface`.addresses.single().toString())
        assertEquals(1, plain.`interface`.dnsServers.size)
        assertEquals(server.publicKey, plain.peers.single().publicKey)
    }

    @Test fun unusableConfigsAreRefusedWithAReason() {
        val noPeer = runCatching { WgConfig.parse(conf().substringBefore("[Peer]"), pkg) }.exceptionOrNull()
        assertTrue("no peer: $noPeer", noPeer is IllegalArgumentException && "Peer" in noPeer.message.orEmpty())
        val noEndpoint = runCatching { WgConfig.parse(conf(peer = "AllowedIPs = 0.0.0.0/0"), pkg) }.exceptionOrNull()
        assertTrue("no endpoint: $noEndpoint", noEndpoint is IllegalArgumentException && "Endpoint" in noEndpoint.message.orEmpty())
        val badKey = runCatching { WgConfig.parse(conf().replace(me.privateKey.toBase64(), "not-a-key"), pkg) }.exceptionOrNull()
        assertTrue("bad key: $badKey", badKey is IllegalArgumentException && "private key" in badKey.message.orEmpty())
        val junk = runCatching { WgConfig.parse("hello", pkg) }.exceptionOrNull()
        assertTrue("junk: $junk", junk is IllegalArgumentException)
    }

    @Test fun theSummaryNeverShowsAKey() {
        val full = WgConfig.summary(WgConfig.parse(conf(), pkg))
        assertEquals("vpn.example.net:51820", full.endpoint)
        assertEquals("10.66.66.2/32", full.addresses)
        assertTrue(full.fullRoute)
        val split = WgConfig.summary(WgConfig.parse(conf(peer = "Endpoint = 203.0.113.7:51820\nAllowedIPs = 10.66.66.0/24"), pkg))
        assertFalse(split.fullRoute)
        val shown = "$full $split"
        for (k in listOf(me.privateKey, me.publicKey, server.publicKey)) assertFalse(k.toBase64() in shown)
    }

    @Test fun modernTlsIsOffByDefaultFromAndroid10() = assertFalse(ModernTls.defaultOn())

    @Test @Config(sdk = [28]) fun modernTlsIsOnByDefaultOnAndroid9AndOlder() = assertTrue(ModernTls.defaultOn())
}
