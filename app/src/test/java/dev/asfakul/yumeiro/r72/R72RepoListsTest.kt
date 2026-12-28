/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r72

import dev.asfakul.yumeiro.online.ExtensionSources
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * r72 item 41: a CloudStream repository is read like CloudStream reads it: every plugin list it names. Aggregate
 * repositories name many lists; Yumeiro used to read only the first 8, so the rest of their extensions were missing.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class R72RepoListsTest {
    private lateinit var server: MockWebServer
    private val lists = 14

    @Before fun up() {
        dev.asfakul.yumeiro.network.PublicOnly.allowLoopbackForTests = true
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.url.encodedPath
                val body = when {
                    path == "/repo.json" -> """{"name":"Many","manifestVersion":1,"pluginLists":[${(1..lists).joinToString { "\"${server.url("/list$it.json")}\"" }}]}"""
                    path.startsWith("/list") -> {
                        val n = path.removePrefix("/list").removeSuffix(".json")
                        """[{"internalName":"Prov$n","name":"Prov $n","url":"Prov$n.cs3","version":1,"apiVersion":1,"status":1}]"""
                    }
                    else -> return MockResponse.Builder().code(404).build()
                }
                return MockResponse.Builder().code(200).addHeader("Content-Type", "application/json").body(body).build()
            }
        }
        server.start()
    }

    @After fun down() {
        server.close()
        dev.asfakul.yumeiro.network.PublicOnly.allowLoopbackForTests = false
    }

    @Test fun everyPluginListOfARepositoryIsRead() = runBlocking {
        val (repo, items) = ExtensionSources.repoPlugins(server.url("/repo.json").toString(), force = true)
        assertEquals(lists, repo.pluginLists.size)
        assertEquals((1..lists).map { "Prov$it" }.toSet(), items.map { it.internalName }.toSet())
        // Relative plugin links are resolved against their own list.
        assertEquals(server.url("/Prov3.cs3").toString(), items.first { it.internalName == "Prov3" }.url)
    }
}
