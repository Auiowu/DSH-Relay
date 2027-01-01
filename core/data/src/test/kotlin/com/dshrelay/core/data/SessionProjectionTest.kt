package com.dshrelay.core.data

import com.dshrelay.protocol.SessionEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionProjectionTest {
    private fun projected(): SessionProjection {
        val p = SessionProjection("ses_01")
        p.applySnapshot(sampleSnapshot())
        return p
    }

    private fun detail(p: SessionProjection) = p.toDetail(true)

    @Test fun snapshotAppliesContiguousEventsInOrder() {
        val p = projected()
        val d = detail(p)
        assertEquals(12L, d.latestSeq)
        assertTrue(d.hasMoreBefore)
        assertFalse(d.loading)
        assertNull(d.error)
        assertEquals("ses_01", d.session?.id)
        assertEquals(SessionStatus.RUNNING, d.session?.status)
        assertEquals("model-alpha", d.settings.modelId)
        assertEquals("low", d.settings.reasoning)
        assertEquals(2, d.items.size)
        val user = d.items[0] as TimelineItem.UserMessage
        assertEquals("msg_u1", user.id)
        assertEquals("请检查 README", user.content)
        assertFalse(user.pending)
        val tool = d.items[1] as TimelineItem.ToolActivity
        assertEquals("tool_1", tool.id)
        assertEquals("read_file", tool.name)
        assertEquals(ToolStatus.COMPLETED, tool.status)
        assertEquals("读取完成", tool.summary)
        assertTrue(d.running)
        assertNull(d.pendingAction)
    }

    @Test fun emptySnapshotIsValid() {
        val p = SessionProjection("s")
        p.applySnapshot(
            sampleSnapshot(
                latestSeq = 0, oldestSeq = null, hasMoreBefore = false, events = emptyList(),
                session = sampleSummary(status = "idle", preview = null),
            ),
        )
        val d = detail(p)
        assertEquals(0L, d.latestSeq)
        assertTrue(d.items.isEmpty())
        assertFalse(d.hasMoreBefore)
        assertFalse(d.running)
        assertEquals(SessionStatus.IDLE, d.session?.status)
    }

    @Test fun duplicateAndGapAreDetectedWithoutMutatingState() {
        val p = projected()
        assertEquals(ApplyOutcome.Duplicate, p.applyEvent(messageEvent(12, 500, "dup", role = "user", content = "dup")))
        assertEquals(12L, p.lastAppliedSeq)
        assertEquals(2, detail(p).items.size)

        val gap = p.applyEvent(messageEvent(14, 600, "msg_gap", role = "assistant", content = "gap"))
        assertEquals(ApplyOutcome.Gap(expectedSeq = 13L, receivedSeq = 14L), gap)
        assertEquals(12L, p.lastAppliedSeq)
        assertEquals(2, detail(p).items.size)

        assertEquals(ApplyOutcome.Applied, p.applyEvent(messageEvent(13, 601, "msg_ok", role = "assistant", content = "ok")))
        assertEquals(13L, p.lastAppliedSeq)
        assertEquals(3, detail(p).items.size)
        assertEquals("msg_ok", detail(p).items.last().id)
    }

    @Test fun unknownEventTypeConsumesSeqAndRetainsRaw() {
        val p = projected()
        val unknown = SessionEvent(seq = 13, type = "future_event", ts = 700, raw = null, presentFields = setOf("seq", "type", "ts", "payload"))
        assertEquals(ApplyOutcome.Applied, p.applyEvent(unknown))
        assertEquals(13L, p.lastAppliedSeq)
        assertEquals(2, detail(p).items.size)
        // The next known event still applies: unknown types never stall projection.
        assertEquals(ApplyOutcome.Applied, p.applyEvent(messageEvent(14, 701, "msg_a", role = "assistant", content = "after unknown")))
        assertEquals(14L, p.lastAppliedSeq)
        assertEquals("msg_a", detail(p).items.last().id)
    }

    @Test fun unknownRoleAndStatusNeverCrash() {
        val p = projected()
        assertEquals(ApplyOutcome.Applied, p.applyEvent(messageEvent(13, 100, "m_robot", role = "robot", content = "??")))
        assertEquals(2, detail(p).items.size) // unknown role skipped in UI projection

        assertEquals(ApplyOutcome.Applied, p.applyEvent(messageEvent(14, 101, "m_weird", role = "assistant", content = "x", status = "mystery")))
        val item = detail(p).items.last() as TimelineItem.AssistantMessage
        assertEquals(MessageStatus.COMPLETE, item.status)
        assertEquals("x", item.content)

        assertEquals(ApplyOutcome.Applied, p.applyEvent(toolEvent(15, 102, "t_unknown", status = "mystery")))
        assertEquals(3, detail(p).items.size) // unknown tool status not projected
        assertEquals(15L, p.lastAppliedSeq)

        assertEquals(ApplyOutcome.Applied, p.applyEvent(sessionEvent(16, 103, status = "paused")))
        assertEquals(SessionStatus.UNKNOWN, detail(p).session?.status)
    }

    @Test fun systemMessageBecomesNotice() {
        val p = projected()
        p.applyEvent(messageEvent(13, 500, "m_sys", role = "system", content = "系统提示"))
        val notice = detail(p).items.last() as TimelineItem.Notice
        assertEquals("m_sys", notice.id)
        assertEquals("系统提示", notice.text)
        assertEquals(500L, notice.timestamp)
    }

    @Test fun deltaAccumulatesWithoutAdvancingSeqAndFinalEventOverrides() {
        val p = projected()
        p.applyDelta("turn_2", "msg_a2", "好的，", now = 500)
        p.applyDelta("turn_2", "msg_a2", "我先检查", now = 501)
        assertEquals(12L, p.lastAppliedSeq)
        var item = detail(p).items.last() as TimelineItem.AssistantMessage
        assertEquals("msg_a2", item.id)
        assertEquals("好的，我先检查", item.content)
        assertTrue(item.streaming)
        assertEquals(500L, item.timestamp)

        // Deltas from another turn for the same messageId are ignored.
        p.applyDelta("turn_other", "msg_a2", "!!", now = 502)
        item = detail(p).items.last() as TimelineItem.AssistantMessage
        assertEquals("好的，我先检查", item.content)

        // Final persistent message replaces streamed text wholesale.
        assertEquals(ApplyOutcome.Applied, p.applyEvent(messageEvent(13, 600, "msg_a2", role = "assistant", content = "最终回答", status = "complete", turnId = "turn_2", modelId = "model-alpha")))
        val finalItem = detail(p).items.last() as TimelineItem.AssistantMessage
        assertEquals("msg_a2", finalItem.id)
        assertEquals("最终回答", finalItem.content)
        assertFalse(finalItem.streaming)
        assertEquals("model-alpha", finalItem.modelId)
        assertEquals(600L, finalItem.timestamp)
        assertEquals(3, detail(p).items.size) // no duplicate placeholder

        // Late deltas after the final message are ignored.
        p.applyDelta("turn_2", "msg_a2", " late", now = 700)
        val after = detail(p).items.last() as TimelineItem.AssistantMessage
        assertEquals("最终回答", after.content)
        assertFalse(after.streaming)
    }

    @Test fun assistantFailureStatusMapsToFailedAndCancelled() {
        val p = projected()
        p.applyEvent(messageEvent(13, 500, "msg_fail", role = "assistant", content = "partial", status = "failed"))
        assertEquals(MessageStatus.FAILED, (detail(p).items.last() as TimelineItem.AssistantMessage).status)
        p.applyEvent(messageEvent(14, 501, "msg_cancel", role = "assistant", content = "", status = "cancelled"))
        assertEquals(MessageStatus.CANCELLED, (detail(p).items.last() as TimelineItem.AssistantMessage).status)
    }

    @Test fun lateDeltaIgnoredForAlreadyFinalMessage() {
        val p = projected()
        p.applyEvent(messageEvent(13, 500, "msg_x", role = "assistant", content = "final"))
        p.applyDelta("t", "msg_x", "extra", now = 600)
        val item = detail(p).items.last() as TimelineItem.AssistantMessage
        assertEquals("final", item.content)
        assertFalse(item.streaming)
    }

    @Test fun optimisticPendingMessageIsReplacedByPersistentUserEvent() {
        val p = projected()
        p.optimisticSend("c-12345678", "hello", now = 500)
        val pending = detail(p).items.last() as TimelineItem.UserMessage
        assertEquals("c-12345678", pending.id)
        assertTrue(pending.pending)
        assertEquals("hello", pending.content)
        p.optimisticSend("c-12345678", "hello", now = 600) // dedupe same clientMessageId
        assertEquals(3, detail(p).items.size)

        // 202 arrives first
        p.markAccepted("c-12345678", "msg_u2", 13)
        assertNull(detail(p).error)

        // Persistent event arrives and replaces the pending item in place.
        assertEquals(ApplyOutcome.Applied, p.applyEvent(messageEvent(13, 700, "msg_u2", role = "user", content = "hello", clientMessageId = "c-12345678")))
        val items = detail(p).items
        assertEquals(3, items.size)
        val replaced = items.last() as TimelineItem.UserMessage
        assertEquals("msg_u2", replaced.id)
        assertFalse(replaced.pending)
        assertEquals(700L, replaced.timestamp)
        assertNull(detail(p).error)
        assertNull(p.failedDraftFor("hello"))
    }

    @Test fun eventBeforeHttpAcceptedStillReplacesPendingOnce() {
        val p = projected()
        p.optimisticSend("c-abcdefgh", "hi", now = 500)
        p.applyEvent(messageEvent(13, 700, "msg_u3", role = "user", content = "hi", clientMessageId = "c-abcdefgh"))
        p.markAccepted("c-abcdefgh", "msg_u3", 13) // late 202 after event: must not duplicate
        val items = detail(p).items
        assertEquals(3, items.size)
        assertEquals("msg_u3", (items.last() as TimelineItem.UserMessage).id)
    }

    @Test fun correlationByAcceptedMessageIdWhenEventOmitsClientMessageId() {
        val p = projected()
        p.optimisticSend("c-zzzzzzzz", "hi", now = 500)
        p.markAccepted("c-zzzzzzzz", "msg_u9", 13)
        p.applyEvent(messageEvent(13, 700, "msg_u9", role = "user", content = "hi")) // no clientMessageId
        val items = detail(p).items
        assertEquals(3, items.size)
        val u = items.last() as TimelineItem.UserMessage
        assertEquals("msg_u9", u.id)
        assertFalse(u.pending)
    }

    @Test fun failedSendKeepsRetryableDraftAndError() {
        val p = projected()
        p.optimisticSend("c-failed01", "retry me", now = 500)
        p.markSendFailed("c-failed01", "网络不可用")
        assertEquals("网络不可用", detail(p).error)
        assertEquals("c-failed01", p.failedDraftFor("retry me"))
        assertNull(p.failedDraftFor("other"))
        val item = detail(p).items.last() as TimelineItem.UserMessage
        assertTrue(item.pending)
        // Retry reuses the same draft id and success clears the error.
        p.optimisticSend("c-failed01", "retry me", now = 600)
        assertEquals(3, detail(p).items.size)
        p.markAccepted("c-failed01", "msg_u4", 14)
        assertNull(detail(p).error)
        assertNull(p.failedDraftFor("retry me"))
    }

    @Test fun sessionSummaryEventsUpdateFieldsAndClearPreview() {
        val p = projected()
        assertEquals("正在核对安装步骤…", p.session?.lastMessagePreview)
        p.applyEvent(sessionEvent(13, 500, status = "awaiting_action", title = "新标题", preview = "新预览"))
        assertEquals("新标题", p.session?.title)
        assertEquals("新预览", p.session?.lastMessagePreview)
        assertEquals(SessionStatus.AWAITING_ACTION, p.session?.status)
        assertEquals("awaiting_action", detail(p).pendingAction)
        assertEquals(2000L, p.session?.updatedAt) // max(old updatedAt, event ts=500)

        // Explicit null preview clears it; absent preview leaves it untouched.
        p.applyEvent(sessionEvent(14, 700, preview = null, previewPresent = true))
        assertNull(p.session?.lastMessagePreview)
        assertEquals("新标题", p.session?.title)
        assertEquals(2000L, p.session?.updatedAt)
        p.applyEvent(sessionEvent(15, 800, title = "再改标题"))
        assertEquals("再改标题", p.session?.title)
        assertNull(p.session?.lastMessagePreview)
        assertEquals(2000L, p.session?.updatedAt)

        // Programmatically created event with null preview but no presence flag must not clear.
        p.applyEvent(sessionEvent(16, 900, status = "idle")) // preview not present
        assertEquals(SessionStatus.IDLE, p.session?.status)
        p.applyEvent(sessionEvent(17, 1900, preview = null, previewPresent = true))
        assertNull(p.session?.lastMessagePreview)
    }

    @Test fun sessionEventAdvancesUpdatedAtOnlyForward() {
        val p = projected()
        p.applyEvent(sessionEvent(13, 5000, preview = "later"))
        assertEquals(5000L, p.session?.updatedAt)
        p.applyEvent(sessionEvent(14, 4000, preview = "older ts"))
        assertEquals(5000L, p.session?.updatedAt)
        assertEquals("older ts", p.session?.lastMessagePreview)
    }

    @Test fun turnEventsDriveRunningFlag() {
        val p = SessionProjection("s")
        p.applySnapshot(
            sampleSnapshot(
                latestSeq = 1, oldestSeq = 1, hasMoreBefore = false,
                events = listOf(sessionEvent(1, 100, status = "idle")),
                session = sampleSummary(status = "idle", preview = null),
            ),
        )
        assertFalse(detail(p).running)
        p.applyEvent(turnEvent(2, 200, "turn_1", "started"))
        assertTrue(detail(p).running)
        assertEquals(SessionStatus.IDLE, p.session?.status) // turn events do not rewrite session.status
        p.applyEvent(turnEvent(3, 300, "turn_1", "completed"))
        assertFalse(detail(p).running)
        p.applyEvent(turnEvent(4, 400, "turn_2", "cancelled", errorCode = "cancelled"))
        assertFalse(detail(p).running)
        p.applyEvent(turnEvent(5, 500, "turn_3", "failed"))
        assertFalse(detail(p).running)
    }

    @Test fun toolUpsertAndRegressionIgnored() {
        val p = SessionProjection("s")
        p.applySnapshot(
            sampleSnapshot(
                latestSeq = 0, oldestSeq = null, hasMoreBefore = false, events = emptyList(),
                session = sampleSummary(status = "idle", preview = null),
            ),
        )
        p.applyEvent(toolEvent(1, 100, "tool_a", "started"))
        var tool = detail(p).items.single() as TimelineItem.ToolActivity
        assertEquals(ToolStatus.STARTED, tool.status)
        assertNull(tool.summary)
        p.applyEvent(toolEvent(2, 200, "tool_a", "completed", summary = "done"))
        tool = detail(p).items.single() as TimelineItem.ToolActivity
        assertEquals(ToolStatus.COMPLETED, tool.status)
        assertEquals("done", tool.summary)
        assertEquals(200L, tool.timestamp)
        // Regression to started after terminal state is ignored.
        p.applyEvent(toolEvent(3, 300, "tool_a", "started"))
        tool = detail(p).items.single() as TimelineItem.ToolActivity
        assertEquals(ToolStatus.COMPLETED, tool.status)
        assertEquals("done", tool.summary)
        // Another tool can fail and carry summary.
        p.applyEvent(toolEvent(4, 400, "tool_b", "failed", summary = "boom"))
        assertEquals(2, detail(p).items.size)
        assertEquals(ToolStatus.FAILED, (detail(p).items.last() as TimelineItem.ToolActivity).status)
    }

    @Test fun snapshotResetClearsStreamsButKeepsUnsentDraft() {
        val p = projected()
        p.applyDelta("t", "msg_stream", "partial", now = 500)
        p.optimisticSend("c-draft01", "unsent", now = 600)
        p.applyEvent(messageEvent(13, 700, "m13", role = "assistant", content = "13"))
        assertEquals(5, detail(p).items.size) // 2 original + stream + pending + m13

        val newSnapshot = sampleSnapshot(
            latestSeq = 14, oldestSeq = 13, hasMoreBefore = true,
            events = listOf(messageEvent(13, 700, "m13", role = "assistant", content = "13"), messageEvent(14, 800, "m14", role = "assistant", content = "14")),
            session = sampleSummary(updatedAt = 5000L, status = "idle", preview = null),
        )
        p.applySnapshot(newSnapshot)
        val d = detail(p)
        assertEquals(14L, d.latestSeq)
        assertFalse(d.items.any { it.id == "msg_stream" })
        assertTrue(d.items.any { it.id == "c-draft01" })
        assertTrue(d.items.any { it.id == "m13" })
        assertEquals(5000L, p.session?.updatedAt)
        assertEquals(SessionStatus.IDLE, p.session?.status)
    }

    @Test fun snapshotDropsPendingAlreadyAcceptedOrPresent() {
        val p = projected()
        p.optimisticSend("c-accepted1", "one", now = 500)
        p.markAccepted("c-accepted1", "msg_u2", 13)
        p.optimisticSend("c-insnap001", "two", now = 500)
        val snap = sampleSnapshot(
            latestSeq = 13, oldestSeq = 13, hasMoreBefore = true,
            events = listOf(messageEvent(13, 700, "msg_u2", role = "user", content = "one", clientMessageId = "c-accepted1")),
        )
        p.applySnapshot(snap)
        val d = detail(p)
        // acceptedSeq (13) <= latestSeq (13) => dropped; and the one present in snapshot is also represented by event.
        assertFalse(d.items.any { it.id == "c-accepted1" })
        // "c-insnap001" is not in the snapshot, so the optimistic draft stays visible.
        assertTrue(d.items.any { it.id == "c-insnap001" })
    }

    @Test fun rebuildFromHistoryPrependsOlderEventsAndPreservesSummary() {
        val p = projected()
        p.applyDelta("t", "msg_live", "live", now = 500)
        p.optimisticSend("c-draft01", "draft", now = 500)
        val history = listOf(
            messageEvent(6, 60, "msg_u0", role = "user", content = "旧消息", turnId = "turn_0"),
            messageEvent(7, 70, "msg_a0", role = "assistant", content = "旧回复"),
        ) + sampleSnapshot().events
        p.rebuildFromHistory(history, newHasMoreBefore = true)
        val d = detail(p)
        assertEquals(12L, p.lastAppliedSeq)
        assertEquals(6L, p.oldestAppliedSeq)
        assertTrue(d.hasMoreBefore)
        val ids = d.items.map { it.id }
        assertEquals(listOf("msg_u0", "msg_a0", "msg_u1", "tool_1", "msg_live", "c-draft01"), ids)
        // Summary is not regressed by older session events; snapshot values remain.
        assertEquals("为 README 补充安装说明", d.session?.title)
        assertEquals(SessionStatus.RUNNING, d.session?.status)
        assertEquals("model-alpha", d.settings.modelId)
    }

    @Test fun clearStreamingRemovesOnlyTransientPlaceholders() {
        val p = projected()
        p.applyDelta("t", "msg_stream", "partial", now = 500)
        p.applyEvent(messageEvent(13, 600, "msg_final", role = "assistant", content = "final"))
        p.clearStreaming()
        val ids = detail(p).items.map { it.id }
        assertFalse("msg_stream" in ids)
        assertTrue("msg_final" in ids)
        assertTrue("msg_u1" in ids)
        assertEquals(13L, p.lastAppliedSeq) // transient cleanup never touches seq
    }

    @Test fun turnCancelledClearsStreamingPlaceholderAndLaterFinalMessageStillAppends() {
        val p = projected()
        p.applyDelta("turn_2", "msg_a2", "半截回答", now = 500)
        assertTrue((detail(p).items.last() as TimelineItem.AssistantMessage).streaming)

        // Cancel arrives as a persistent turn event; no assistant message event is emitted.
        assertEquals(ApplyOutcome.Applied, p.applyEvent(turnEvent(13, 600, "turn_2", "cancelled")))
        val afterCancel = detail(p)
        assertEquals(13L, afterCancel.latestSeq)
        assertFalse(afterCancel.items.any { it.id == "msg_a2" })
        assertFalse(afterCancel.items.any { it is TimelineItem.AssistantMessage && it.streaming })
        assertFalse(afterCancel.items.any { it is TimelineItem.AssistantMessage && it.content.contains("半截") })
        assertTrue(afterCancel.items.any { it.id == "msg_u1" }) // settled items untouched
        assertTrue(afterCancel.items.any { it.id == "tool_1" })
        assertTrue(afterCancel.running) // session summary stays running until the idle session event arrives

        // A late delta for the finished turn must not revive the placeholder.
        p.applyDelta("turn_2", "msg_a2", " late", now = 650)
        assertFalse(detail(p).items.any { it.id == "msg_a2" })

        // If a final persistent assistant message does arrive for the same turn later, append it.
        assertEquals(
            ApplyOutcome.Applied,
            p.applyEvent(messageEvent(14, 700, "msg_a2", role = "assistant", content = "最终落定", turnId = "turn_2")),
        )
        val final = detail(p).items.last() as TimelineItem.AssistantMessage
        assertEquals("msg_a2", final.id)
        assertEquals("最终落定", final.content)
        assertFalse(final.streaming)
        assertTrue(detail(p).items.any { it.id == "msg_u1" })
    }

    @Test fun turnFailedAndCompletedAlsoClearStreamingAndKeepFinalMessages() {
        for (terminal in listOf("failed", "completed")) {
            val p = projected()
            p.applyDelta("turn_x", "msg_x", "partial", now = 500)
            assertEquals(ApplyOutcome.Applied, p.applyEvent(turnEvent(13, 600, "turn_x", terminal)))
            assertFalse("terminal=" + terminal, detail(p).items.any { it.id == "msg_x" || (it is TimelineItem.AssistantMessage && it.streaming) })
        }

        // A final assistant message that already landed must survive a later terminal turn event.
        val p = projected()
        p.applyDelta("turn_2", "msg_a2", "streamed", now = 500)
        p.applyEvent(messageEvent(13, 600, "msg_a2", role = "assistant", content = "final answer", turnId = "turn_2"))
        p.applyEvent(turnEvent(14, 700, "turn_2", "completed"))
        val final = detail(p).items.last() as TimelineItem.AssistantMessage
        assertEquals("msg_a2", final.id)
        assertEquals("final answer", final.content)
        assertFalse(final.streaming)
        assertTrue(detail(p).items.any { it.id == "msg_u1" })
    }

    @Test fun terminalTurnOnlyClearsItsOwnStreamingAndOtherSessionsAreUnaffected() {
        val p = projected()
        p.applyDelta("turn_A", "msg_A", "A half", now = 500)
        p.applyDelta("turn_B", "msg_B", "B half", now = 510)
        p.applyEvent(turnEvent(13, 600, "turn_A", "cancelled"))
        val ids = detail(p).items.map { it.id }
        assertFalse("msg_A" in ids)
        assertTrue("msg_B" in ids)
        assertTrue((detail(p).items.first { it.id == "msg_B" } as TimelineItem.AssistantMessage).streaming)

        // A separate session (its own projection) with the same turnId is not affected.
        val other = projected()
        other.applyDelta("turn_A", "msg_A_other", "other session", now = 500)
        p.applyEvent(turnEvent(14, 610, "turn_B", "failed"))
        assertEquals("msg_A_other", (detail(other).items.last() as TimelineItem.AssistantMessage).id)
        assertTrue((detail(other).items.last() as TimelineItem.AssistantMessage).streaming)
    }

    @Test fun idleSessionSummaryClearsStreamingButKeepsFinalMessagesAndAwaitingDoesNotClear() {
        val p = projected()
        p.applyDelta("turn_2", "msg_live", "live", now = 500)
        p.applyEvent(messageEvent(13, 600, "msg_done", role = "assistant", content = "done"))
        p.applyEvent(sessionEvent(14, 700, status = "awaiting_action"))
        assertTrue(detail(p).items.any { it.id == "msg_live" }) // turn still alive
        p.applyEvent(sessionEvent(15, 800, status = "idle"))
        val items = detail(p).items
        assertFalse(items.any { it.id == "msg_live" })
        assertTrue(items.any { it.id == "msg_done" }) // final message kept
        assertTrue(items.any { it.id == "msg_u1" })
        assertEquals(SessionStatus.IDLE, detail(p).session?.status)
    }

    @Test fun rebuildFromHistoryDoesNotRestoreStreamingOfTerminalTurn() {
        val p = projected()
        p.applyDelta("turn_2", "msg_live", "live", now = 500)
        val history = sampleSnapshot().events + listOf(
            turnEvent(13, 600, "turn_2", "cancelled"),
        )
        p.rebuildFromHistory(history, newHasMoreBefore = true)
        val ids = detail(p).items.map { it.id }
        assertFalse("msg_live" in ids)
        assertTrue("msg_u1" in ids)
        assertTrue("tool_1" in ids)
        assertEquals(12L, p.lastAppliedSeq)
    }
}
