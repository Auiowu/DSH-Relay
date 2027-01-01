package com.dshrelay.protocol

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Contract tests against the vendored protocol fixtures (c773a9fe). */
class ProtocolFixturesTest {
    private val json = RelayJson.protocolJson

    private fun resource(name: String): String =
        javaClass.classLoader!!.getResource("protocol-fixtures/v1/$name")!!.readText()

    private fun assertFixture(name: String, block: (String) -> Unit) = block(resource(name))

    @Test fun info() = assertFixture("info.json") {
        val info = json.decodeFromString<ServerInfo>(it)
        assertEquals("示例工作站", info.name)
        assertEquals(1, info.protocolVersion)
        assertEquals("0.1.0-dev", info.serverVersion)
        assertTrue(info.pairingEnabled)
        assertTrue(info.capabilities.models)
        assertTrue(info.capabilities.reasoning)
        assertTrue(info.capabilities.team)
        assertFalse(info.capabilities.teamParallelLimit)
    }

    @Test fun pairRequestAndResponse() = assertFixture("pair-request.json") {
        val req = json.decodeFromString<PairRequest>(it)
        assertEquals("paircode_AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA", req.code)
        assertEquals("示例手机", req.device.name)
        assertEquals("android", req.device.platform)
        assertEquals("0.1.0", req.device.appVersion)
        val out = json.encodeToString(req)
        assertEquals(req, json.decodeFromString<PairRequest>(out))
    }

    @Test fun pairResponse() = assertFixture("pair-response.json") {
        val res = json.decodeFromString<PairResponse>(it)
        assertTrue(res.token.startsWith("dsr1_"))
        assertEquals(48, res.token.length)
        assertEquals("dev_01", res.device.id)
        assertEquals("android", res.device.platform)
        assertEquals(1798761600000L, res.device.createdAt)
        assertEquals("示例工作站", res.server.name)
        assertEquals(1, res.server.protocolVersion)
        assertEquals(res.server, res.server)
    }

    @Test fun me() = assertFixture("me.json") {
        val me = json.decodeFromString<MeResponse>(it)
        assertEquals("dev_01", me.device.id)
        assertEquals("示例工作站", me.server.name)
    }

    @Test fun optionsAndUnsupported() {
        val options = json.decodeFromString<OptionsResponse>(resource("options.json"))
        assertTrue(options.models.supported)
        assertEquals(2, options.models.options.size)
        assertEquals("model-alpha", options.models.defaultModelId)
        val alpha = options.models.options[0]
        assertEquals("示例模型 A", alpha.label)
        assertEquals("用于演示的默认模型", alpha.description)
        assertTrue(alpha.reasoning.supported)
        assertEquals(listOf("low", "medium", "high"), alpha.reasoning.options.map { it.id })
        assertEquals("medium", alpha.reasoning.defaultOptionId)
        val beta = options.models.options[1]
        assertFalse(beta.reasoning.supported)
        assertNull(beta.reasoning.defaultOptionId)
        assertTrue(beta.reasoning.options.isEmpty())
        assertTrue(options.team.supported)
        assertFalse(options.team.defaultEnabled)
        assertFalse(options.team.parallelLimit.supported)
        assertNull(options.team.parallelLimit.min)

        val unsupported = json.decodeFromString<OptionsResponse>(resource("options-unsupported.json"))
        assertFalse(unsupported.models.supported)
        assertTrue(unsupported.models.options.isEmpty())
        assertNull(unsupported.models.defaultModelId)
        assertFalse(unsupported.team.supported)
        assertFalse(unsupported.team.parallelLimit.supported)
    }

    @Test fun parallelLimitSupportedOptions() {
        val parsed = json.decodeFromString<OptionsResponse>(
            "{\"models\":{\"supported\":true,\"options\":[],\"defaultModelId\":null}," +
                "\"team\":{\"supported\":true,\"defaultEnabled\":true,\"parallelLimit\":{\"supported\":true,\"min\":2,\"max\":8,\"default\":4}}}",
        )
        assertTrue(parsed.team.defaultEnabled)
        assertTrue(parsed.team.parallelLimit.supported)
        assertEquals(2, parsed.team.parallelLimit.min)
        assertEquals(8, parsed.team.parallelLimit.max)
        assertEquals(4, parsed.team.parallelLimit.default)
    }

    @Test fun workspaces() = assertFixture("workspaces.json") {
        val ws = json.decodeFromString<WorkspacesResponse>(it)
        assertEquals(listOf("ws_personal", "ws_work"), ws.items.map { w -> w.id })
        assertEquals("个人项目", ws.items[0].name)
    }

    @Test fun sessionsPage() = assertFixture("sessions-page.json") {
        val page = json.decodeFromString<SessionsPage>(it)
        assertEquals(2, page.items.size)
        val s1 = page.items[0]
        assertEquals("ses_01", s1.id)
        assertEquals("为 README 补充安装说明", s1.title)
        assertEquals("ws_personal", s1.workspaceId)
        assertEquals("个人项目", s1.workspaceName)
        assertEquals("running", s1.status)
        assertEquals(1798758000000L, s1.createdAt)
        assertEquals(1798761666000L, s1.updatedAt)
        assertEquals("正在核对安装步骤…", s1.lastMessagePreview)
        val s2 = page.items[1]
        assertEquals("awaiting_action", s2.status)
        assertNull(s2.lastMessagePreview)
        assertNotNull(page.nextCursor)
    }

    @Test fun snapshot() = assertFixture("snapshot.json") {
        val snap = json.decodeFromString<SnapshotResponse>(it)
        assertEquals("ses_01", snap.session.id)
        assertEquals(12L, snap.latestSeq)
        assertEquals(8L, snap.oldestSeq)
        assertTrue(snap.hasMoreBefore)
        assertEquals("model-alpha", snap.settings.modelId)
        assertEquals("medium", snap.settings.reasoning)
        assertFalse(snap.settings.teamEnabled)
        assertNull(snap.settings.teamMaxParallel)
        assertEquals(listOf(8L, 9L, 10L, 11L, 12L), snap.events.map { e -> e.seq })
        assertEquals(listOf("message", "turn", "tool", "tool", "session"), snap.events.map { e -> e.type })
        val user = snap.events[0]
        assertEquals("msg_u1", user.messageId)
        assertEquals("user", user.role)
        assertEquals("complete", user.status)
        assertEquals("c-7f3a9b2e-1", user.clientMessageId)
        assertEquals("turn_1", user.turnId)
        val started = snap.events[2]
        assertEquals("tool_1", started.toolId)
        assertEquals("read_file", started.name)
        assertEquals("started", started.status)
        val completed = snap.events[3]
        assertEquals("completed", completed.status)
        assertEquals("读取完成（42 行）", completed.summary)
        val summary = snap.events[4]
        assertEquals("running", summary.status)
        assertEquals("正在核对安装步骤…", summary.lastMessagePreview)
        assertTrue("type" in summary.presentFields)
        assertTrue("status" in summary.presentFields)
        assertTrue("lastMessagePreview" in summary.presentFields)
    }

    @Test fun eventsPages() {
        val after = json.decodeFromString<EventsPage>(resource("events-page.json"))
        assertEquals("ses_01", after.sessionId)
        assertEquals(listOf(11L, 12L), after.events.map { e -> e.seq })
        assertEquals(12L, after.latestSeq)
        assertTrue(after.hasMoreBefore)
        val before = json.decodeFromString<EventsPage>(resource("events-page-before.json"))
        assertEquals(listOf(8L, 9L), before.events.map { e -> e.seq })
        assertEquals("turn", before.events[1].type)
        assertEquals("started", before.events[1].status)
    }

    @Test fun settingsResponseAndMessageDto() {
        val sr = json.decodeFromString<SettingsResponse>(resource("settings-response.json"))
        assertEquals("ses_01", sr.sessionId)
        assertEquals("model-beta", sr.settings.modelId)
        assertNull(sr.settings.reasoning)
        assertTrue(sr.settings.teamEnabled)
        assertNull(sr.settings.teamMaxParallel)
        val mr = json.decodeFromString<MessageRequest>(resource("message-request.json"))
        assertEquals("c-2d0e8f5a-77", mr.clientMessageId)
        assertTrue(Regex(ProtocolConstants.CLIENT_MESSAGE_ID_REGEX).matches(mr.clientMessageId))
        val ma = json.decodeFromString<MessageAccepted>(resource("message-accepted.json"))
        assertTrue(ma.accepted)
        assertEquals("msg_u2", ma.messageId)
        assertEquals(13L, ma.seq)
        val cr = json.decodeFromString<CancelResponse>(resource("cancel-response.json"))
        assertEquals(true, cr.cancelRequested)
    }

    @Test fun errors() {
        val err = json.decodeFromString<ErrorBody>(resource("error.json"))
        assertEquals("version_unsupported", err.error.code)
        assertEquals("[1]", err.error.details!!["supported"].toString())
        val pairErr = json.decodeFromString<ErrorBody>(resource("error-pairing-failed.json"))
        assertEquals("pairing_failed", pairErr.error.code)
        assertNull(pairErr.error.details)
    }

    @Test fun clientFramesEncodeAndDecode() {
        val hello = json.decodeFromString<ClientFrame>(resource("ws-hello.json")) as HelloFrame
        assertEquals(1, hello.protocolVersion)
        assertEquals("DSH Relay Android", hello.client?.name)
        assertEquals("0.1.0", hello.client?.version)
        val helloOut = Json.parseToJsonElement(json.encodeToString<ClientFrame>(hello)).jsonObject
        assertEquals("hello", helloOut["type"]!!.jsonPrimitive.content)
        assertEquals("1", helloOut["protocolVersion"].toString())

        val sub = json.decodeFromString<ClientFrame>(resource("ws-subscribe.json")) as SubscribeFrame
        assertEquals("ses_01", sub.sessionId)
        assertEquals(12L, sub.afterSeq)
        val unsub = json.decodeFromString<ClientFrame>(resource("ws-unsubscribe.json")) as UnsubscribeFrame
        assertEquals("ses_01", unsub.sessionId)
        val ping = json.decodeFromString<ClientFrame>(resource("ws-ping.json")) as PingFrame
        assertEquals("ping-1", ping.id)

        // Hello must always serialize protocolVersion even with defaults.
        val defaultHello = json.encodeToString<ClientFrame>(HelloFrame())
        assertTrue(defaultHello.contains("\"protocolVersion\":1"))
    }

    @Test fun serverFrames() {
        val subscribed = json.decodeFromString<ServerFrame>(resource("ws-subscribed.json"))
        assertEquals("subscribed", subscribed.type)
        assertEquals("ses_01", subscribed.sessionId)
        assertEquals(12L, subscribed.afterSeq)
        assertEquals(12L, subscribed.latestSeq)

        val event = json.decodeFromString<ServerFrame>(resource("ws-event.json"))
        assertEquals("event", event.type)
        assertEquals(13L, event.event!!.seq)
        assertEquals("message", event.event!!.type)
        assertEquals("msg_u2", event.event!!.messageId)
        assertEquals("c-2d0e8f5a-77", event.event!!.clientMessageId)

        val delta = json.decodeFromString<ServerFrame>(resource("ws-delta.json"))
        assertEquals("delta", delta.type)
        assertEquals("turn_2", delta.turnId)
        assertEquals("msg_a2", delta.messageId)
        assertEquals("好的，我先检查当前环境。", delta.delta)

        val resync = json.decodeFromString<ServerFrame>(resource("ws-resync-required.json"))
        assertEquals("resync_required", resync.type)
        assertEquals("backlog_exceeded", resync.reason)
        assertEquals(3L, resync.afterSeq)
        assertEquals(640L, resync.latestSeq)

        val pong = json.decodeFromString<ServerFrame>(resource("ws-pong.json"))
        assertEquals("pong", pong.type)
        assertEquals("ping-1", pong.id)
        assertEquals(1798761605000L, pong.serverTime)

        val error = json.decodeFromString<ServerFrame>(resource("ws-error.json"))
        assertEquals("error", error.type)
        assertEquals("not_found", error.error?.code)
        assertEquals("subscribe", error.requestType)
        assertEquals("ses_missing", error.sessionId)
    }

    @Test fun unknownFieldsAndUnknownEnumsAndUnknownFramesAreTolerated() {
        val info = json.decodeFromString<ServerInfo>(
            "{\"name\":\"n\",\"protocolVersion\":1,\"serverVersion\":\"v\",\"pairingEnabled\":false," +
                "\"capabilities\":{\"models\":false,\"reasoning\":false,\"team\":false,\"teamParallelLimit\":false,\"newCap\":true},\"futureField\":[1,2]}",
        )
        assertEquals("n", info.name)

        val session = json.decodeFromString<SessionSummary>(
            "{\"id\":\"s\",\"title\":\"t\",\"workspaceId\":null,\"workspaceName\":null," +
                "\"status\":\"paused\",\"createdAt\":1,\"updatedAt\":2,\"future\":{\"a\":1}}",
        )
        assertEquals("paused", session.status)

        val unknownEvent = json.decodeFromString<SessionEvent>(
            "{\"seq\":7,\"type\":\"future\",\"ts\":3,\"payload\":{\"x\":1},\"role\":12}",
        )
        assertEquals(7L, unknownEvent.seq)
        assertEquals("future", unknownEvent.type)
        assertFalse(unknownEvent.isKnownType)
        val roundtrip = json.decodeFromString<SessionEvent>(json.encodeToString(unknownEvent))
        assertEquals("future", roundtrip.type)
        assertEquals(3L, roundtrip.ts)
        assertEquals("{\"x\":1}", roundtrip.raw!!["payload"].toString())

        val unknownFrame = json.decodeFromString<ServerFrame>(
            "{\"type\":\"future_frame\",\"sessionId\":\"s\",\"stuff\":[1,2]}",
        )
        assertEquals("future_frame", unknownFrame.type)
        assertNull(unknownFrame.event)
    }

    @Test fun unknownFrameTypesInStrictFixturesInvalidOnlyForSchema() {
        // The invalid ws hello version-2 fixture is still structurally a decodable JSON frame; the
        // schema-level rejection is exercised on the server side. Client decoding must not crash.
        val text = resource("invalid/ws-hello-version-2.json")
        val frame = json.decodeFromString<ClientFrame>(text)
        assertEquals(2, (frame as HelloFrame).protocolVersion)
    }

    @Test fun sessionEventRoundtripPreservesUnknownAndNullPreview() {
        val clear = json.decodeFromString<SessionEvent>("{\"seq\":5,\"type\":\"session\",\"ts\":9,\"lastMessagePreview\":null,\"x\":1}")
        assertTrue("lastMessagePreview" in clear.presentFields)
        assertNull(clear.lastMessagePreview)
        val encoded = Json.parseToJsonElement(json.encodeToString(clear)).jsonObject
        assertEquals("null", encoded["lastMessagePreview"].toString())
        assertEquals("1", encoded["x"].toString())
        // sanity: direct decode of a known message event
        val m = json.decodeFromString<SessionEvent>("{\"seq\":1,\"type\":\"message\",\"ts\":2,\"messageId\":\"m\",\"role\":\"assistant\",\"content\":\"hi\",\"status\":\"complete\"}")
        assertEquals("assistant", m.role)
        assertEquals("hi", m.content)
        assertTrue("content" in m.presentFields)
    }
}
