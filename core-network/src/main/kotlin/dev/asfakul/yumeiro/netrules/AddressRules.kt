/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.netrules

import java.net.InetAddress

/**
 * 22-Dec item 74 (:core-network, first part): which addresses and host names are the user's own network.
 * Moved unchanged from `SmartDns.isBogon` / `isLocalName` and `PublicOnly.isPrivate` in :app, which now delegate here.
 * Pure JVM: no Android, no OkHttp, no app code.
 */
object AddressRules {
    /** Loopback, unspecified, private (10/8, 172.16/12, 192.168/16), CGNAT 100.64/10, link-local, unique-local IPv6. */
    fun isBogon(a: InetAddress): Boolean = when (a.address.size) {
        16 -> isOwnV6(a)
        4 -> isOwnV4(a.address)
        else -> false
    }

    private fun isOwnV6(a: InetAddress): Boolean =
        a.isAnyLocalAddress || a.isLoopbackAddress || a.isLinkLocalAddress || a.isSiteLocalAddress || (a.address[0].toInt() and 0xFE) == 0xFC

    private fun isOwnV4(b: ByteArray): Boolean {
        val o0 = b[0].toInt() and 0xFF
        val o1 = b[1].toInt() and 0xFF
        return o0 == 0 || o0 == 127 || o0 == 10 || (o0 == 192 && o1 == 168) || inRange(o0, o1)
    }

    /** 172.16/12, CGNAT 100.64/10, link-local 169.254/16. */
    private fun inRange(o0: Int, o1: Int): Boolean =
        (o0 == 172 && o1 in 16..31) || (o0 == 100 && o1 in 64..127) || (o0 == 169 && o1 == 254)

    /** A bogon or multicast: script requests must never reach it (SRC-2). */
    fun isPrivate(a: InetAddress): Boolean = a.isMulticastAddress || isBogon(a)

    /** LAN names (media servers, routers) legitimately resolve to private addresses. */
    fun isLocalName(host: String): Boolean =
        '.' !in host || host == "localhost" || LOCAL_SUFFIXES.any { host.endsWith(it) }

    private val LOCAL_SUFFIXES = listOf(".local", ".lan", ".home", ".internal", ".localdomain", ".home.arpa", ".localhost")
}
