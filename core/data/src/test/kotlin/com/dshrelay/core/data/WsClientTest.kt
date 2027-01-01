package com.dshrelay.core.data

import com.dshrelay.protocol.HelloFrame
import com.dshrelay.protocol.ClientFrame
import com.dshrelay.protocol.PingFrame
import com.dshrelay.protocol.ProtocolConstants
import com.dshrelay.protocol.RelayJson
import com.dshrelay.protocol.ServerFrame
import com.dshrelay.protocol.SubscribeFrame
import com.dshrelay.protocol.WsCloseDisposition
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class WsClientTest {
    private class RecordingListener : WsClientListener {
        var connectedCount = 0
        val frames = mutableListOf<ServerFrame>()
        val reconnects = mutableListOf<Pair<Int, Long>>()
        val revoked = mutableListOf<String>()
        val upgrades = mutableListOf<String>()
        var refreshCount = 0
        override suspend fun onConnected() { connectedCount++ }
        override suspend fun onFrame(frame: ServerFrame) { frames += frame }
        override suspend fun onReconnecting(attempt: Int, delayMs: Long) { reconnects += attempt to delayMs }
        override suspend fun onCredentialsRevoked(reason: String) { revoked += reason }
        override suspend fun onUpgradeRequired(message: String) { upgrades += message }
        override suspend fun onRefreshNeeded() { refreshCount++ }
    }

    private fun TestScope.newClient(
        engine: FakeWsEngine,
        listener: RecordingListener = RecordingListener(),
        ping: Long = 200,
        pong: Long = 150,
        base: Long = 100,
        max: Long = 400,
    ): Pair<RelayWsClient, RecordingListener> {
        val config = WsConfig(
            url = "wss://127.0.0.1:48765/v1/ws",
            headers = mapOf(
                ProtocolConstants.HEADER_AUTHORIZATION to "Bearer tok",
                ProtocolConstants.HEADER_PROTOCOL to "1",
            ),
            pingIntervalMs = ping,
            pongTimeoutMs = pong,
            backoff = BackoffPolicy(baseMs = base, maxMs = max, jitter = { 0.0 }),
            nowMs = { testScheduler.currentTime },
        )
        return RelayWsClient(backgroundScope, engine, config, listener) to listener
    }

    @Test fun helloIsFirstFrameAndCarriesClientInfoAndProtocolVersion() = runTest {
        val engine = FakeWsEngine()
        val (client, listener) = newClient(engine)
        assertFalse(client.send(SubscribeFrame("ses_01", 1))) // not connected yet
        client.start()
        runCurrent()
        assertEquals(1, engine.connections.size)
        val conn = engine.current
        assertEquals("wss://127.0.0.1:48765/v1/ws", conn.url)
        assertEquals("Bearer tok", conn.headers["Authorization"])
        assertEquals("1", conn.headers["X-DSH-Relay-Protocol"])
        conn.open()
        runCurrent()
        assertEquals(1, listener.connectedCount)
        assertTrue(conn.sent.isNotEmpty())
        val hello = Json.parseToJsonElement(conn.sent.first()).jsonObject
        assertEquals("hello", hello["type"]!!.jsonPrimitive.content)
        assertEquals("1", hello["protocolVersion"].toString())
        assertTrue(hello.containsKey("client"))
        assertTrue(RelayJson.protocolJson.decodeFromString<HelloFrame>(conn.sent.first()).protocolVersion == 1)

        assertTrue(client.send(SubscribeFrame("ses_01", 12)))
        val sub = conn.sent.last()
        assertEquals("subscribe", Json.parseToJsonElement(sub).jsonObject["type"]!!.jsonPrimitive.content)
        assertEquals(12L, RelayJson.protocolJson.decodeFromString<SubscribeFrame>(sub).afterSeq)
        client.stop()
    }

    @Test fun dispatchesKnownServerFramesAndIgnoresUnknownAndMalformed() = runTest {
        val engine = FakeWsEngine()
        val (client, listener) = newClient(engine)
        client.start(); runCurrent(); engine.current.open(); runCurrent()
        val conn = engine.current
        conn.serverSend("{\"type\":\"subscribed\",\"sessionId\":\"ses_01\",\"afterSeq\":12,\"latestSeq\":12}")
        conn.serverSend("{\"type\":\"event\",\"sessionId\":\"ses_01\",\"event\":{\"seq\":13,\"type\":\"message\",\"ts\":100,\"messageId\":\"m\",\"role\":\"user\",\"content\":\"hi\",\"status\":\"complete\"}}")
        conn.serverSend("{\"type\":\"delta\",\"sessionId\":\"ses_01\",\"turnId\":\"t\",\"messageId\":\"m2\",\"delta\":\"x\"}")
        conn.serverSend("{\"type\":\"resync_required\",\"sessionId\":\"ses_01\",\"reason\":\"slow_consumer\",\"afterSeq\":3,\"latestSeq\":9}")
        conn.serverSend("{\"type\":\"error\",\"error\":{\"code\":\"not_found\",\"message\":\"gone\"},\"sessionId\":\"ses_x\",\"requestType\":\"subscribe\"}")
        conn.serverSend("{\"type\":\"future_frame\",\"foo\":1}")
        conn.serverSend("not json at all")
        conn.serverSend("{\"type\":\"pong\",\"id\":\"unrelated\",\"serverTime\":1}")
        runCurrent()
        assertEquals(listOf("subscribed", "event", "delta", "resync_required", "error"), listener.frames.map { it.type })
        assertEquals(13L, listener.frames[1].event?.seq)
        assertEquals("m2", listener.frames[2].messageId)
        assertEquals("slow_consumer", listener.frames[3].reason)
        assertEquals("not_found", listener.frames[4].error?.code)
        client.stop()
    }

    @Test fun heartbeatSendsPingAndPongClearsTimeout() = runTest {
        val engine = FakeWsEngine()
        val (client, listener) = newClient(engine)
        client.start(); runCurrent(); val conn = engine.current; conn.open(); runCurrent()
        assertEquals(1, conn.sent.size) // only hello
        advanceTimeBy(201); runCurrent()
        val pings = conn.sent.map { RelayJson.protocolJson.decodeFromString<ClientFrame>(it) }.filterIsInstance<PingFrame>()
        assertEquals(1, pings.size)
        assertTrue(pings[0].id!!.isNotEmpty())
        conn.serverSend("{\"type\":\"pong\",\"id\":\"" + pings[0].id + "\",\"serverTime\":123}")
        runCurrent()
        advanceTimeBy(100); runCurrent()
        assertEquals(1, engine.connections.size)
        assertTrue(listener.reconnects.isEmpty())
        assertFalse(conn.cancelled)
        client.stop()
    }

    @Test fun missingPongWithinTimeoutClosesAndReconnectsWithBackoff() = runTest {
        val engine = FakeWsEngine()
        val (client, listener) = newClient(engine)
        client.start(); runCurrent(); val conn = engine.current; conn.open(); runCurrent()
        advanceTimeBy(201); runCurrent() // ping sent at t=200, timeout at t=350
        assertTrue(conn.sent.any { it.contains("\"type\":\"ping\"") })
        advanceTimeBy(200); runCurrent() // t=401 > 350
        assertTrue(conn.cancelled)
        assertEquals(listOf(1 to 100L), listener.reconnects)
        assertEquals(1, engine.connections.size)
        advanceTimeBy(100); runCurrent()
        assertEquals(2, engine.connections.size)
        val conn2 = engine.current
        conn2.open(); runCurrent()
        assertEquals(2, listener.connectedCount)
        assertEquals("hello", Json.parseToJsonElement(conn2.sent.first()).jsonObject["type"]!!.jsonPrimitive.content)
        client.stop()
    }

    @Test fun closeCodesMapToReconnectRevokeOrUpgrade() = runTest {
        val reconnectCodes = listOf(1000, 1001, 1008, 1009, 1011, 4408, 4429)
        for (code in reconnectCodes) {
            val engine = FakeWsEngine()
            val (client, listener) = newClient(engine)
            client.start(); runCurrent(); engine.current.open(); runCurrent()
            engine.current.serverClose(code, "reason")
            runCurrent()
            assertEquals("code " + code, 1, listener.reconnects.size)
            assertEquals("code " + code, 1, listener.reconnects[0].first)
            advanceTimeBy(100); runCurrent()
            assertEquals("code " + code, 2, engine.connections.size)
            client.stop()
        }
        for (code in listOf(4401, 4403)) {
            val engine = FakeWsEngine()
            val (client, listener) = newClient(engine)
            client.start(); runCurrent(); engine.current.open(); runCurrent()
            engine.current.serverClose(code)
            runCurrent()
            assertEquals("code " + code, 1, listener.revoked.size)
            assertTrue(listener.reconnects.isEmpty())
            advanceTimeBy(10_000); runCurrent()
            assertEquals("code " + code, 1, engine.connections.size)
            client.stop()
        }
        run {
            val engine = FakeWsEngine()
            val (client, listener) = newClient(engine)
            client.start(); runCurrent(); engine.current.open(); runCurrent()
            engine.current.serverClose(4426)
            runCurrent()
            assertEquals(1, listener.upgrades.size)
            assertTrue(listener.reconnects.isEmpty())
            advanceTimeBy(10_000); runCurrent()
            assertEquals(1, engine.connections.size)
            client.stop()
        }
        run {
            val engine = FakeWsEngine()
            val (client, listener) = newClient(engine)
            client.start(); runCurrent(); engine.current.open(); runCurrent()
            engine.current.serverClose(4404)
            runCurrent()
            assertEquals(1, listener.refreshCount)
            assertEquals(1, listener.reconnects.size)
            advanceTimeBy(100); runCurrent()
            assertEquals(2, engine.connections.size)
            client.stop()
        }
    }

    @Test fun httpUpgradeFailuresMapToRevokeUpgradeRefreshOrRetry() = runTest {
        scenario(401, IOException("unauthorized"), true, false, false, false)
        scenario(426, IOException("version"), false, true, false, false)
        scenario(404, IOException("not found"), false, false, true, true)
        scenario(500, IOException("server"), false, false, false, true)
        scenario(null, IOException("network"), false, false, false, true)
    }

    private suspend fun TestScope.scenario(
        httpStatus: Int?,
        error: Throwable,
        expectRevoked: Boolean,
        expectUpgrade: Boolean,
        expectRefresh: Boolean,
        expectReconnect: Boolean,
    ) {
        val engine = FakeWsEngine()
        val (client, listener) = newClient(engine)
        client.start(); runCurrent()
        engine.current.serverFail(error, httpStatus)
        runCurrent()
        assertEquals(expectRevoked, listener.revoked.size == 1)
        assertEquals(expectUpgrade, listener.upgrades.size == 1)
        assertEquals(expectRefresh, listener.refreshCount == 1)
        assertEquals(expectReconnect, listener.reconnects.size == 1)
        advanceTimeBy(100); runCurrent()
        assertEquals(if (expectReconnect) 2 else 1, engine.connections.size)
        client.stop()
    }

    @Test fun backoffGrowsExponentiallyAndCaps() = runTest {
        val engine = FakeWsEngine()
        val (client, listener) = newClient(engine, base = 100, max = 400)
        client.start(); runCurrent()
        for (i in 0 until 4) {
            engine.current.serverFail() // handshake failure: attempt increments
            runCurrent()
            val delay = if (i == 0) 100L else minOf(400L, 100L shl i)
            advanceTimeBy(delay); runCurrent()
        }
        assertEquals(listOf(1 to 100L, 2 to 200L, 3 to 400L, 4 to 400L), listener.reconnects)
        assertEquals(5, engine.connections.size)
        client.stop()
    }

    @Test fun stopPreventsReconnectAndSend() = runTest {
        val engine = FakeWsEngine()
        val (client, listener) = newClient(engine)
        client.start(); runCurrent(); engine.current.open(); runCurrent()
        client.stop()
        advanceTimeBy(100_000); runCurrent()
        assertEquals(1, engine.connections.size)
        assertTrue(listener.reconnects.isEmpty())
        assertFalse(client.send(SubscribeFrame("s", 0)))
    }

    @Test fun backoffPolicyBoundsAndCap() {
        val noJitter = BackoffPolicy(baseMs = 1000, maxMs = 30_000, jitter = { 0.0 })
        assertEquals(1000L, noJitter.delayFor(1))
        assertEquals(2000L, noJitter.delayFor(2))
        assertEquals(4000L, noJitter.delayFor(3))
        assertEquals(8000L, noJitter.delayFor(4))
        assertEquals(16000L, noJitter.delayFor(5))
        assertEquals(30000L, noJitter.delayFor(6))
        assertEquals(30000L, noJitter.delayFor(30))
        assertEquals(1000L, noJitter.delayFor(0))
        val maxJitter = BackoffPolicy(baseMs = 1000, maxMs = 30_000, jitter = { 1.0 })
        assertEquals(1250L, maxJitter.delayFor(1))
        assertEquals(30000L, maxJitter.delayFor(6))
        assertEquals(30000L, maxJitter.delayFor(12))
        val random = BackoffPolicy(baseMs = 1000, maxMs = 30_000)
        for (attempt in 1..10) {
            val base = minOf(30_000L, 1000L shl (attempt - 1))
            val delay = random.delayFor(attempt)
            assertTrue(delay in base..minOf(30_000L, (base * 1.25).toLong()))
        }
    }

    @Test fun closeCodeDispositionMatchesProtocol() {
        assertEquals(WsCloseDisposition.CLEAR_CREDENTIALS, com.dshrelay.protocol.wsCloseDisposition(4401))
        assertEquals(WsCloseDisposition.CLEAR_CREDENTIALS, com.dshrelay.protocol.wsCloseDisposition(4403))
        assertEquals(WsCloseDisposition.UPGRADE_REQUIRED, com.dshrelay.protocol.wsCloseDisposition(4426))
        assertEquals(WsCloseDisposition.REFRESH_AND_RECONNECT, com.dshrelay.protocol.wsCloseDisposition(4404))
        listOf(1000, 1001, 1008, 1009, 1011, 4408, 4429, 9999).forEach {
            assertEquals(WsCloseDisposition.RECONNECT, com.dshrelay.protocol.wsCloseDisposition(it))
        }
    }
}
