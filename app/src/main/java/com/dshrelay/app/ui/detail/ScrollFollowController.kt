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

/**
 * Pure decision logic for "follow the newest message" in the reverse-layout timeline.
 *
 * - Following starts enabled: the first loaded page and every appended/streamed item pin to the bottom.
 * - A user-initiated scroll away from the bottom disables following; scrolling back to the bottom re-enables it.
 * - Programmatic scrolls (our own pin or the keyboard-driven jump) never change the following state.
 * - Tapping send is explicit intent and always re-enables following.
 *
 * The Compose layer feeds scroll/data events into this controller and performs the actual scroll; keeping
 * the decisions here makes the tricky "was the user at the bottom before the new item arrived" case unit-testable.
 */
class ScrollFollowController(initialFollowing: Boolean = true) {

    var following: Boolean = initialFollowing
        private set

    private var lastSignature: String = ""
    private var programmaticScrolls: Int = 0
    private var userScrollPending: Boolean = false

    val isProgrammaticScroll: Boolean get() = programmaticScrolls > 0

    /** Report the newest-item signature; returns true when the caller should pin to the newest item. */
    fun onNewestChanged(signature: String): Boolean {
        if (signature == lastSignature) return false
        lastSignature = signature
        // While the user is actively scrolling, never yank the list back to the bottom.
        return signature.isNotEmpty() && following && !userScrollPending
    }

    /** The list started scrolling; only a non-programmatic scroll counts as user intent. */
    fun onScrollStarted() {
        if (!isProgrammaticScroll) userScrollPending = true
    }

    /** The list stopped scrolling; settle the following state from whether the user ended at the bottom. */
    fun onScrollStopped(atBottom: Boolean) {
        if (!userScrollPending) return
        userScrollPending = false
        following = atBottom
    }

    fun beginProgrammaticScroll() {
        programmaticScrolls += 1
    }

    fun endProgrammaticScroll() {
        programmaticScrolls = (programmaticScrolls - 1).coerceAtLeast(0)
    }

    /** Explicit user intent (tapping send): always follow the newest item again. */
    fun requestFollowBottom() {
        following = true
        userScrollPending = false
    }
}
