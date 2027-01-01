package com.dshrelay.app.ui.detail

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.dshrelay.app.AppViewModel
import com.dshrelay.app.R
import com.dshrelay.app.ui.components.CircleIconButton
import com.dshrelay.app.ui.components.ConnectionBannerView
import com.dshrelay.app.ui.components.DshIcon
import com.dshrelay.app.ui.components.DshMessageBar
import com.dshrelay.app.ui.components.EmptyState
import com.dshrelay.app.ui.components.ErrorState
import com.dshrelay.app.ui.components.LoadingState
import com.dshrelay.app.ui.components.StatusDot
import com.dshrelay.app.ui.components.dshShadow
import com.dshrelay.app.ui.theme.DshElevation
import com.dshrelay.app.ui.theme.DshTheme
import com.dshrelay.app.util.SessionUi
import com.dshrelay.app.util.TimeFormat
import com.dshrelay.app.util.VisibleTimeline
import com.dshrelay.core.data.ConnectionState
import com.dshrelay.core.data.MessageStatus
import com.dshrelay.core.data.RelayRepository
import com.dshrelay.core.data.SessionDetail
import com.dshrelay.core.data.SessionStatus
import com.dshrelay.core.data.TimelineItem
import com.dshrelay.core.data.ToolStatus
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged

private class DetailStoreOwner : ViewModelStoreOwner {
    override val viewModelStore: ViewModelStore = ViewModelStore()
}

@Composable
private fun rememberSessionDetailViewModel(repository: RelayRepository, sessionId: String): SessionDetailViewModel {
    val owner = remember(sessionId) { DetailStoreOwner() }
    DisposableEffect(owner) {
        onDispose { owner.viewModelStore.clear() }
    }
    return viewModel(
        viewModelStoreOwner = owner,
        key = "detail-$sessionId",
        factory = viewModelFactory {
            initializer { SessionDetailViewModel(repository, sessionId) }
        },
    )
}

/** Session detail: timeline + composer with model / reasoning / team sheets. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SessionDetailScreen(
    appViewModel: AppViewModel,
    repository: RelayRepository,
    sessionId: String,
    onBack: () -> Unit,
) {
    val viewModel = rememberSessionDetailViewModel(repository, sessionId)
    val colors = DshTheme.colors

    val detail by viewModel.detail.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val options by viewModel.options.collectAsStateWithLifecycle()
    val connection by viewModel.connection.collectAsStateWithLifecycle()
    val draft by viewModel.draft.collectAsStateWithLifecycle()
    val expanded by viewModel.expanded.collectAsStateWithLifecycle()
    val overlay by viewModel.overlay.collectAsStateWithLifecycle()
    val sending by viewModel.sending.collectAsStateWithLifecycle()
    val cancelling by viewModel.cancelling.collectAsStateWithLifecycle()
    val loadingOlder by viewModel.loadingOlder.collectAsStateWithLifecycle()
    val updatingSettings by viewModel.updatingSettings.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val expandedTools by viewModel.expandedTools.collectAsStateWithLifecycle()
    val reconnecting by appViewModel.reconnecting.collectAsStateWithLifecycle()

    val connected = connection is ConnectionState.Connected
    val listState = rememberLazyListState()
    val inputFocus = remember { FocusRequester() }
    val overlayFocus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val latestDetail by rememberUpdatedState(detail)
    val followController = remember { ScrollFollowController() }
    var sendPinRequest by remember { mutableIntStateOf(0) }
    val now = remember { System.currentTimeMillis() }
    // Every list/index/scroll computation below uses this filtered timeline (empty non-streaming
    // assistant messages are hidden), so keys, dividers and pin counts never get out of sync.
    val visibleItems = remember(detail.items) { VisibleTimeline.visible(detail.items) }

    BackHandler {
        when {
            overlay != ComposerOverlay.NONE -> viewModel.closeOverlay()
            expanded -> viewModel.collapse()
            else -> onBack()
        }
    }

    LaunchedEffect(overlay) {
        if (overlay != ComposerOverlay.NONE) {
            keyboard?.hide()
            focusManager.clearFocus()
            delay(60)
            runCatching { overlayFocus.requestFocus() }
        }
    }

    LaunchedEffect(expanded) {
        if (expanded && overlay == ComposerOverlay.NONE) {
            delay(80)
            runCatching { inputFocus.requestFocus() }
        }
    }

    // Pin to the newest item (reverseLayout index 0) after the list has laid out new data. The signature only
    // tracks the newest item, so prepending older pages ("加载更早") never jumps the viewport to the bottom.
    LaunchedEffect(listState, followController) {
        snapshotFlow { newestTimelineSignature(VisibleTimeline.visible(latestDetail.items)) }
            .distinctUntilChanged()
            .collect { signature ->
                if (followController.onNewestChanged(signature)) {
                    pinToNewest(listState, followController, expectedItemCount = latestDetail.expectedVisibleItemCount())
                }
            }
    }

    // Real user gestures are reported through interactionSource: touching the timeline stops following
    // immediately, even if a pin for a streaming delta was scheduled in the same frame.
    LaunchedEffect(listState, followController) {
        listState.interactionSource.interactions.collect { interaction ->
            when (interaction) {
                is DragInteraction.Start -> followController.onUserDragStart()
                is DragInteraction.Stop, is DragInteraction.Cancel -> {
                    followController.onUserDragStop()
                    if (!listState.isScrollInProgress) {
                        val atBottom = isListAtBottom(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset)
                        followController.onScrollStopped(atBottom = atBottom)
                    }
                }
            }
        }
    }

    // Any scroll observed here is user-driven (pins use requestScrollToItem and never start a scroll
    // session). Wait one frame after scrolling stops so the final layout position is stable before
    // deciding whether the user actually returned to the bottom.
    LaunchedEffect(listState, followController) {
        snapshotFlow { listState.isScrollInProgress }
            .distinctUntilChanged()
            .collect { scrolling ->
                if (scrolling) {
                    followController.onScrollStarted()
                } else {
                    withFrameNanos { }
                    if (!listState.isScrollInProgress) {
                        val atBottom = isListAtBottom(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset)
                        followController.onScrollStopped(atBottom = atBottom)
                    }
                }
            }
    }

    // Tapping send is explicit intent: pin to the newest item even if the user had scrolled up earlier.
    LaunchedEffect(sendPinRequest, listState, followController) {
        if (sendPinRequest > 0) {
            pinToNewest(listState, followController, expectedItemCount = latestDetail.expectedVisibleItemCount())
        }
    }

    val imeVisible = WindowInsets.isImeVisible
    LaunchedEffect(imeVisible, listState, followController) {
        if (imeVisible) {
            followController.requestFollowBottom()
            withFrameNanos { }
            if (!followController.isUserGestureActive && !listState.isScrollInProgress) {
                runCatching { listState.requestScrollToItem(0) }
            }
        }
    }

    val onVoiceClick: () -> Unit = { viewModel.showMessage("语音输入暂未开放，后续版本支持。") }
    val onPlusClick: () -> Unit = { viewModel.showMessage("添加附件暂未开放，后续版本支持。") }
    val onSendClick: () -> Unit = {
        followController.requestFollowBottom()
        sendPinRequest += 1
        viewModel.send()
    }

    Box(Modifier.fillMaxSize().background(colors.canvas)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)),
        ) {
            DetailTopBar(detail = detail, onBack = onBack)
            ConnectionBannerView(
                connection = connection,
                onRetry = appViewModel::retryConnection,
                retrying = reconnecting,
            )
            val pendingAction = detail.pendingAction
            if (!pendingAction.isNullOrBlank()) {
                PendingActionBanner(pendingAction)
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                TimelineContent(
                    detail = detail,
                    visibleItems = visibleItems,
                    listState = listState,
                    expandedTools = expandedTools,
                    loadingOlder = loadingOlder,
                    now = now,
                    onLoadOlder = viewModel::loadOlder,
                    onToggleTool = viewModel::toggleTool,
                    onRetryLoad = viewModel::retryLoad,
                )
            }
            if (detail.running) {
                StopBar(cancelling = cancelling, onStop = viewModel::cancelTurn)
            }
            if (!expanded) {
                CollapsedComposer(
                    placeholder = if (detail.items.isEmpty()) "给 DSH 发消息…" else "继续对话…",
                    onClick = viewModel::expand,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                )
            } else {
                ExpandedComposer(
                    draft = draft,
                    onDraftChange = viewModel::onDraftChange,
                    onSend = onSendClick,
                    sending = sending,
                    connected = connected,
                    options = options,
                    settings = settings,
                    onModelClick = viewModel::openSelector,
                    onVoiceClick = onVoiceClick,
                    onPlusClick = onPlusClick,
                    focusRequester = inputFocus,
                    modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 4.dp, bottom = 8.dp),
                )
            }
        }

        when (overlay) {
            ComposerOverlay.SELECTOR -> SelectorOverlay(
                options = options,
                settings = settings,
                onDismiss = viewModel::closeOverlay,
                onModelsClick = viewModel::openModels,
                onReasoningClick = viewModel::openReasoning,
                onTeamClick = viewModel::openTeam,
                focusRequester = overlayFocus,
            ) {
                ExpandedComposer(
                    draft = draft,
                    onDraftChange = viewModel::onDraftChange,
                    onSend = onSendClick,
                    sending = sending,
                    connected = connected,
                    options = options,
                    settings = settings,
                    onModelClick = viewModel::openSelector,
                    onVoiceClick = onVoiceClick,
                    onPlusClick = onPlusClick,
                    interactive = false,
                )
            }
            ComposerOverlay.MODELS -> SheetOverlay(
                onDismiss = viewModel::closeOverlay,
                focusRequester = overlayFocus,
            ) {
                ModelSheet(
                    options = options,
                    settings = settings,
                    updating = updatingSettings,
                    onDismiss = viewModel::closeOverlay,
                    onSelect = viewModel::selectModel,
                )
            }
            ComposerOverlay.REASONING -> SheetOverlay(
                onDismiss = viewModel::closeOverlay,
                focusRequester = overlayFocus,
            ) {
                ReasoningSheet(
                    options = options,
                    settings = settings,
                    updating = updatingSettings,
                    onDismiss = viewModel::closeOverlay,
                    onSelect = viewModel::selectReasoning,
                )
            }
            ComposerOverlay.TEAM -> SheetOverlay(
                onDismiss = viewModel::closeOverlay,
                focusRequester = overlayFocus,
            ) {
                TeamSheet(
                    options = options,
                    settings = settings,
                    updating = updatingSettings,
                    onDismiss = viewModel::closeOverlay,
                    onToggleEnabled = viewModel::setTeamEnabled,
                    onParallelChange = viewModel::setTeamParallel,
                )
            }
            ComposerOverlay.NONE -> Unit
        }

        DshMessageBar(
            message = message?.text,
            messageId = message?.id,
            onDismiss = viewModel::dismissMessage,
            modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 8.dp),
        )
    }
}

private fun SessionDetail.expectedVisibleItemCount(): Int =
    VisibleTimeline.visible(items).size + if (hasMoreBefore) 1 else 0

/**
 * Jump to the newest item after the LazyColumn has applied the new data. Waiting for layoutInfo to
 * report the expected item count avoids scrolling against the previous item list (the original bug).
 * [LazyListState.requestScrollToItem] only changes the scroll position for the next measure: it does not
 * start a scroll session, so it cannot be cancelled mid-flight by a user gesture nor be mistaken for
 * user input. The pin is skipped entirely while the user is touching/flinging or following is off.
 */
private suspend fun pinToNewest(
    listState: LazyListState,
    controller: ScrollFollowController,
    expectedItemCount: Int,
) {
    var frames = 0
    while (listState.layoutInfo.totalItemsCount < expectedItemCount && frames < MAX_PIN_WAIT_FRAMES) {
        withFrameNanos { }
        frames += 1
    }
    withFrameNanos { }
    if (!controller.shouldPerformPin() || listState.isScrollInProgress) {
        return
    }
    runCatching { listState.requestScrollToItem(0) }
}

private const val MAX_PIN_WAIT_FRAMES = 10

@Composable
private fun DetailTopBar(detail: SessionDetail, onBack: () -> Unit) {
    val colors = DshTheme.colors
    val type = DshTheme.typography
    val title = detail.session?.title?.takeIf { it.isNotBlank() } ?: "会话"
    val subtitle = SessionUi.detailSubtitle(
        workspaceName = detail.session?.workspaceName,
        status = detail.session?.status ?: SessionStatus.UNKNOWN,
        running = detail.running,
    )
    Box(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 8.dp).heightIn(min = 56.dp)) {
        Column(
            modifier = Modifier.align(Alignment.Center).fillMaxWidth().padding(horizontal = 80.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = title,
                style = type.nav,
                color = colors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = type.caption,
                color = colors.ink2,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
        CircleIconButton(
            icon = R.drawable.ic_chevron_left,
            contentDescription = "返回",
            onClick = onBack,
            iconSize = 20.dp,
            modifier = Modifier.align(Alignment.CenterStart).padding(start = 24.dp),
        )
    }
}

@Composable
private fun PendingActionBanner(action: String) {
    val colors = DshTheme.colors
    val type = DshTheme.typography
    val what = when (action.lowercase()) {
        "approval" -> "等待你在电脑端批准操作"
        "question" -> "等待你在电脑端回答问题"
        else -> "等待你在电脑端处理"
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(colors.subtle)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DshIcon(R.drawable.ic_info, contentDescription = null, tint = colors.ink2, size = 18.dp)
        Spacer(Modifier.width(10.dp))
        Text(
            text = "${what}：请在电脑上的 DSH 中完成，处理后这里会自动同步。",
            style = type.caption,
            color = colors.ink2,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun StopBar(cancelling: Boolean, onStop: () -> Unit) {
    val colors = DshTheme.colors
    val type = DshTheme.typography
    val shape = RoundedCornerShape(18.dp)
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.End,
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = 36.dp)
                .dshShadow(shape, DshElevation.soft)
                .background(colors.card, shape)
                .clip(shape)
                .clickable(enabled = !cancelling, role = Role.Button, onClickLabel = "停止当前任务", onClick = onStop)
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (cancelling) {
                CircularProgressIndicator(Modifier.size(14.dp), color = colors.ink, strokeWidth = 2.dp)
            } else {
                DshIcon(R.drawable.ic_pause, contentDescription = null, tint = colors.ink, size = 14.dp)
            }
            Spacer(Modifier.width(6.dp))
            Text("停止", style = type.meta.copy(fontWeight = FontWeight.Medium), color = colors.ink)
        }
    }
}

@Composable
private fun TimelineContent(
    detail: SessionDetail,
    visibleItems: List<TimelineItem>,
    listState: LazyListState,
    expandedTools: Set<String>,
    loadingOlder: Boolean,
    now: Long,
    onLoadOlder: () -> Unit,
    onToggleTool: (String) -> Unit,
    onRetryLoad: () -> Unit,
) {
    val colors = DshTheme.colors
    val type = DshTheme.typography
    val hasAnyItems = visibleItems.isNotEmpty() || detail.hasMoreBefore
    val loadError = detail.error

    when {
        detail.items.isEmpty() && !loadError.isNullOrBlank() -> ErrorState(
            title = "会话加载失败",
            detail = loadError,
            onRetry = onRetryLoad,
            modifier = Modifier.fillMaxSize(),
        )
        detail.items.isEmpty() && detail.loading -> LoadingState("正在加载会话…", Modifier.fillMaxSize())
        !hasAnyItems -> EmptyState(
            title = "还没有消息",
            description = "在下方输入框给 DSH 发第一条消息，开始这段对话。",
            modifier = Modifier.fillMaxSize(),
        )
        else -> {
            val latestUserIndex = remember(visibleItems) { visibleItems.indexOfLast { it is TimelineItem.UserMessage } }
            val reversed = visibleItems.asReversed()
            LazyColumn(
                state = listState,
                reverseLayout = true,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 8.dp, bottom = 8.dp),
            ) {
                itemsIndexed(
                    items = reversed,
                    key = { _, item -> item.id },
                    contentType = { _, item -> timelineContentType(item) },
                ) { index, item ->
                    val chronoIndex = visibleItems.lastIndex - index
                    val older = visibleItems.getOrNull(chronoIndex - 1)
                    val showDivider = item.timestamp > 0L &&
                        (older == null || item.timestamp - older.timestamp > TIMELINE_DIVIDER_GAP_MS)
                    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
                        if (showDivider) {
                            Text(
                                text = TimeFormat.dividerLabel(now, item.timestamp),
                                style = type.caption,
                                color = colors.ink3,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 12.dp),
                            )
                        }
                        TimelineItemView(
                            item = item,
                            expandedTools = expandedTools,
                            showDelivery = item is TimelineItem.UserMessage && chronoIndex == latestUserIndex,
                            onToggleTool = onToggleTool,
                        )
                        Spacer(Modifier.height(12.dp))
                    }
                }
                if (detail.hasMoreBefore) {
                    item(key = "load-older", contentType = "load_older") {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 6.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (loadingOlder) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    CircularProgressIndicator(Modifier.size(16.dp), color = colors.ink2, strokeWidth = 2.dp)
                                    Spacer(Modifier.width(8.dp))
                                    Text("正在加载更早的消息…", style = type.caption, color = colors.ink2)
                                }
                            } else {
                                Text(
                                    text = "加载更早的消息",
                                    style = type.captionMedium,
                                    color = colors.ink2,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable(role = Role.Button, onClick = onLoadOlder)
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private const val TIMELINE_DIVIDER_GAP_MS = 15 * 60 * 1000L

private fun timelineContentType(item: TimelineItem): String = when (item) {
    is TimelineItem.UserMessage -> "user"
    is TimelineItem.AssistantMessage -> "assistant"
    is TimelineItem.ToolActivity -> "tool"
    is TimelineItem.Notice -> "notice"
}

@Composable
private fun TimelineItemView(
    item: TimelineItem,
    expandedTools: Set<String>,
    showDelivery: Boolean,
    onToggleTool: (String) -> Unit,
) {
    when (item) {
        is TimelineItem.UserMessage -> UserBubble(item = item, showDelivery = showDelivery)
        is TimelineItem.AssistantMessage -> AssistantCard(item = item)
        is TimelineItem.ToolActivity -> ToolActivityCard(
            item = item,
            expanded = item.id in expandedTools,
            onToggle = { onToggleTool(item.id) },
        )
        is TimelineItem.Notice -> Text(
            text = item.text,
            style = DshTheme.typography.caption,
            color = DshTheme.colors.ink3,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        )
    }
}

@Composable
private fun UserBubble(item: TimelineItem.UserMessage, showDelivery: Boolean) {
    val colors = DshTheme.colors
    val type = DshTheme.typography
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
        Box(
            modifier = Modifier
                .widthIn(max = 292.dp)
                .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp, bottomEnd = 8.dp, bottomStart = 22.dp))
                .background(colors.ink)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Text(item.content, style = type.bubble, color = colors.onInk)
        }
        if (showDelivery) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (item.pending) "发送中…" else "已发送",
                style = type.caption,
                color = colors.placeholder,
                modifier = Modifier.padding(end = 2.dp),
            )
        }
    }
}

@Composable
private fun AssistantCard(item: TimelineItem.AssistantMessage) {
    val colors = DshTheme.colors
    val type = DshTheme.typography
    val shape = RoundedCornerShape(28.dp)
    val bodyColor = if (item.status == MessageStatus.CANCELLED) colors.ink2 else colors.ink
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .dshShadow(shape)
            .background(colors.card, shape)
            .clip(shape)
            .padding(horizontal = 16.dp, vertical = 16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier.size(24.dp).clip(CircleShape).background(colors.ink),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "D",
                    style = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold),
                    color = colors.onInk,
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = "DSH",
                style = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold),
                color = colors.ink,
            )
            Spacer(Modifier.weight(1f))
            when {
                item.status == MessageStatus.FAILED -> Text(
                    text = "回复失败",
                    style = type.captionMedium,
                    color = colors.danger,
                    maxLines = 1,
                )
                item.status == MessageStatus.CANCELLED -> Text(
                    text = "已取消",
                    style = type.captionMedium,
                    color = colors.ink3,
                    maxLines = 1,
                )
                item.streaming -> Row(verticalAlignment = Alignment.CenterVertically) {
                    StatusDot(colors.online)
                    Spacer(Modifier.width(6.dp))
                    Text("运行中", style = type.captionMedium, color = colors.ink2, maxLines = 1)
                }
            }
        }
        if (item.content.isNotEmpty() || item.streaming) {
            Spacer(Modifier.height(10.dp))
            MarkdownText(content = item.content, streaming = item.streaming, textColor = bodyColor)
        }
    }
}

@Composable
private fun ToolActivityCard(
    item: TimelineItem.ToolActivity,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    val colors = DshTheme.colors
    val type = DshTheme.typography
    val shape = RoundedCornerShape(22.dp)
    val statusLabel = when (item.status) {
        ToolStatus.STARTED -> "进行中"
        ToolStatus.COMPLETED -> "完成"
        ToolStatus.FAILED -> "失败"
    }
    val statusColor = when (item.status) {
        ToolStatus.STARTED -> colors.ink2
        ToolStatus.COMPLETED -> colors.ink3
        ToolStatus.FAILED -> colors.danger
    }
    val rotation by animateFloatAsState(targetValue = if (expanded) 180f else 0f, label = "toolChevron")
    val title = item.title.ifBlank { item.name }
    val summary = item.summary?.trim().orEmpty()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .dshShadow(shape)
            .background(colors.card, shape)
            .clip(shape)
            .clickable(
                role = Role.Button,
                onClickLabel = if (expanded) "收起工具活动" else "展开工具活动",
                onClick = onToggle,
            )
            .semantics { stateDescription = if (expanded) "已展开" else "已折叠" }
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier.size(22.dp).clip(CircleShape).background(colors.subtle),
                contentAlignment = Alignment.Center,
            ) {
                when (item.status) {
                    ToolStatus.STARTED -> CircularProgressIndicator(Modifier.size(12.dp), color = colors.ink, strokeWidth = 1.6.dp)
                    ToolStatus.COMPLETED -> DshIcon(R.drawable.ic_check, contentDescription = null, tint = colors.ink, size = 12.dp)
                    ToolStatus.FAILED -> DshIcon(R.drawable.ic_x, contentDescription = null, tint = colors.danger, size = 12.dp)
                }
            }
            Spacer(Modifier.width(10.dp))
            Text(
                text = title.ifBlank { "工具活动" },
                style = type.exec.copy(fontWeight = FontWeight.Medium),
                color = colors.ink,
                maxLines = if (expanded) 3 else 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Text(statusLabel, style = type.captionMedium, color = statusColor, maxLines = 1)
            Spacer(Modifier.width(4.dp))
            DshIcon(
                R.drawable.ic_chevron_down,
                contentDescription = null,
                tint = colors.ink3,
                size = 16.dp,
                modifier = Modifier.rotate(rotation),
            )
        }
        if (expanded) {
            Spacer(Modifier.height(8.dp))
            if (item.name.isNotBlank() && item.name != title) {
                Text("工具名：${item.name}", style = type.caption, color = colors.ink3)
            }
            Text(
                text = if (summary.isNotEmpty()) summary else "暂无更多详情",
                style = type.meta,
                color = if (summary.isNotEmpty()) colors.ink2 else colors.ink3,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}
