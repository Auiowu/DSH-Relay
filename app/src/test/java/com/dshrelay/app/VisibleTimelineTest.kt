package com.dshrelay.app

import com.dshrelay.app.ui.detail.newestTimelineSignature
import com.dshrelay.app.util.VisibleTimeline
import com.dshrelay.core.data.MessageStatus
import com.dshrelay.core.data.TimelineItem
import com.dshrelay.core.data.ToolStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VisibleTimelineTest {

    private fun tool(id: String = "t1"): TimelineItem.ToolActivity = TimelineItem.ToolActivity(
        id = id,
        name = "run_code",
        title = "run_code",
        status = ToolStatus.COMPLETED,
        summary = "ok",
        timestamp = 1_000L,
    )

    @Test
    fun emptyNonStreamingAssistantMessagesAreHiddenForEveryStatus() {
        for (status in MessageStatus.entries) {
            assertFalse(
                "empty assistant with status $status must be hidden",
                VisibleTimeline.isVisible(assistant(id = "a1", content = "", streaming = false, status = status)),
            )
        }
        assertFalse(VisibleTimeline.isVisible(assistant(id = "a2", content = "   \n  ", streaming = false)))
    }

    @Test
    fun streamingAssistantKeepsPlaceholderEvenWhenEmpty() {
        assertTrue(VisibleTimeline.isVisible(assistant(id = "a1", content = "", streaming = true)))
        assertTrue(
            VisibleTimeline.isVisible(
                assistant(id = "a2", content = "", streaming = true, status = MessageStatus.CANCELLED),
            ),
        )
    }

    @Test
    fun nonEmptyAssistantAndOtherItemTypesAreKept() {
        assertTrue(VisibleTimeline.isVisible(assistant(id = "a1", content = "你好")))
        assertTrue(VisibleTimeline.isVisible(assistant(id = "a2", content = "x", status = MessageStatus.FAILED)))
        assertTrue(VisibleTimeline.isVisible(assistant(id = "a3", content = "半截", status = MessageStatus.CANCELLED)))
        assertTrue(VisibleTimeline.isVisible(user(id = "u1")))
        assertTrue(VisibleTimeline.isVisible(tool()))
        assertTrue(VisibleTimeline.isVisible(TimelineItem.Notice(id = "n1", text = "提示", timestamp = 1_000L)))
    }

    @Test
    fun filteringKeepsOrderAndOnlyDropsEmptyAssistantBubbles() {
        val items = listOf(
            user(id = "u1"),
            assistant(id = "hidden-1", content = ""),
            tool(id = "t1"),
            assistant(id = "streaming", content = "", streaming = true),
            assistant(id = "answer", content = "正文"),
            user(id = "u2"),
            assistant(id = "hidden-failed", content = " ", status = MessageStatus.FAILED),
            assistant(id = "hidden-cancelled", content = "", status = MessageStatus.CANCELLED),
            TimelineItem.Notice(id = "n1", text = "提示", timestamp = 5_000L),
        )
        val visible = VisibleTimeline.visible(items)
        assertEquals(listOf("u1", "t1", "streaming", "answer", "u2", "n1"), visible.map { it.id })
        assertEquals(items.size, 9)
        assertTrue(VisibleTimeline.visible(emptyList()).isEmpty())
        assertTrue(VisibleTimeline.visible(listOf(assistant(id = "only-empty", content = ""))).isEmpty())
    }

    @Test
    fun hiddenTrailingAssistantDoesNotChangeNewestSignatureOrVisibleCount() {
        val before = VisibleTimeline.visible(
            listOf(user(id = "u1"), assistant(id = "answer", content = "完成")),
        )
        val after = VisibleTimeline.visible(
            listOf(
                user(id = "u1"),
                assistant(id = "answer", content = "完成"),
                assistant(id = "empty-trailing", content = ""),
            ),
        )
        assertEquals(2, before.size)
        assertEquals(2, after.size)
        assertEquals(newestTimelineSignature(before), newestTimelineSignature(after))
    }
}
