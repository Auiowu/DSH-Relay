package com.dshrelay.core.data

import com.dshrelay.protocol.ClientFrame
import com.dshrelay.protocol.MessageAccepted
import com.dshrelay.protocol.PairResponse
import com.dshrelay.protocol.PatchField
import com.dshrelay.protocol.RelayJson
import com.dshrelay.protocol.SettingsPatch
import com.dshrelay.protocol.SettingsResponse
import com.dshrelay.protocol.SessionSettings as ProtocolSettings
import com.dshrelay.protocol.SnapshotResponse
import com.dshrelay.protocol.SubscribeFrame
import com.dshrelay.protocol.UnsubscribeFrame
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import javax.net.ssl.SSLHandshakeException
import java.security.cert.CertificateException

@OptIn(ExperimentalCoroutinesApi::class)
class RepositoryFlowTest {
    private val testToken = "dsr1_" + "A".repeat(43)

    private fun TestScope.newHarness(clients: FakeClients = FakeClients()): Harness =
        Harness(backgroundScope, { testScheduler.currentTime + 1000L }, clients)

    private suspend fun TestScope.connect(h: Harness) {
        val outcome = h.repo.pair(VALID_PAIR_URI, "Pixel")
        assertTrue("pair failed: " + outcome, outcome is PairOutcome.Success)
        runCurrent()
        h.engine.current.open()
        runCurrent()
    }

    private fun clientFrames(conn: FakeWsEngine.Conn): List<ClientFrame> =
        conn.sent.mapNotNull { runCatching { RelayJson.protocolJson.decodeFromString<ClientFrame>(it) }.getOrNull() }

    private fun eventFrame(json: String): String = "{\"type\":\"event\",\"sessionId\":\"ses_01\",\"event\":" + json + "}"

    @Test fun pairSuccessPersistsTokenAndConnectsPinnedWs() = runTest {
        val h = newHarness()
        val outcome = h.repo.pair(VALID_PAIR_URI, "  Pixel 9  ")
        val success = outcome as PairOutcome.Success
        val server = success.server
        assertEquals("示例工作站", server.name)
        assertEquals("127.0.0.1", server.host)
        assertEquals(48765, server.port)
        assertEquals("a".repeat(64), server.fingerprint)
        assertEquals(1, server.protocolVersion)
        assertEquals("0.1.0-dev", server.serverVersion)
        assertEquals("dev_01", server.deviceId)
        assertEquals("示例手机", server.deviceName)
        assertEquals(server, h.repo.server.value)
        assertEquals(server, h.store.server)

        // pairing request contents
        assertEquals(1, h.api.pairRequests.size)
        val req = h.api.pairRequests[0]
        assertEquals("AbCdEf0123456789._~-", req.code)
        assertEquals("Pixel 9", req.device.name)
        assertEquals("android", req.device.platform)
        assertEquals("0.1.0", req.device.appVersion)

        // token stored only in the vault; never in metadata/records
        assertEquals(testToken, h.vault.read())
        assertFalse(h.store.toString().contains(testToken))

        // refresh happened during pair()
        assertTrue(h.api.calls.containsAll(listOf("pair", "options", "workspaces", "sessions")))
        assertEquals(listOf("ses_01", "ses_02"), h.repo.sessions.value.map { it.id })
        assertEquals(listOf("ws_personal", "ws_work"), h.repo.workspaces.value.map { it.id })
        val options = h.repo.options.value
        assertTrue(options.modelsSupported)
        assertEquals(listOf("model-alpha", "model-beta"), options.models.map { it.id })
        assertEquals("用于演示的默认模型", options.models[0].description)
        assertEquals(listOf("low", "high"), options.models[0].reasoning.options.map { it.id })
        assertEquals("low", options.models[0].reasoning.defaultOptionId)
        assertFalse(options.models[1].reasoning.supported)
        assertEquals("model-alpha", options.defaultModelId)
        assertTrue(options.teamSupported)
        assertFalse(options.teamDefaultEnabled)
        assertFalse(options.teamParallelSupported)
        assertNull(options.teamParallelMin)
        assertNull(options.teamParallelMax)
        assertNull(options.teamParallelDefault)
        assertEquals(2, h.store.sessions.size)
        assertEquals(2, h.store.workspaces.size)

        // WebSocket connection: wss, protocol + bearer headers, hello first
        runCurrent()
        assertEquals(ConnectionState.Connecting("示例工作站"), h.repo.connection.value)
        assertEquals(1, h.engine.connections.size)
        val conn = h.engine.current
        assertEquals("wss://127.0.0.1:48765/v1/ws", conn.url)
        assertEquals("Bearer " + testToken, conn.headers["Authorization"])
        assertEquals("1", conn.headers["X-DSH-Relay-Protocol"])
        assertTrue(h.clients.apiForCalls.first() == Triple("127.0.0.1", 48765, "a".repeat(64)))

        conn.open()
        runCurrent()
        assertEquals(ConnectionState.Connected("示例工作站", "0.1.0-dev"), h.repo.connection.value)
        val hello = Json.parseToJsonElement(conn.sent.first()).jsonObject
        assertEquals("hello", hello["type"]!!.jsonPrimitive.content)
        assertEquals("1", hello["protocolVersion"].toString())
        assertEquals("示例手机", hello["client"]!!.jsonObject["name"]!!.jsonPrimitive.content)
        assertEquals("0.1.0", hello["client"]!!.jsonObject["version"]!!.jsonPrimitive.content)
        assertFalse(h.engine.current.sent.any { it.contains(testToken) })
        h.repo.close()
    }

    @Test fun pairValidationAndFailureMapping() = runTest {
        val h = newHarness()
        val badUri = h.repo.pair("not-a-pairing-uri", "Pixel") as PairOutcome.Failure
        assertEquals("invalid_request", badUri.code)
        assertTrue(h.api.pairRequests.isEmpty())
        assertNull(h.vault.read())
        assertNull(h.store.server)

        h.api.onPair = { throw SSLHandshakeException("handshake").apply { initCause(CertificateException("Certificate fingerprint mismatch")) } }
        val mismatch = h.repo.pair(VALID_PAIR_URI, "Pixel") as PairOutcome.Failure
        assertEquals("fingerprint_mismatch", mismatch.code)
        assertTrue(mismatch.message.contains("指纹"))
        assertNull(h.vault.read())
        assertNull(h.store.server)
        assertEquals(ConnectionState.Unpaired, h.repo.connection.value)

        h.api.onPair = { throw IOException("timeout") }
        assertEquals("network", (h.repo.pair(VALID_PAIR_URI, "Pixel") as PairOutcome.Failure).code)

        h.api.onPair = { throw RelayApiException("pairing_failed", "server detail", 403) }
        val failed = h.repo.pair(VALID_PAIR_URI, "Pixel") as PairOutcome.Failure
        assertEquals("pairing_failed", failed.code)
        assertEquals("配对失败，请重新生成配对码后再试。", failed.message)

        h.api.onPair = { throw RelayApiException("pairing_expired", "expired", 403) }
        assertEquals("pairing_failed", (h.repo.pair(VALID_PAIR_URI, "Pixel") as PairOutcome.Failure).code)

        h.api.onPair = { throw RelayApiException("rate_limited", "slow down", 429, 5) }
        assertEquals("rate_limited", (h.repo.pair(VALID_PAIR_URI, "Pixel") as PairOutcome.Failure).code)
        assertNull(h.vault.read())
        assertEquals(ConnectionState.Unpaired, h.repo.connection.value)
        assertEquals(0, h.engine.connections.size)
    }

    @Test fun pairRejectsBadProtocolOrTokenInResponse() = runTest {
        val h = newHarness()
        h.api.onPair = {
            PairResponse(
                token = testToken,
                device = sampleDeviceInfo(),
                server = sampleServerInfo().copy(protocolVersion = 2),
            )
        }
        val v = h.repo.pair(VALID_PAIR_URI, "Pixel") as PairOutcome.Failure
        assertEquals("version_unsupported", v.code)
        assertNull(h.vault.read())

        h.api.onPair = {
            PairResponse(token = "bad-token", device = sampleDeviceInfo(), server = sampleServerInfo())
        }
        val p = h.repo.pair(VALID_PAIR_URI, "Pixel") as PairOutcome.Failure
        assertEquals("protocol", p.code)
        assertNull(h.vault.read())
        assertNull(h.store.server)
    }

    @Test fun refreshFailureKeepsCacheAndReportsErrorWhenNotConnected() = runTest {
        val h = newHarness()
        val outcome = h.repo.pair(VALID_PAIR_URI, "Pixel")
        assertTrue(outcome is PairOutcome.Success)
        // WS not opened yet -> connection is Connecting.
        h.api.onOptions = { throw IOException("down") }
        h.repo.refresh()
        assertEquals(ConnectionState.Error("网络不可用", canRetry = true), h.repo.connection.value)
        assertEquals(listOf("ses_01", "ses_02"), h.repo.sessions.value.map { it.id })
        assertEquals(2, h.repo.workspaces.value.size)
        assertTrue(h.repo.options.value.modelsSupported)
        // WS later connects -> Connected despite the earlier refresh failure.
        runCurrent()
        h.engine.current.open()
        runCurrent()
        assertTrue(h.repo.connection.value is ConnectionState.Connected)
        h.repo.close()
    }

    @Test fun refreshPaginatesDedupesAndSortsSessions() = runTest {
        val h = newHarness()
        connect(h)
        h.api.onSessions = { _, cursor ->
            if (cursor == null) {
                com.dshrelay.protocol.SessionsPage(
                    items = listOf(
                        sampleSummary("ses_b", updatedAt = 300L, title = "B"),
                        sampleSummary("ses_a", updatedAt = 100L, title = "A"),
                    ),
                    nextCursor = "c1",
                )
            } else {
                com.dshrelay.protocol.SessionsPage(
                    items = listOf(
                        sampleSummary("ses_b", updatedAt = 300L, title = "B again"),
                        sampleSummary("ses_c", updatedAt = 300L, title = "C"),
                    ),
                    nextCursor = null,
                )
            }
        }
        h.repo.refresh()
        assertEquals(listOf(100 to null, 100 to "c1"), h.api.sessionRequests.takeLast(2))
        val sessions = h.repo.sessions.value
        assertEquals(listOf("ses_c", "ses_b", "ses_a"), sessions.map { it.id })
        assertEquals("B", sessions.first { it.id == "ses_b" }.title) // duplicate id not duplicated
        assertEquals(listOf("ses_c", "ses_b", "ses_a"), h.store.sessions.values.map { it.id })
        h.repo.close()
    }

    @Test fun restoreAndConnectReadsSavedPairingAndStartsRefreshAndWs() = runTest {
        val h = newHarness()
        assertFalse(h.repo.restoreAndConnect())
        assertEquals(ConnectionState.Unpaired, h.repo.connection.value)
        assertNull(h.repo.server.value)

        val saved = PairedServer(
            name = "示例工作站", host = "127.0.0.1", port = 48765, fingerprint = "a".repeat(64),
            protocolVersion = 1, serverVersion = "0.1.0-dev", deviceId = "dev_01", deviceName = "示例手机",
        )
        h.store.server = saved
        h.vault.store(testToken)
        h.store.sessions["ses_old"] = Session("ses_old", "缓存", null, null, SessionStatus.IDLE, 1, 2)
        assertTrue(h.repo.restoreAndConnect())
        assertEquals(saved, h.repo.server.value)
        assertEquals(ConnectionState.Connecting("示例工作站"), h.repo.connection.value)
        runCurrent()
        assertEquals(1, h.engine.connections.size)
        assertEquals("Bearer " + testToken, h.engine.current.headers["Authorization"])
        assertTrue(h.repo.sessions.value.any { it.id == "ses_01" }) // refresh replaced cache before/while
        h.engine.current.open()
        runCurrent()
        assertEquals(ConnectionState.Connected("示例工作站", "0.1.0-dev"), h.repo.connection.value)
        assertTrue(h.api.calls.contains("options"))
        h.repo.close()
    }

    @Test fun restoreWithoutTokenForgetsStalePairing() = runTest {
        val h = newHarness()
        h.store.server = PairedServer("示例工作站", "127.0.0.1", 48765, "a".repeat(64), 1, "0.1.0-dev", "dev_01", "示例手机")
        assertFalse(h.repo.restoreAndConnect())
        assertNull(h.store.server)
        assertEquals(ConnectionState.Unpaired, h.repo.connection.value)
        assertEquals(0, h.engine.connections.size)
        h.repo.close()
    }

    @Test fun observeSessionSnapshotsSubscribesMergesDeltasAndFinalOverrides() = runTest {
        val h = newHarness()
        connect(h)
        val details = mutableListOf<SessionDetail>()
        val job = backgroundScope.launch { h.repo.observeSession("ses_01").collect { details += it } }
        runCurrent()
        assertEquals(listOf("ses_01" to 100), h.api.snapshotRequests)
        val first = details.last()
        assertFalse(first.loading)
        assertTrue(first.connected)
        assertEquals(12L, first.latestSeq)
        assertEquals(2, first.items.size)
        assertEquals("model-alpha", first.settings.modelId)
        assertEquals("low", first.settings.reasoning)
        assertTrue(first.running)
        assertEquals("ses_01", first.session?.id)
        val initialSub = clientFrames(h.engine.current).filterIsInstance<SubscribeFrame>().last()
        assertEquals(SubscribeFrame("ses_01", 12L), initialSub)

        // Second collector shares the same session state/snapshot.
        val details2 = mutableListOf<SessionDetail>()
        val job2 = backgroundScope.launch { h.repo.observeSession("ses_01").collect { details2 += it } }
        runCurrent()
        assertEquals(1, h.api.snapshotRequests.size)
        assertEquals(first.items, details2.last().items)

        val conn = h.engine.current
        conn.serverSend("{\"type\":\"delta\",\"sessionId\":\"ses_01\",\"turnId\":\"turn_2\",\"messageId\":\"msg_a2\",\"delta\":\"你好\"}")
        runCurrent()
        advanceTimeBy(40); runCurrent()
        val stream = details.last().items.last() as TimelineItem.AssistantMessage
        assertTrue(stream.streaming)
        assertEquals("msg_a2", stream.id)
        assertEquals("你好", stream.content)
        assertEquals(12L, details.last().latestSeq) // deltas never advance seq

        // Another delta within the coalescing window accumulates into the same item.
        conn.serverSend("{\"type\":\"delta\",\"sessionId\":\"ses_01\",\"turnId\":\"turn_2\",\"messageId\":\"msg_a2\",\"delta\":\"，世界\"}")
        runCurrent()
        advanceTimeBy(40); runCurrent()
        assertEquals("你好，世界", (details.last().items.last() as TimelineItem.AssistantMessage).content)

        // Final persistent event replaces the streaming placeholder wholesale.
        conn.serverSend(eventFrame("{\"seq\":13,\"type\":\"message\",\"ts\":200,\"messageId\":\"msg_a2\",\"role\":\"assistant\",\"content\":\"最终回答\",\"status\":\"complete\",\"turnId\":\"turn_2\"}"))
        runCurrent()
        val finalItem = details.last().items.last() as TimelineItem.AssistantMessage
        assertFalse(finalItem.streaming)
        assertEquals("最终回答", finalItem.content)
        assertEquals(13L, details.last().latestSeq)
        assertEquals(3, details.last().items.size)

        // Late delta ignored after final.
        conn.serverSend("{\"type\":\"delta\",\"sessionId\":\"ses_01\",\"turnId\":\"turn_2\",\"messageId\":\"msg_a2\",\"delta\":\" late\"}")
        runCurrent(); advanceTimeBy(40); runCurrent()
        assertEquals("最终回答", (details.last().items.last() as TimelineItem.AssistantMessage).content)

        // Duplicate seq ignored; unknown type consumes seq; next known seq applies.
        conn.serverSend(eventFrame("{\"seq\":13,\"type\":\"message\",\"ts\":200,\"messageId\":\"msg_a2\",\"role\":\"assistant\",\"content\":\"最终回答\",\"status\":\"complete\"}"))
        runCurrent()
        assertEquals(13L, details.last().latestSeq)
        conn.serverSend(eventFrame("{\"seq\":14,\"type\":\"future_type\",\"ts\":201,\"payload\":{\"x\":1}}"))
        runCurrent()
        assertEquals(14L, details.last().latestSeq)
        assertEquals(3, details.last().items.size)
        conn.serverSend(eventFrame("{\"seq\":15,\"type\":\"message\",\"ts\":202,\"messageId\":\"msg_u3\",\"role\":\"user\",\"content\":\"下一条\",\"status\":\"complete\"}"))
        runCurrent()
        assertEquals(15L, details.last().latestSeq)
        assertEquals(4, details.last().items.size)
        assertEquals("msg_u3", details.last().items.last().id)
        assertTrue(h.store.events("ses_01")!!.any { it.seq == 14L && it.type == "future_type" })

        // Leaving the screen unsubscribes and clears streams; re-entering resubscribes from last seq.
        job.cancel(); job2.cancel(); runCurrent()
        assertTrue(clientFrames(h.engine.current).filterIsInstance<UnsubscribeFrame>().any { it.sessionId == "ses_01" })
        val snapshotsBefore = h.api.snapshotRequests.size
        val details3 = mutableListOf<SessionDetail>()
        val job3 = backgroundScope.launch { h.repo.observeSession("ses_01").collect { details3 += it } }
        runCurrent()
        assertEquals(snapshotsBefore, h.api.snapshotRequests.size)
        val resub = clientFrames(h.engine.current).filterIsInstance<SubscribeFrame>().last()
        assertEquals(SubscribeFrame("ses_01", 15L), resub)
        job3.cancel(); runCurrent()
        h.repo.close()
    }

    @Test fun gapAndResyncTriggerSnapshotThenResubscribeAndReconnectResubscribesAtLastSeq() = runTest {
        val h = newHarness()
        connect(h)
        val details = mutableListOf<SessionDetail>()
        val job = backgroundScope.launch { h.repo.observeSession("ses_01").collect { details += it } }
        runCurrent()
        assertEquals(1, h.api.snapshotRequests.size)
        val conn = h.engine.current

        // Gap: seq 15 arrives while expecting 13 -> no guess, snapshot resync.
        conn.serverSend(eventFrame("{\"seq\":15,\"type\":\"message\",\"ts\":500,\"messageId\":\"m_gap\",\"role\":\"assistant\",\"content\":\"gap\",\"status\":\"complete\"}"))
        runCurrent()
        assertEquals(2, h.api.snapshotRequests.size)
        assertEquals(12L, details.last().latestSeq)
        assertFalse(details.last().items.any { it.id == "m_gap" })
        assertEquals(SubscribeFrame("ses_01", 12L), clientFrames(conn).filterIsInstance<SubscribeFrame>().last())

        // Server requests resync: snapshot then subscribe at snapshot.latestSeq.
        conn.serverSend("{\"type\":\"resync_required\",\"sessionId\":\"ses_01\",\"reason\":\"slow_consumer\",\"afterSeq\":0,\"latestSeq\":12}")
        runCurrent()
        assertEquals(3, h.api.snapshotRequests.size)
        assertEquals(SubscribeFrame("ses_01", 12L), clientFrames(conn).filterIsInstance<SubscribeFrame>().last())

        // Reconnect: backoff, hello first, then subscribe from lastAppliedSeq.
        conn.serverClose(1001)
        runCurrent()
        assertEquals(ConnectionState.Reconnecting("示例工作站", 1), h.repo.connection.value)
        advanceTimeBy(1000); runCurrent()
        assertEquals(2, h.engine.connections.size)
        val conn2 = h.engine.current
        conn2.open()
        runCurrent()
        assertEquals(ConnectionState.Connected("示例工作站", "0.1.0-dev"), h.repo.connection.value)
        assertEquals("hello", Json.parseToJsonElement(conn2.sent.first()).jsonObject["type"]!!.jsonPrimitive.content)
        assertEquals(SubscribeFrame("ses_01", 12L), clientFrames(conn2).filterIsInstance<SubscribeFrame>().last())
        // Reconnect refresh was triggered after connection loss.
        assertTrue(h.api.sessionRequests.size >= 2)

        // A resync_required after reconnection still recovers.
        conn2.serverSend("{\"type\":\"resync_required\",\"sessionId\":\"ses_01\",\"reason\":\"backlog_exceeded\",\"afterSeq\":3,\"latestSeq\":12}")
        runCurrent()
        assertEquals(4, h.api.snapshotRequests.size)
        job.cancel(); runCurrent()
        h.repo.close()
    }

    @Test fun loadOlderPrependsDeduplicatedHistoryAndUpdatesHasMoreBefore() = runTest {
        val h = newHarness()
        connect(h)
        val details = mutableListOf<SessionDetail>()
        val job = backgroundScope.launch { h.repo.observeSession("ses_01").collect { details += it } }
        runCurrent()
        assertTrue(h.repo.loadOlder("ses_01") == false) // fake says no more before seq 8
        runCurrent()
        assertEquals(listOf(FakeRelayApi.EventsRequest("ses_01", 8L, null, 100)), h.api.eventsRequests)
        val d = details.last()
        assertEquals(listOf("msg_u0", "msg_a0", "msg_u1", "tool_1"), d.items.map { it.id })
        assertFalse(d.hasMoreBefore)
        assertEquals(12L, d.latestSeq)
        // hasMoreBefore is false now: no further request.
        assertFalse(h.repo.loadOlder("ses_01"))
        assertEquals(1, h.api.eventsRequests.size)

        // Separate case: server reports more history remains.
        val h2 = newHarness()
        connect(h2)
        val d2 = mutableListOf<SessionDetail>()
        val job2 = backgroundScope.launch { h2.repo.observeSession("ses_01").collect { d2 += it } }
        runCurrent()
        h2.api.onEvents = { sid, before, _, _ ->
            com.dshrelay.protocol.EventsPage(
                sessionId = sid,
                events = listOf(
                    messageEvent(6, 60, "msg_u0", role = "user", content = "旧消息"),
                    messageEvent(7, 70, "msg_a0", role = "assistant", content = "旧回复"),
                ),
                latestSeq = 12,
                hasMoreBefore = true,
            )
        }
        assertTrue(h2.repo.loadOlder("ses_01"))
        runCurrent()
        assertTrue(d2.last().hasMoreBefore)
        assertEquals(listOf("msg_u0", "msg_a0", "msg_u1", "tool_1"), d2.last().items.map { it.id })
        // Dedupe: loading the same already-stored events again does not duplicate timeline items.
        h2.api.onEvents = { sid, _, _, _ ->
            com.dshrelay.protocol.EventsPage(sessionId = sid, events = emptyList(), latestSeq = 12, hasMoreBefore = false)
        }
        assertFalse(h2.repo.loadOlder("ses_01"))
        runCurrent()
        assertEquals(listOf("msg_u0", "msg_a0", "msg_u1", "tool_1"), d2.last().items.map { it.id })
        assertFalse(d2.last().hasMoreBefore)
        job.cancel(); job2.cancel(); runCurrent()
        h.repo.close(); h2.repo.close()
    }

    @Test fun sendMessageOptimisticThenAcceptedThenPersistentEvent() = runTest {
        val h = newHarness()
        connect(h)
        val details = mutableListOf<SessionDetail>()
        val job = backgroundScope.launch { h.repo.observeSession("ses_01").collect { details += it } }
        runCurrent()
        val gate = CompletableDeferred<Unit>()
        h.api.onSend = { sid, req ->
            gate.await()
            MessageAccepted(true, sid, req.clientMessageId, "msg_u2", 13)
        }
        val deferred = async { h.repo.sendMessage("ses_01", "顺便确认 Node.js 版本要求。") }
        runCurrent()
        assertEquals(1, h.api.messageRequests.size)
        val req = h.api.messageRequests[0].second
        assertTrue(Regex("^[A-Za-z0-9._-]{8,64}$").matches(req.clientMessageId))
        assertEquals("顺便确认 Node.js 版本要求。", req.text)
        val pendingItem = details.last().items.last() as TimelineItem.UserMessage
        assertTrue(pendingItem.pending)
        assertEquals(req.clientMessageId, pendingItem.id)
        assertEquals("顺便确认 Node.js 版本要求。", pendingItem.content)
        assertEquals(3, details.last().items.size)

        gate.complete(Unit)
        runCurrent()
        val outcome = deferred.await() as SendOutcome.Success
        assertEquals(req.clientMessageId, outcome.clientMessageId)
        assertEquals("msg_u2", outcome.messageId)
        assertNull(details.last().error)

        // Persistent user event replaces the optimistic item.
        h.engine.current.serverSend(eventFrame("{\"seq\":13,\"type\":\"message\",\"ts\":900,\"messageId\":\"msg_u2\",\"role\":\"user\",\"content\":\"顺便确认 Node.js 版本要求。\",\"status\":\"complete\",\"clientMessageId\":\"" + req.clientMessageId + "\"}"))
        runCurrent()
        val final = details.last().items.last() as TimelineItem.UserMessage
        assertFalse(final.pending)
        assertEquals("msg_u2", final.id)
        assertEquals(3, details.last().items.size)
        // Duplicate WS event is ignored.
        h.engine.current.serverSend(eventFrame("{\"seq\":13,\"type\":\"message\",\"ts\":900,\"messageId\":\"msg_u2\",\"role\":\"user\",\"content\":\"顺便确认 Node.js 版本要求。\",\"status\":\"complete\",\"clientMessageId\":\"" + req.clientMessageId + "\"}"))
        runCurrent()
        assertEquals(3, details.last().items.size)
        job.cancel(); runCurrent()
        h.repo.close()
    }

    @Test fun sendFailureKeepsRetryableDraftAndRetryReusesClientMessageId() = runTest {
        val h = newHarness()
        connect(h)
        val details = mutableListOf<SessionDetail>()
        val job = backgroundScope.launch { h.repo.observeSession("ses_01").collect { details += it } }
        runCurrent()
        var firstId = ""
        h.api.onSend = { _, req ->
            firstId = req.clientMessageId
            throw IOException("timeout")
        }
        val failure = h.repo.sendMessage("ses_01", "重试消息") as SendOutcome.Failure
        assertEquals("offline", failure.code)
        runCurrent()
        assertNotNull(details.last().error)
        val pending = details.last().items.last() as TimelineItem.UserMessage
        assertTrue(pending.pending)
        assertEquals(firstId, pending.id)
        assertEquals(3, details.last().items.size)

        h.api.onSend = { sid, req -> MessageAccepted(true, sid, req.clientMessageId, "msg_u9", 14) }
        val ok = h.repo.sendMessage("ses_01", "重试消息") as SendOutcome.Success
        runCurrent()
        assertEquals(firstId, ok.clientMessageId)
        assertEquals("msg_u9", ok.messageId)
        assertEquals(2, h.api.messageRequests.size)
        assertEquals(firstId, h.api.messageRequests[1].second.clientMessageId)
        assertNull(details.last().error)
        assertEquals(3, details.last().items.size) // retry did not add a second optimistic bubble
        job.cancel(); runCurrent()
        h.repo.close()
    }

    @Test fun sendErrorMappingConflictUnauthorizedAndValidation() = runTest {
        val h = newHarness()
        val offline = h.repo.sendMessage("ses_01", "hi") as SendOutcome.Failure
        assertEquals("offline", offline.code)
        connect(h)
        assertEquals("invalid_request", (h.repo.sendMessage("ses_01", "   ") as SendOutcome.Failure).code)
        assertEquals("invalid_request", (h.repo.sendMessage("ses_01", "😀".repeat(16385)) as SendOutcome.Failure).code)
        assertTrue(h.api.messageRequests.isEmpty())

        val details = mutableListOf<SessionDetail>()
        val job = backgroundScope.launch { h.repo.observeSession("ses_01").collect { details += it } }
        runCurrent()
        h.api.onSend = { _, _ -> throw RelayApiException("conflict", "当前状态不接受新消息。", 409) }
        val conflict = h.repo.sendMessage("ses_01", "冲突消息") as SendOutcome.Failure
        assertEquals("conflict", conflict.code)
        assertEquals("当前状态不接受新消息。", conflict.message)
        runCurrent()
        assertTrue((details.last().items.last() as TimelineItem.UserMessage).pending)
        assertEquals("当前状态不接受新消息。", details.last().error)

        h.api.onSend = { _, _ -> throw RelayApiException("unauthorized", "登录凭据已失效，请重新配对。", 401) }
        val unauthorized = h.repo.sendMessage("ses_01", "再次发送") as SendOutcome.Failure
        assertEquals("unauthorized", unauthorized.code)
        runCurrent()
        assertEquals(ConnectionState.Unpaired, h.repo.connection.value)
        assertNull(h.vault.read())
        assertNull(h.store.server)
        assertTrue(h.store.clearAllCount >= 1)
        assertNull(h.repo.server.value)
        job.cancel(); runCurrent()
        h.repo.close()
    }

    @Test fun cancelAndSettingsSuccessfulAndUnsupported() = runTest {
        val h = newHarness()
        connect(h)
        val details = mutableListOf<SessionDetail>()
        val job = backgroundScope.launch { h.repo.observeSession("ses_01").collect { details += it } }
        runCurrent()
        assertTrue(h.repo.cancelTurn("ses_01") == ActionResult.Success)
        h.api.onCancel = { throw RelayApiException("conflict", "no", 409) }
        assertEquals("conflict", (h.repo.cancelTurn("ses_01") as ActionResult.Failure).code)
        h.api.onCancel = { throw IOException("x") }
        assertEquals("offline", (h.repo.cancelTurn("ses_01") as ActionResult.Failure).code)

        h.api.onPatch = { sid, _ -> SettingsResponse(sid, ProtocolSettings("model-beta", null, true, 4)) }
        assertTrue(h.repo.selectModel("ses_01", "model-beta", null) == ActionResult.Success)
        runCurrent()
        var patch: SettingsPatch = h.api.patchRequests.last().second
        assertEquals("model-beta", (patch.modelId as PatchField.Present).value)
        assertTrue(patch.reasoning is PatchField.Absent) // reasoning=null means "not specified"
        assertEquals(SessionSettings("model-beta", null, true, 4), details.last().settings)
        assertEquals(SessionSettings("model-beta", null, true, 4), h.store.settings["ses_01"])

        h.repo.selectModel("ses_01", "model-alpha", "high")
        runCurrent()
        patch = h.api.patchRequests.last().second
        assertEquals("model-alpha", (patch.modelId as PatchField.Present).value)
        assertEquals("high", (patch.reasoning as PatchField.Present).value)
        assertTrue(patch.teamEnabled is PatchField.Absent)

        h.api.onPatch = { sid, _ -> SettingsResponse(sid, ProtocolSettings("model-alpha", "high", true, 4)) }
        h.repo.selectReasoning("ses_01", "high")
        runCurrent()
        patch = h.api.patchRequests.last().second
        assertTrue(patch.modelId is PatchField.Absent)
        assertEquals("high", (patch.reasoning as PatchField.Present).value)
        h.repo.setTeamEnabled("ses_01", true)
        runCurrent()
        patch = h.api.patchRequests.last().second
        assertEquals(true, (patch.teamEnabled as PatchField.Present).value)
        assertEquals(SessionSettings("model-alpha", "high", true, 4), details.last().settings)
        h.repo.setTeamMaxParallel("ses_01", 4)
        runCurrent()
        patch = h.api.patchRequests.last().second
        assertEquals(4, (patch.teamMaxParallel as PatchField.Present).value)
        assertTrue(patch.modelId is PatchField.Absent)
        assertTrue(patch.reasoning is PatchField.Absent)

        // not_supported maps to Failure and refreshes options.
        val optionCallsBefore = h.api.calls.count { it == "options" }
        h.api.onPatch = { _, _ -> throw RelayApiException("not_supported", "服务器不支持该能力。", 409) }
        val unsupported = h.repo.setTeamEnabled("ses_01", true) as ActionResult.Failure
        assertEquals("not_supported", unsupported.code)
        assertEquals("服务器不支持该能力。", unsupported.message)
        runCurrent()
        assertEquals(optionCallsBefore + 1, h.api.calls.count { it == "options" })
        assertEquals(SessionSettings("model-alpha", "high", true, 4), details.last().settings)
        job.cancel(); runCurrent()
        h.repo.close()
    }

    @Test fun revokeAndForgetClearsEverythingEvenWhenUnpairFails() = runTest {
        val h = newHarness()
        connect(h)
        val details = mutableListOf<SessionDetail>()
        val job = backgroundScope.launch { h.repo.observeSession("ses_01").collect { details += it } }
        runCurrent()
        val conn = h.engine.current
        h.repo.revokeAndForget()
        assertEquals(1, h.api.unpairCalls)
        assertNull(h.vault.read())
        assertNull(h.store.server)
        assertTrue(h.store.clearAllCount >= 1)
        assertNull(h.repo.server.value)
        assertTrue(h.repo.sessions.value.isEmpty())
        assertTrue(h.repo.workspaces.value.isEmpty())
        assertEquals(RelayOptions(), h.repo.options.value)
        assertEquals(ConnectionState.Unpaired, h.repo.connection.value)
        assertTrue(conn.cancelled)
        job.cancel(); runCurrent()
        advanceTimeBy(100_000); runCurrent()
        assertEquals(1, h.engine.connections.size)
        h.repo.close()

        val h2 = newHarness()
        connect(h2)
        h2.api.onUnpair = { throw IOException("offline") }
        h2.repo.revokeAndForget()
        assertEquals(1, h2.api.unpairCalls)
        assertNull(h2.vault.read())
        assertNull(h2.store.server)
        assertEquals(ConnectionState.Unpaired, h2.repo.connection.value)
        h2.repo.close()
    }

    @Test fun wsRevocationClearsCredentialsWhileUpgradeRequiredKeepsThem() = runTest {
        val h = newHarness()
        connect(h)
        val details = mutableListOf<SessionDetail>()
        val job = backgroundScope.launch { h.repo.observeSession("ses_01").collect { details += it } }
        runCurrent()
        h.engine.current.serverClose(4403)
        runCurrent()
        assertEquals(ConnectionState.Unpaired, h.repo.connection.value)
        assertNull(h.vault.read())
        assertNull(h.store.server)
        assertTrue(h.store.clearAllCount >= 1)
        assertNull(h.repo.server.value)
        advanceTimeBy(100_000); runCurrent()
        assertEquals(1, h.engine.connections.size) // no reconnection after revocation
        job.cancel(); runCurrent()
        h.repo.close()

        val h2 = newHarness()
        connect(h2)
        h2.engine.current.serverClose(4426)
        runCurrent()
        val state = h2.repo.connection.value as ConnectionState.Error
        assertFalse(state.canRetry)
        assertTrue(state.message.contains("升级"))
        assertNotNull(h2.vault.read())
        assertNotNull(h2.store.server)
        assertNotNull(h2.repo.server.value)
        advanceTimeBy(100_000); runCurrent()
        assertEquals(1, h2.engine.connections.size)
        h2.repo.close()
    }

    @Test fun closeReleasesResourcesAndStopsReconnect() = runTest {
        val h = newHarness()
        connect(h)
        val job = backgroundScope.launch { h.repo.observeSession("ses_01").collect { } }
        runCurrent()
        h.repo.close()
        runCurrent()
        assertTrue(h.clients.closed)
        assertTrue(h.store.closed)
        advanceTimeBy(100_000); runCurrent()
        assertEquals(1, h.engine.connections.size)
        job.cancel()
    }

    @Test fun turnCancelledClearsStreamingPlaceholderInRepositoryFlow() = runTest {
        val h = newHarness()
        connect(h)
        val details = mutableListOf<SessionDetail>()
        val job = backgroundScope.launch { h.repo.observeSession("ses_01").collect { details += it } }
        runCurrent()
        val conn = h.engine.current
        conn.serverSend("{\"type\":\"delta\",\"sessionId\":\"ses_01\",\"turnId\":\"turn_cancel\",\"messageId\":\"msg_cancel\",\"delta\":\"半截回答\"}")
        runCurrent(); advanceTimeBy(40); runCurrent()
        assertTrue((details.last().items.last() as TimelineItem.AssistantMessage).streaming)

        // Server emits only the persistent terminal turn event (no assistant message) for cancel.
        conn.serverSend(eventFrame("{\"seq\":13,\"type\":\"turn\",\"ts\":200,\"turnId\":\"turn_cancel\",\"status\":\"cancelled\"}"))
        runCurrent()
        val afterCancel = details.last()
        assertEquals(13L, afterCancel.latestSeq)
        assertFalse(afterCancel.items.any { it.id == "msg_cancel" })
        assertFalse(afterCancel.items.any { it is TimelineItem.AssistantMessage && it.streaming })
        assertTrue(afterCancel.items.any { it.id == "msg_u1" })

        // Later idle summary keeps placeholder gone; a subsequent final assistant message appends.
        conn.serverSend(eventFrame("{\"seq\":14,\"type\":\"session\",\"ts\":210,\"status\":\"idle\"}"))
        runCurrent()
        assertFalse(details.last().items.any { it.id == "msg_cancel" })
        assertFalse(details.last().running)
        conn.serverSend(eventFrame("{\"seq\":15,\"type\":\"message\",\"ts\":220,\"messageId\":\"msg_cancel\",\"role\":\"assistant\",\"content\":\"最终落定\",\"status\":\"cancelled\",\"turnId\":\"turn_cancel\"}"))
        runCurrent()
        val final = details.last().items.last() as TimelineItem.AssistantMessage
        assertEquals("msg_cancel", final.id)
        assertEquals("最终落定", final.content)
        assertFalse(final.streaming)
        assertEquals(MessageStatus.CANCELLED, final.status)
        job.cancel(); runCurrent()
        h.repo.close()
    }
}
