package com.dshrelay.app.ui.detail

import com.dshrelay.core.data.TimelineItem

/**
 * Signature of the newest (last chronologically) timeline item. It changes when a new item arrives
 * or when the streaming reply grows / changes status, but never when older pages are prepended.
 */
fun newestTimelineSignature(items: List<TimelineItem>): String {
    val last = items.lastOrNull() ?: return ""
    return when (last) {
        is TimelineItem.AssistantMessage ->
            "assistant:${last.id}:${last.content.length}:${last.content.hashCode()}:${last.status}:${last.streaming}"
        is TimelineItem.UserMessage ->
            "user:${last.id}:${last.pending}:${last.content.length}"
        is TimelineItem.ToolActivity ->
            "tool:${last.id}:${last.status}:${last.summary?.length ?: 0}:${last.summary?.hashCode() ?: 0}"
        is TimelineItem.Notice ->
            "notice:${last.id}:${last.text.length}:${last.text.hashCode()}"
    }
}

/** At-bottom check for the reverse-layout timeline: newest item (index 0) at offset 0 with tolerance. */
fun isListAtBottom(firstVisibleItemIndex: Int, firstVisibleItemScrollOffset: Int, tolerancePx: Int = 2): Boolean =
    firstVisibleItemIndex == 0 && firstVisibleItemScrollOffset <= tolerancePx

/**
 * Pure decision logic for "follow the newest message" in the reverse-layout timeline.
 *
 * Pinning uses [androidx.compose.foundation.lazy.LazyListState.requestScrollToItem], which does not start
 * a scroll session, so any scroll observed by the controller is user-driven.
 *
 * - Following starts enabled: the first loaded page and every appended/streamed item pin to the bottom.
 * - A user drag stops following immediately ([onUserDragStart]) and keeps it off while the finger is down
 *   and while the fling settles, independent of any transient at-bottom reading.
 * - Following is re-enabled only by a user-influenced scroll that has fully stopped at a stable bottom
 *   ([onScrollStopped]); programmatic pins never go through these callbacks and never change the state.
 * - While a user gesture or pending user scroll exists, [onNewestChanged] never asks to pin.
 * - Tapping send (or opening the keyboard) is explicit intent and re-enables following.
 */
class ScrollFollowController(initialFollowing: Boolean = true) {

    var following: Boolean = initialFollowing
        private set

    private var lastSignature: String = ""
    private var dragActive: Boolean = false
    private var userScrollPending: Boolean = false
    private var userScrollInFlight: Boolean = false

    val isUserGestureActive: Boolean get() = dragActive

    /** True only when a pin may run: following and no user gesture / unsettled user scroll. */
    fun shouldPerformPin(): Boolean = following && !dragActive && !userScrollPending

    /** Report the newest-item signature; returns true when the caller should pin to the newest item. */
    fun onNewestChanged(signature: String): Boolean {
        if (signature == lastSignature) return false
        lastSignature = signature
        // While the user is touching/scrolling (or a fling is settling) never pull the list back.
        return signature.isNotEmpty() && shouldPerformPin()
    }

    /** A real user drag started (interactionSource DragInteraction.Start). Stop following right away. */
    fun onUserDragStart() {
        dragActive = true
        userScrollInFlight = true
        userScrollPending = true
        following = false
    }

    /** The user's finger lifted; a fling may still be settling (see [onScrollStopped]). */
    fun onUserDragStop() {
        dragActive = false
    }

    /** The list started scrolling; in this design every observed scroll is user-driven. */
    fun onScrollStarted() {
        userScrollInFlight = true
        userScrollPending = true
        following = false
    }

    /**
     * The list fully stopped scrolling (callers must only report this once scrolling is idle and the
     * layout is stable). Only user-influenced scrolls settle here; a stop without a user scroll is ignored
     * so nothing can accidentally turn following back on.
     */
    fun onScrollStopped(atBottom: Boolean) {
        if (dragActive) {
            userScrollPending = true
            return
        }
        if (!userScrollInFlight && !userScrollPending) return
        userScrollPending = false
        userScrollInFlight = false
        following = atBottom
    }

    /** Explicit user intent (tapping send or opening the keyboard): always follow the newest item again. */
    fun requestFollowBottom() {
        following = true
        userScrollPending = false
        userScrollInFlight = false
    }
}
