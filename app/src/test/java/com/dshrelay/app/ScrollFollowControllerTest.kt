package com.dshrelay.app

import com.dshrelay.app.ui.detail.ScrollFollowController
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
    fun userScrollAwayDisablesFollowingAndReturningToBottomResumesIt() {
        val controller = ScrollFollowController()
        assertTrue(controller.onNewestChanged("assistant:a1:1:1:COMPLETE:true"))

        controller.onScrollStarted()
        controller.onScrollStopped(atBottom = false)
        assertFalse(controller.following)
        assertFalse(controller.onNewestChanged("assistant:a1:2:2:COMPLETE:true"))
        assertFalse(controller.onNewestChanged("assistant:a1:3:3:COMPLETE:true"))

        controller.onScrollStarted()
        controller.onScrollStopped(atBottom = true)
        assertTrue(controller.following)
        assertTrue(controller.onNewestChanged("assistant:a1:4:4:COMPLETE:true"))
    }

    @Test
    fun programmaticScrollsNeverToggleFollowing() {
        val controller = ScrollFollowController()
        assertTrue(controller.onNewestChanged("user:u1:false:3"))

        controller.beginProgrammaticScroll()
        assertTrue(controller.isProgrammaticScroll)
        controller.onScrollStarted()
        controller.onScrollStopped(atBottom = false)
        assertTrue(controller.following)
        controller.endProgrammaticScroll()
        assertFalse(controller.isProgrammaticScroll)

        // A real user scroll afterwards still turns following off.
        controller.onScrollStarted()
        controller.onScrollStopped(atBottom = false)
        assertFalse(controller.following)
    }

    @Test
    fun pureProgrammaticScrollEndingAtBottomKeepsFollowing() {
        val controller = ScrollFollowController()
        assertTrue(controller.onNewestChanged("user:u1:false:3"))
        controller.beginProgrammaticScroll()
        controller.onScrollStarted()
        controller.endProgrammaticScroll()
        controller.onScrollStopped(atBottom = true)
        assertTrue(controller.following)
        assertTrue(controller.onNewestChanged("assistant:a1:1:1:COMPLETE:true"))
    }

    @Test
    fun nestedProgrammaticScrollsCountDownSafely() {
        val controller = ScrollFollowController()
        controller.beginProgrammaticScroll()
        controller.beginProgrammaticScroll()
        controller.endProgrammaticScroll()
        assertTrue(controller.isProgrammaticScroll)
        controller.endProgrammaticScroll()
        assertFalse(controller.isProgrammaticScroll)
        controller.endProgrammaticScroll()
        assertFalse(controller.isProgrammaticScroll)
    }

    @Test
    fun scrollStopOutsideProgrammaticWindowCalibratesFromActualPosition() {
        val away = ScrollFollowController()
        away.onScrollStopped(atBottom = false)
        assertFalse(away.following)
        assertFalse(away.shouldPerformPin())
        assertFalse(away.onNewestChanged("assistant:a1:1:1:COMPLETE:true"))

        val back = ScrollFollowController(initialFollowing = false)
        back.onScrollStopped(atBottom = true)
        assertTrue(back.following)
        assertTrue(back.onNewestChanged("assistant:a1:1:1:COMPLETE:true"))
    }

    @Test
    fun sendIntentResumesFollowingAndClearsPendingUserScroll() {
        val controller = ScrollFollowController()
        assertTrue(controller.onNewestChanged("user:u1:false:3"))
        controller.onScrollStarted() // a stale user scroll is still settling when the user taps send
        assertFalse(controller.shouldPerformPin())

        controller.requestFollowBottom()
        assertTrue(controller.following)
        assertTrue(controller.shouldPerformPin())
        assertTrue(controller.onNewestChanged("user:u2:false:3"))
    }

    @Test
    fun userDragInsideProgrammaticWindowIsHonoured() {
        // Reviewer race: pin started -> user starts dragging inside the programmatic window -> pin ends ->
        // user releases away from the bottom. Following must settle to false and later deltas must not pin.
        val controller = ScrollFollowController()
        assertTrue(controller.onNewestChanged("assistant:a1:1:1:COMPLETE:true"))

        controller.beginProgrammaticScroll()
        controller.onUserDragStart()
        controller.onScrollStarted()
        controller.endProgrammaticScroll()
        controller.onUserDragStop()
        controller.onScrollStopped(atBottom = false)

        assertFalse(controller.following)
        assertFalse(controller.shouldPerformPin())
        assertFalse(controller.onNewestChanged("assistant:a1:2:2:COMPLETE:true"))
        assertFalse(controller.onNewestChanged("assistant:a1:3:3:COMPLETE:true"))

        // The user scrolls back to the bottom: the next delta follows again.
        controller.onUserDragStart()
        controller.onScrollStarted()
        controller.onUserDragStop()
        controller.onScrollStopped(atBottom = true)
        assertTrue(controller.following)
        assertTrue(controller.onNewestChanged("assistant:a1:4:4:COMPLETE:true"))
    }

    @Test
    fun userDragInsideProgrammaticWindowEndingAtBottomKeepsFollowing() {
        val controller = ScrollFollowController()
        assertTrue(controller.onNewestChanged("user:u1:false:3"))
        controller.beginProgrammaticScroll()
        controller.onUserDragStart()
        controller.onScrollStarted()
        controller.endProgrammaticScroll()
        controller.onUserDragStop()
        controller.onScrollStopped(atBottom = true)
        assertTrue(controller.following)
        assertTrue(controller.onNewestChanged("assistant:a1:1:1:COMPLETE:true"))
    }

    @Test
    fun scrollStoppingAfterProgrammaticWindowSettlesFromActualPosition() {
        // Even without an explicit drag event, a scroll that stops outside the programmatic window
        // is calibrated from the real position, so a user gesture hidden in the window still wins.
        val controller = ScrollFollowController()
        assertTrue(controller.onNewestChanged("assistant:a1:1:1:COMPLETE:true"))
        controller.beginProgrammaticScroll()
        controller.onScrollStarted()
        controller.endProgrammaticScroll()
        controller.onScrollStopped(atBottom = false)
        assertFalse(controller.following)
        assertFalse(controller.onNewestChanged("assistant:a1:2:2:COMPLETE:true"))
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
        assertFalse("fling/pending scroll still blocks pinning", controller.shouldPerformPin())

        controller.onScrollStopped(atBottom = true)
        assertTrue(controller.shouldPerformPin())
        assertTrue(controller.following)
        assertTrue(controller.onNewestChanged("assistant:a1:3:3:COMPLETE:true"))
    }

    @Test
    fun newContentWhileUserIsScrollingDoesNotPin() {
        val controller = ScrollFollowController()
        assertTrue(controller.onNewestChanged("assistant:a1:1:1:COMPLETE:true"))
        controller.onScrollStarted()
        // Finger is still down / fling still running: skip pinning even though following was true.
        assertFalse(controller.onNewestChanged("assistant:a1:2:2:COMPLETE:true"))
        controller.onScrollStopped(atBottom = true)
        assertTrue(controller.following)
        assertTrue(controller.onNewestChanged("assistant:a1:3:3:COMPLETE:true"))

        controller.onScrollStarted()
        assertFalse(controller.onNewestChanged("assistant:a1:4:4:COMPLETE:true"))
        controller.onScrollStopped(atBottom = false)
        assertFalse(controller.following)
        assertFalse(controller.onNewestChanged("assistant:a1:5:5:COMPLETE:true"))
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
