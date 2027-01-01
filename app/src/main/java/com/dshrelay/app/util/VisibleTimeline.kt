package com.dshrelay.app.util

import com.dshrelay.core.data.TimelineItem

/**
 * Items that should be rendered in the session timeline.
 *
 * Real DSH histories contain assistant messages that only carry tool calls (empty body). The
 * plugin maps them to empty-content messages; showing them would produce blank "DSH" cards between
 * tool rows. Streaming assistant messages are always kept so the typing placeholder/cursor remains
 * visible, and failed/cancelled empty messages are dropped too (the model carries no separate error
 * copy). Every other item type is always visible.
 */
object VisibleTimeline {
    fun isVisible(item: TimelineItem): Boolean = when (item) {
        is TimelineItem.AssistantMessage -> item.streaming || item.content.isNotBlank()
        else -> true
    }

    /** Filters in original chronological order. Indices used by the list/scroll logic must use this result. */
    fun visible(items: List<TimelineItem>): List<TimelineItem> = items.filter(::isVisible)
}
