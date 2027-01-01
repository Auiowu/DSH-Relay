package com.dshrelay.app

import com.dshrelay.app.ui.detail.ScrollFollowController
import com.dshrelay.app.ui.detail.isListAtBottom
import com.dshrelay.app.ui.detail.newestTimelineSignature
import com.dshrelay.core.data.MessageStatus
import com.dshrelay.core.data.TimelineItem
import com.dshrelay.core.data.ToolStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScrollFollowControllerTest {

    @Test
    fun firstContentAndEveryNewestChangePinWhileFollowing() {
        val controller = ScrollFollowController()
        assertTrue(controller.following)
        assertFalse(controller.onNewestChanged(""))
        assertTrue(controller.onNewestChanged("user:u1:false:3"))
        assertFalse(controller.onNewestChanged("user:u1:false:3"))
        assertTrue(controller.following)
        assertTrue(controller.onNewestChanged("assistant:a1:1:1:COMPLETE:true"))
        assertTrue(controller.following)
    }

    @Test
    fun dragStartStopsFollowingImmediatelyAndIgnoresStreamingDeltas() {
        // Device QA sequence: user grabs the timeline while streaming deltas keep arriving.
        val controller = ScrollFollowController()
        assertTrue(controller.onNewestChanged("assistant:a1:1:1:COMPLETE:true"))

        controller.onUserDragStart()
        assertFalse("following must stop as soon as the user touches the list", controller.following)
        assertFalse(controller.shouldPerformPin())
        controller.onScrollStarted()
        assertFalse(controller.onNewestChanged("assistant:a1:2:2:COMPLETE:true"))

        controller.onUserDragStop()
        assertFalse(controller.shouldPerformPin())
        controller.onScrollStopped(atBottom = false)

        assertFalse(controller.following)
        assertFalse(controller.shouldPerformPin())
        assertFalse(controller.onNewestChanged("assistant:a1:3:3:COMPLETE:true"))
        controller.onScrollStopped(atBottom = false)
        assertFalse(controller.following)
        assertFalse(controller.onNewestChanged("assistant:a1:4:4:COMPLETE:true"))
    }

    @Test
    fun dragStartedRightAfterPinRequestCancelsPendingStreamingFollow() {
        // A streaming delta requested a pin (onNewestChanged returned true), then the user grabbed the
        // list before the pin executed: the actual pin must be skipped and later deltas must not pin.
        val controller = ScrollFollowController()
        assertTrue(controller.onNewestChanged("assistant:a1:1:1:COMPLETE:true"))

        controller.onUserDragStart()
        assertFalse(controller.shouldPerformPin())
        controller.onScrollStarted()
        assertFalse(controller.onNewestChanged("assistant:a1:2:2:COMPLETE:true"))

        controller.onUserDragStop()
        controller.onScrollStopped(atBottom = false)
        assertFalse(controller.following)
        assertFalse(controller.onNewestChanged("assistant:a1:3:3:COMPLETE:true"))
    }

    @Test
    fun spuriousAtBottomStopWhileFingerIsDownCannotResurrectFollowing() {
        val controller = ScrollFollowController()
        assertTrue(controller.onNewestChanged("assistant:a1:1:1:COMPLETE:true"))
        controller.onUserDragStart()
        assertFalse(controller.following)
        // A stop event arriving while the finger is still down (e.g. a cancelled pin) is ignored.
        controller.onScrollStopped(atBottom = true)
        assertFalse(controller.following)
        assertFalse(controller.shouldPerformPin())
        controller.onUserDragStop()
        controller.onScrollStopped(atBottom = false)
        assertFalse(controller.following)
        assertFalse(controller.onNewestChanged("assistant:a1:2:2:COMPLETE:true"))
    }

    @Test
    fun dragStopWhileFlingingWaitsForTheFinalScrollStopToSettle() {
        val controller = ScrollFollowController()
        assertTrue(controller.onNewestChanged("user:u1:false:3"))
        controller.onUserDragStart()
        controller.onScrollStarted()
        controller.onUserDragStop()
        // Fling still running: following is already false and pending keeps pinning off.
        assertFalse(controller.following)
        assertFalse(controller.shouldPerformPin())
        assertFalse(controller.onNewestChanged("assistant:a1:1:1:COMPLETE:true"))
        controller.onScrollStopped(atBottom = false)
        assertFalse(controller.following)
        assertFalse(controller.onNewestChanged("assistant:a1:2:2:COMPLETE:true"))
    }

    @Test
    fun dragStoppingAtTheBottomResumesFollowingForNextDelta() {
        val controller = ScrollFollowController()
        assertTrue(controller.onNewestChanged("user:u1:false:3"))
        controller.onUserDragStart()
        assertFalse(controller.following)
        controller.onScrollStarted()
        controller.onUserDragStop()
        controller.onScrollStopped(atBottom = true)
        assertTrue(controller.following)
        assertTrue(controller.shouldPerformPin())
        assertTrue(controller.onNewestChanged("assistant:a1:1:1:COMPLETE:true"))
    }

    @Test
    fun userScrollingBackToBottomAfterLeavingVisiblyResumesFollowingOnlyAtStop() {
        val controller = ScrollFollowController()
        assertTrue(controller.onNewestChanged("assistant:a1:1:1:COMPLETE:true"))
        controller.onUserDragStart()
        controller.onScrollStarted()
        controller.onUserDragStop()
        controller.onScrollStopped(atBottom = false)
        assertFalse(controller.following)

        // User grabs the list again and drags back down: still not following while moving.
        controller.onUserDragStart()
        controller.onScrollStarted()
        assertFalse(controller.following)
        assertFalse(controller.onNewestChanged("assistant:a1:2:2:COMPLETE:true"))
        controller.onUserDragStop()
        // Not settled yet (still flinging / not reported): following remains off.
        assertFalse(controller.following)
        controller.onScrollStopped(atBottom = true)
        assertTrue(controller.following)
        assertTrue(controller.onNewestChanged("assistant:a1:3:3:COMPLETE:true"))
    }

    @Test
    fun nonDragUserScrollAlsoStopsFollowingUntilItSettles() {
        val controller = ScrollFollowController()
        assertTrue(controller.onNewestChanged("assistant:a1:1:1:COMPLETE:true"))
        controller.onScrollStarted()
        assertFalse(controller.following)
        assertFalse(controller.onNewestChanged("assistant:a1:2:2:COMPLETE:true"))
        controller.onScrollStopped(atBottom = false)
        assertFalse(controller.following)
        assertFalse(controller.onNewestChanged("assistant:a1:3:3:COMPLETE:true"))

        controller.onScrollStarted()
        controller.onScrollStopped(atBottom = true)
        assertTrue(controller.following)
        assertTrue(controller.onNewestChanged("assistant:a1:4:4:COMPLETE:true"))
    }

    @Test
    fun stopsWithoutAnyUserScrollNeverChangeFollowing() {
        val following = ScrollFollowController()
        following.onScrollStopped(atBottom = false)
        assertTrue("a stop with no user scroll in flight must not turn following off", following.following)

        val notFollowing = ScrollFollowController(initialFollowing = false)
        notFollowing.onScrollStopped(atBottom = true)
        assertFalse("a stop with no user scroll in flight must not turn following on", notFollowing.following)
        assertFalse(notFollowing.onNewestChanged("assistant:a1:1:1:COMPLETE:true"))
    }

    @Test
    fun sendIntentResumesFollowingAndClearsPendingUserScroll() {
        val controller = ScrollFollowController()
        assertTrue(controller.onNewestChanged("user:u1:false:3"))
        controller.onUserDragStart()
        controller.onScrollStarted()
        controller.onUserDragStop()
        assertFalse(controller.following)
        assertFalse(controller.shouldPerformPin())

        controller.requestFollowBottom()
        assertTrue(controller.following)
        assertTrue(controller.shouldPerformPin())
        assertTrue(controller.onNewestChanged("user:u2:false:3"))
    }

    @Test
    fun sendWhileFingerIsDownStillWaitsForGestureToEnd() {
        val controller = ScrollFollowController()
        assertTrue(controller.onNewestChanged("user:u1:false:3"))
        controller.onUserDragStart()
        controller.onScrollStarted()
        controller.requestFollowBottom()
        assertTrue(controller.following)
        assertFalse("must not pin while the finger is still down", controller.shouldPerformPin())
        assertFalse(controller.onNewestChanged("user:u2:false:3"))
        controller.onUserDragStop()
        controller.onScrollStopped(atBottom = true)
        assertTrue(controller.following)
        assertTrue(controller.onNewestChanged("assistant:a1:1:1:COMPLETE:true"))
    }

    @Test
    fun pinIsSkippedWhileUserGestureOrPendingScrollIsActive() {
        val controller = ScrollFollowController()
        assertTrue(controller.onNewestChanged("assistant:a1:1:1:COMPLETE:true"))

        controller.onUserDragStart()
        assertFalse(controller.shouldPerformPin())
        assertFalse(controller.onNewestChanged("assistant:a1:2:2:COMPLETE:true"))
        controller.onScrollStarted()
        controller.onUserDragStop()
        assertFalse("pending scroll still blocks pinning", controller.shouldPerformPin())

        controller.onScrollStopped(atBottom = true)
        assertTrue(controller.shouldPerformPin())
        assertTrue(controller.following)
        assertTrue(controller.onNewestChanged("assistant:a1:3:3:COMPLETE:true"))
    }

    @Test
    fun atBottomHelperRequiresFirstItemAtOffsetZero() {
        assertTrue(isListAtBottom(firstVisibleItemIndex = 0, firstVisibleItemScrollOffset = 0))
        assertTrue(isListAtBottom(firstVisibleItemIndex = 0, firstVisibleItemScrollOffset = 2))
        assertFalse(isListAtBottom(firstVisibleItemIndex = 0, firstVisibleItemScrollOffset = 3))
        assertTrue(isListAtBottom(firstVisibleItemIndex = 0, firstVisibleItemScrollOffset = 5, tolerancePx = 8))
        assertFalse(isListAtBottom(firstVisibleItemIndex = 1, firstVisibleItemScrollOffset = 0))
    }

    @Test
    fun newestSignatureIgnoresPrependingOlderItems() {
        val newest = TimelineItem.AssistantMessage(
            id = "a1",
            content = "hello",
            timestamp = 2_000L,
            status = MessageStatus.COMPLETE,
            streaming = false,
        )
        val withoutOlder = listOf(user(content = "hi", timestamp = 1_000L), newest)
        val withOlder = listOf(assistant(id = "a0", content = "older", timestamp = 500L)) + withoutOlder
        val expected = newestTimelineSignature(withoutOlder)
        assertEquals(expected, newestTimelineSignature(withOlder))
        assertEquals("", newestTimelineSignature(emptyList()))
    }

    @Test
    fun newestSignatureChangesForStreamingStatusAndPendingUpdates() {
        val base = TimelineItem.AssistantMessage(
            id = "a1",
            content = "he",
            timestamp = 1_000L,
            status = MessageStatus.COMPLETE,
            streaming = true,
        )
        val grown = base.copy(content = "hello")
        val finished = grown.copy(streaming = false)
        val failed = grown.copy(status = MessageStatus.FAILED)
        assertNotEquals(newestTimelineSignature(listOf(base)), newestTimelineSignature(listOf(grown)))
        assertNotEquals(newestTimelineSignature(listOf(grown)), newestTimelineSignature(listOf(finished)))
        assertNotEquals(newestTimelineSignature(listOf(grown)), newestTimelineSignature(listOf(failed)))
        assertEquals(newestTimelineSignature(listOf(grown)), newestTimelineSignature(listOf(grown)))

        val pendingUser = user(id = "u1", content = "hi").copy(pending = true)
        val sentUser = pendingUser.copy(pending = false)
        assertNotEquals(newestTimelineSignature(listOf(pendingUser)), newestTimelineSignature(listOf(sentUser)))

        val tool = TimelineItem.ToolActivity(id = "t1", name = "read_file", title = "读取文件", status = ToolStatus.STARTED, summary = null, timestamp = 1_000L)
        val toolDone = tool.copy(status = ToolStatus.COMPLETED, summary = "已读取 3 个文件")
        assertNotEquals(newestTimelineSignature(listOf(tool)), newestTimelineSignature(listOf(toolDone)))

        val notice = TimelineItem.Notice(id = "n1", text = "提示", timestamp = 1_000L)
        assertNotEquals(newestTimelineSignature(listOf(notice)), newestTimelineSignature(listOf(notice.copy(text = "提示更新"))))
    }
}
