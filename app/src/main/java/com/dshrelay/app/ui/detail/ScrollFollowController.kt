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
 * - Only user-influenced scrolls change following. A user drag is reported explicitly via
 *   [onUserDragStart]/[onUserDragStop]; programmatic scrolls (our own pin, the keyboard jump) never
 *   change following.
 * - A scroll that stops outside a programmatic window is calibrated from the actual position, so a
 *   user gesture that starts inside a programmatic window is still honoured.
 * - While a user gesture or a user scroll is pending, [onNewestChanged] never asks to pin.
 * - Tapping send is explicit intent and always re-enables following.
 */
class ScrollFollowController(initialFollowing: Boolean = true) {

    var following: Boolean = initialFollowing
        private set

    private var lastSignature: String = ""
    private var programmaticScrolls: Int = 0
    private var dragActive: Boolean = false
    private var userScrollPending: Boolean = false

    val isProgrammaticScroll: Boolean get() = programmaticScrolls > 0
    val isUserGestureActive: Boolean get() = dragActive

    /** True when a pin may run right now: following and no user gesture / user scroll in flight. */
    fun shouldPerformPin(): Boolean = following && !dragActive && !userScrollPending

    /** Report the newest-item signature; returns true when the caller should pin to the newest item. */
    fun onNewestChanged(signature: String): Boolean {
        if (signature == lastSignature) return false
        lastSignature = signature
        // While the user is touching/scrolling the list, never yank it back to the bottom.
        return signature.isNotEmpty() && shouldPerformPin()
    }

    /** A real user drag started (from interactionSource DragInteraction.Start). */
    fun onUserDragStart() {
        dragActive = true
        userScrollPending = true
    }

    /** The user's finger lifted; a fling may still be settling (see [onScrollStopped]). */
    fun onUserDragStop() {
        dragActive = false
    }

    /** The list started scrolling. */
    fun onScrollStarted() {
        if (!isProgrammaticScroll || dragActive) userScrollPending = true
    }

    /**
     * The list stopped scrolling. A pure programmatic scroll (not accompanied by a user gesture or
     * pending user scroll) leaves [following] untouched; anything else settles from the real position.
     */
    fun onScrollStopped(atBottom: Boolean, programmatic: Boolean = isProgrammaticScroll) {
        if (dragActive) {
            userScrollPending = true
            return
        }
        if (programmatic && !userScrollPending) return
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
