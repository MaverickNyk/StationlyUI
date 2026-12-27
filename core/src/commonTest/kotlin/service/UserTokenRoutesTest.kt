package com.stationly.core.service

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.get
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The signed-in user's token goes to the routes that demand it, and to no other. */
class UserTokenRoutesTest {

    private val seen = mutableListOf<HttpRequestData>()

    private val client = HttpClient(MockEngine { request ->
        seen += request
        respond(
            """{"ok":true,"recorded":true}""",
            headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
        )
    }) {
        install(ContentNegotiation) { json(NetworkModule.json) }
        install(StationlyAuth.plugin(apiKey = { "key" }, identity = { "android;2.0;6" }, userToken = { "TOKEN" }))
    }

    @Test
    fun `a Play purchase is sent with the users token`() = runTest {
        val outcome = SduiApiServiceImpl(client).verifyPlayPurchase("uk.co.stationly.support.t4", "purchase")

        assertEquals(PlayVerifyOutcome.Credited(true), outcome)
        assertEquals("Bearer TOKEN", seen.single().headers[HttpHeaders.Authorization])
        assertEquals("key", seen.single().headers["X-Stationly-Key"])
    }

    @Test
    fun `an App Store purchase is sent with the users token, and no uid in the body`() = runTest {
        val outcome = SduiApiServiceImpl(client).verifyApplePurchase("jws.payload.sig")

        assertEquals(AppleVerifyOutcome.Credited(true), outcome)
        assertEquals("Bearer TOKEN", seen.single().headers[HttpHeaders.Authorization])
        assertTrue(seen.single().url.encodedPath.endsWith("/support-money/verify-iap"), seen.single().url.encodedPath)
        val body = (seen.single().body as io.ktor.http.content.TextContent).text
        val json = kotlinx.serialization.json.Json.parseToJsonElement(body) as kotlinx.serialization.json.JsonObject
        assertEquals(setOf("signedPayload"), json.keys, "the account is the token's; no uid is sent")
        assertEquals("\"jws.payload.sig\"", json["signedPayload"].toString())
    }

    @Test
    fun `user routes still carry it`() = runTest {
        client.get("https://example.test/api/v1/user/sync/profile?uid=u")
        assertEquals("Bearer TOKEN", seen.single().headers[HttpHeaders.Authorization])
    }

    @Test
    fun `public routes never do`() = runTest {
        for (path in listOf("lines/status", "stations/search", "lines/mode/tube", "auth/forgot-password", "support-money/web", "sdui/app/home-announcement")) {
            client.get("https://example.test/api/v1/$path")
        }
        seen.forEach { assertNull(it.headers[HttpHeaders.Authorization], it.url.encodedPath) }
    }

    @Test
    fun `the three routes that work out the callers own flags carry it when signed in`() = runTest {
        // Backend optionalUid (2026-12-25): a feature can be on for some accounts first.
        for (path in listOf("sdui/app/home-config", "modes", "sdui/app/about")) {
            client.get("https://example.test/api/v1/$path")
        }
        assertEquals(3, seen.size)
        seen.forEach { assertEquals("Bearer TOKEN", it.headers[HttpHeaders.Authorization], it.url.encodedPath) }
    }

    @Test
    fun `signed out, they go without one`() = runTest {
        val anon = HttpClient(MockEngine { request ->
            seen += request
            respond("{}", headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()))
        }) {
            install(StationlyAuth.plugin(apiKey = { "key" }, identity = { "android;2.0;6" }, userToken = { null }))
        }
        anon.get("https://example.test/api/v1/sdui/app/home-config")
        anon.get("https://example.test/api/v1/modes")
        seen.forEach { assertNull(it.headers[HttpHeaders.Authorization], it.url.encodedPath) }
    }
}
