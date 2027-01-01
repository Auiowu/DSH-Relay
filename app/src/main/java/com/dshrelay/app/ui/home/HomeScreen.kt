package com.dshrelay.app.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dshrelay.app.AppViewModel
import com.dshrelay.app.BuildConfig
import com.dshrelay.app.MainTab
import com.dshrelay.app.R
import com.dshrelay.app.ui.components.CircleIconButton
import com.dshrelay.app.ui.components.ConnectionBannerView
import com.dshrelay.app.ui.components.DshCard
import com.dshrelay.app.ui.components.DshDivider
import com.dshrelay.app.ui.components.DshIcon
import com.dshrelay.app.ui.components.DshMessageBar
import com.dshrelay.app.ui.components.EmptyState
import com.dshrelay.app.ui.components.LoadingState
import com.dshrelay.app.ui.components.StatusDot
import com.dshrelay.app.ui.components.TextActionButton
import com.dshrelay.app.ui.components.dshShadow
import com.dshrelay.app.ui.theme.DshElevation
import com.dshrelay.app.ui.theme.DshTheme
import com.dshrelay.app.ui.theme.ThemeMode
import com.dshrelay.app.util.ConnectionUi
import com.dshrelay.app.util.SessionUi
import com.dshrelay.app.util.TimeFormat
import com.dshrelay.core.data.ConnectionState
import com.dshrelay.core.data.PairedServer
import com.dshrelay.core.data.Session
import com.dshrelay.core.data.SessionStatus
import com.dshrelay.core.data.Workspace

/** Three-tab home: 任务 / 项目 / 我的. */
@Composable
fun HomeScreen(
    appViewModel: AppViewModel,
    homeViewModel: HomeViewModel,
    onOpenSession: (String) -> Unit,
) {
    val colors = DshTheme.colors
    val connection by appViewModel.connection.collectAsStateWithLifecycle()
    val server by appViewModel.server.collectAsStateWithLifecycle()
    val themeMode by appViewModel.themeMode.collectAsStateWithLifecycle()
    val selectedTab by appViewModel.selectedTab.collectAsStateWithLifecycle()
    val revoking by appViewModel.revoking.collectAsStateWithLifecycle()
    val reconnecting by appViewModel.reconnecting.collectAsStateWithLifecycle()
    val sessions by homeViewModel.sessions.collectAsStateWithLifecycle()
    val workspaces by homeViewModel.workspaces.collectAsStateWithLifecycle()
    val refreshing by homeViewModel.refreshing.collectAsStateWithLifecycle()
    val errorMessage by homeViewModel.errorMessage.collectAsStateWithLifecycle()
    val connected = connection is ConnectionState.Connected

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (connected) homeViewModel.refreshIfStale()
    }
    LaunchedEffect(connected) {
        if (connected) homeViewModel.refreshIfStale()
    }

    Box(Modifier.fillMaxSize().background(colors.canvas)) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (selectedTab) {
                    MainTab.TASKS -> TasksTab(
                        sessions = sessions,
                        refreshing = refreshing,
                        connected = connected,
                        connection = connection,
                        reconnecting = reconnecting,
                        onOpenSession = onOpenSession,
                        onRefresh = homeViewModel::refresh,
                        onRetryConnection = appViewModel::retryConnection,
                    )
                    MainTab.PROJECTS -> ProjectsTab(
                        workspaces = workspaces,
                        sessions = sessions,
                        refreshing = refreshing,
                        connection = connection,
                        reconnecting = reconnecting,
                        onRefresh = homeViewModel::refresh,
                        onRetryConnection = appViewModel::retryConnection,
                    )
                    MainTab.ME -> MeTab(
                        server = server,
                        connection = connection,
                        themeMode = themeMode,
                        revoking = revoking,
                        reconnecting = reconnecting,
                        onThemeModeChange = appViewModel::setThemeMode,
                        onRevoke = appViewModel::revokeAndForget,
                        onRetryConnection = appViewModel::retryConnection,
                    )
                }
            }
            BottomTabBar(
                selected = selectedTab,
                onSelect = appViewModel::selectTab,
                modifier = Modifier.navigationBarsPadding(),
            )
        }
        DshMessageBar(
            message = errorMessage,
            onDismiss = homeViewModel::dismissError,
            modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 8.dp),
        )
    }
}

// ---- Tasks -----------------------------------------------------------------------------------

@Composable
private fun TasksTab(
    sessions: List<Session>,
    refreshing: Boolean,
    connected: Boolean,
    connection: ConnectionState,
    reconnecting: Boolean,
    onOpenSession: (String) -> Unit,
    onRefresh: () -> Unit,
    onRetryConnection: () -> Unit,
) {
    val colors = DshTheme.colors
    val type = DshTheme.typography
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        HomeHeader(
            connection = connection,
            refreshing = refreshing,
            onRefresh = onRefresh,
        )
        ConnectionBannerView(connection = connection, onRetry = onRetryConnection, retrying = reconnecting)
        when {
            sessions.isEmpty() && refreshing -> LoadingState("正在加载会话…", Modifier.fillMaxSize())
            sessions.isEmpty() -> EmptyState(
                title = if (connected) "还没有会话" else "暂时无法获取会话",
                description = if (connected) {
                    "在电脑端 DSH 中开始对话后，会话会显示在这里。进入会话即可继续对话。"
                } else {
                    "连接恢复后，会话列表会自动刷新；也可以点击重试或右上角刷新。"
                },
                actionText = "刷新",
                onAction = onRefresh,
                modifier = Modifier.fillMaxSize(),
            )
            else -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 24.dp),
            ) {
                itemsIndexed(
                    items = sessions,
                    key = { _, session -> session.id },
                    contentType = { _, _ -> "session" },
                ) { index, session ->
                    SessionRow(
                        session = session,
                        isFirst = index == 0,
                        isLast = index == sessions.lastIndex,
                        onClick = { onOpenSession(session.id) },
                    )
                }
            }
        }
    }
}

@Composable
private fun HomeHeader(
    connection: ConnectionState,
    refreshing: Boolean,
    onRefresh: () -> Unit,
) {
    val colors = DshTheme.colors
    val type = DshTheme.typography
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 10.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size(48.dp).dshShadow(CircleShape).background(colors.card, CircleShape).clip(CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_tab_task_needle),
                contentDescription = null,
                tint = colors.ink,
                modifier = Modifier.size(28.dp),
            )
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text("DSH Relay", style = type.brand, color = colors.ink, maxLines = 1)
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                DshIcon(R.drawable.ic_monitor, contentDescription = null, tint = colors.ink2, size = 16.dp)
                Spacer(Modifier.width(6.dp))
                StatusDot(if (connection is ConnectionState.Connected) colors.online else colors.placeholder)
                Spacer(Modifier.width(6.dp))
                Text(
                    text = ConnectionUi.statusLabel(connection),
                    style = type.meta,
                    color = colors.ink2,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        CircleIconButton(
            icon = R.drawable.ic_refresh,
            contentDescription = if (refreshing) "正在刷新" else "刷新会话",
            onClick = onRefresh,
            loading = refreshing,
            enabled = !refreshing,
        )
    }
}

@Composable
private fun SessionRow(
    session: Session,
    isFirst: Boolean,
    isLast: Boolean,
    onClick: () -> Unit,
) {
    val colors = DshTheme.colors
    val type = DshTheme.typography
    val shape = RoundedCornerShape(
        topStart = if (isFirst) 28.dp else 0.dp,
        topEnd = if (isFirst) 28.dp else 0.dp,
        bottomStart = if (isLast) 28.dp else 0.dp,
        bottomEnd = if (isLast) 28.dp else 0.dp,
    )
    val relative = if (session.updatedAt > 0L) TimeFormat.relative(System.currentTimeMillis(), session.updatedAt) else ""
    val preview = session.lastMessagePreview?.trim().orEmpty().replace('\n', ' ')
    val workspace = session.workspaceName?.takeIf { it.isNotBlank() }
    val statusText = SessionUi.statusLabel(session.status)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .dshShadow(shape)
            .background(colors.card, shape)
            .clip(shape),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 20.dp, vertical = 14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = session.title.ifBlank { "未命名会话" },
                    style = type.item,
                    color = colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (statusText != null) {
                    Spacer(Modifier.width(8.dp))
                    StatusDot(if (session.status == SessionStatus.RUNNING) colors.online else colors.ink3)
                    Spacer(Modifier.width(5.dp))
                    Text(statusText, style = type.captionMedium, color = colors.ink2, maxLines = 1)
                }
                Spacer(Modifier.weight(1f))
                if (relative.isNotBlank()) {
                    Spacer(Modifier.width(8.dp))
                    Text(relative, style = type.caption, color = colors.ink3, maxLines = 1)
                }
            }
            if (preview.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text(preview, style = type.meta, color = colors.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (workspace != null) {
                Spacer(Modifier.height(2.dp))
                Text(workspace, style = type.caption, color = colors.ink3, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (!isLast) {
            DshDivider(Modifier.padding(horizontal = 20.dp))
        }
    }
}

// ---- Projects --------------------------------------------------------------------------------

@Composable
private fun ProjectsTab(
    workspaces: List<Workspace>,
    sessions: List<Session>,
    refreshing: Boolean,
    connection: ConnectionState,
    reconnecting: Boolean,
    onRefresh: () -> Unit,
    onRetryConnection: () -> Unit,
) {
    val colors = DshTheme.colors
    val type = DshTheme.typography
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        PageTitle(title = "项目", refreshing = refreshing, onRefresh = onRefresh)
        ConnectionBannerView(connection = connection, onRetry = onRetryConnection, retrying = reconnecting)
        when {
            workspaces.isEmpty() && refreshing -> LoadingState("正在加载项目…", Modifier.fillMaxSize())
            workspaces.isEmpty() -> EmptyState(
                title = "还没有项目",
                description = "在远程电脑上使用 DSH 打开项目后，会显示在这里。",
                actionText = "刷新",
                onAction = onRefresh,
                modifier = Modifier.fillMaxSize(),
            )
            else -> {
                val counts = remember(sessions) { sessions.groupingBy { it.workspaceId }.eachCount() }
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 4.dp, bottom = 24.dp),
                ) {
                    itemsIndexed(
                        items = workspaces,
                        key = { _, workspace -> workspace.id },
                        contentType = { _, _ -> "workspace" },
                    ) { index, workspace ->
                        WorkspaceRow(
                            workspace = workspace,
                            sessionCount = counts[workspace.id] ?: 0,
                            isFirst = index == 0,
                            isLast = index == workspaces.lastIndex,
                        )
                    }
                    item(key = "projects-source-note", contentType = "note") {
                        Text(
                            text = "项目与会话来自已连接的远程电脑",
                            style = type.caption,
                            color = colors.placeholder,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(top = 20.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PageTitle(title: String, refreshing: Boolean, onRefresh: () -> Unit) {
    val colors = DshTheme.colors
    Box(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 8.dp).heightIn(min = 44.dp)) {
        Text(
            text = title,
            style = DshTheme.typography.page,
            color = colors.ink,
            modifier = Modifier.align(Alignment.Center),
        )
        CircleIconButton(
            icon = R.drawable.ic_refresh,
            contentDescription = if (refreshing) "正在刷新" else "刷新",
            onClick = onRefresh,
            loading = refreshing,
            enabled = !refreshing,
            modifier = Modifier.align(Alignment.CenterEnd).padding(end = 24.dp),
        )
    }
}

@Composable
private fun WorkspaceRow(
    workspace: Workspace,
    sessionCount: Int,
    isFirst: Boolean,
    isLast: Boolean,
) {
    val colors = DshTheme.colors
    val type = DshTheme.typography
    val shape = RoundedCornerShape(
        topStart = if (isFirst) 28.dp else 0.dp,
        topEnd = if (isFirst) 28.dp else 0.dp,
        bottomStart = if (isLast) 28.dp else 0.dp,
        bottomEnd = if (isLast) 28.dp else 0.dp,
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .dshShadow(shape)
            .background(colors.card, shape)
            .clip(shape),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier.size(40.dp).clip(RoundedCornerShape(13.dp)).background(colors.subtle),
                contentAlignment = Alignment.Center,
            ) {
                DshIcon(R.drawable.ic_folder, contentDescription = null, tint = colors.ink, size = 22.dp)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = workspace.name.ifBlank { "未命名项目" },
                    style = type.item,
                    color = colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text("$sessionCount 个会话", style = type.caption, color = colors.ink2, maxLines = 1)
            }
        }
        if (!isLast) {
            DshDivider(Modifier.padding(horizontal = 20.dp))
        }
    }
}

// ---- Me --------------------------------------------------------------------------------------

@Composable
private fun MeTab(
    server: PairedServer?,
    connection: ConnectionState,
    themeMode: ThemeMode,
    revoking: Boolean,
    reconnecting: Boolean,
    onThemeModeChange: (ThemeMode) -> Unit,
    onRevoke: () -> Unit,
    onRetryConnection: () -> Unit,
) {
    val colors = DshTheme.colors
    val type = DshTheme.typography
    var confirmRevoke by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState()),
    ) {
        Spacer(Modifier.height(12.dp))
        Box(Modifier.fillMaxWidth().heightIn(min = 44.dp), contentAlignment = Alignment.Center) {
            Text("我的", style = type.page, color = colors.ink, textAlign = TextAlign.Center)
        }
        ConnectionBannerView(connection = connection, onRetry = onRetryConnection, retrying = reconnecting)
        Spacer(Modifier.height(12.dp))

        DshCard(Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
            Column(Modifier.fillMaxWidth()) {
                MeInfoRow("服务器", server?.name ?: "—")
                InsetHairline()
                MeInfoRow("地址", server?.let { "${it.host}:${it.port}" } ?: "—")
                InsetHairline()
                MeInfoRow("协议版本", server?.let { "v${it.protocolVersion}" } ?: "—")
                InsetHairline()
                MeInfoRow("服务端版本", server?.serverVersion?.takeIf { it.isNotBlank() } ?: "—")
                InsetHairline()
                MeInfoRow("设备", server?.deviceName?.takeIf { it.isNotBlank() } ?: "—")
                InsetHairline()
                MeInfoRow(
                    label = "连接状态",
                    value = ConnectionUi.shortStatus(connection),
                    dotColor = when (connection) {
                        is ConnectionState.Connected -> colors.online
                        is ConnectionState.Error -> colors.danger
                        else -> colors.ink3
                    },
                )
            }
        }

        Text(
            text = "主题",
            style = type.captionMedium,
            color = colors.ink3,
            modifier = Modifier.padding(start = 28.dp, top = 20.dp, bottom = 8.dp),
        )
        DshCard(Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
            Column(Modifier.fillMaxWidth()) {
                ThemeMode.entries.forEachIndexed { index, mode ->
                    val selected = mode == themeMode
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectable(
                                selected = selected,
                                role = Role.RadioButton,
                                onClick = { onThemeModeChange(mode) },
                            )
                            .padding(horizontal = 24.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(mode.label, style = type.item, color = colors.ink, modifier = Modifier.weight(1f))
                        if (selected) {
                            DshIcon(R.drawable.ic_check, contentDescription = "已选中", tint = colors.ink, size = 20.dp)
                        }
                    }
                    if (index < ThemeMode.entries.lastIndex) InsetHairline()
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        DshCard(Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = !revoking, role = Role.Button) { confirmRevoke = true }
                    .padding(horizontal = 24.dp, vertical = 15.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DshIcon(R.drawable.ic_lock, contentDescription = null, tint = colors.danger, size = 20.dp)
                Spacer(Modifier.width(12.dp))
                Text("断开并忘记", style = type.item, color = colors.danger, modifier = Modifier.weight(1f))
                if (revoking) {
                    CircularProgressIndicator(Modifier.size(18.dp), color = colors.danger, strokeWidth = 2.dp)
                } else {
                    DshIcon(R.drawable.ic_chevron_right, contentDescription = null, tint = colors.ink3, size = 16.dp)
                }
            }
        }

        Text(
            text = "关于",
            style = type.captionMedium,
            color = colors.ink3,
            modifier = Modifier.padding(start = 28.dp, top = 20.dp, bottom = 8.dp),
        )
        DshCard(Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
            Column(Modifier.fillMaxWidth()) {
                MeInfoRow("版本", BuildConfig.VERSION_NAME)
                InsetHairline()
                MeInfoRow("协议", "v1")
                InsetHairline()
                Column(Modifier.padding(horizontal = 24.dp, vertical = 16.dp)) {
                    Text("局域网直连首版", style = type.meta.copy(fontWeight = FontWeight.Medium), color = colors.ink)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "手机通过局域网直接连接电脑上的 DSH，不经过中继服务器。当前版本支持会话、模型、推理等级与团队协作设置；语音输入、附件与推送暂未开放。",
                        style = type.caption,
                        color = colors.ink2,
                    )
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }

    if (confirmRevoke) {
        AlertDialog(
            onDismissRequest = { if (!revoking) confirmRevoke = false },
            containerColor = colors.card,
            titleContentColor = colors.ink,
            textContentColor = colors.ink2,
            shape = RoundedCornerShape(28.dp),
            title = { Text("解除这台设备的配对？", style = type.item, color = colors.ink) },
            text = { Text("解除后需要重新配对才能连接。", style = type.meta, color = colors.ink2) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmRevoke = false
                        onRevoke()
                    },
                    enabled = !revoking,
                    colors = ButtonDefaults.textButtonColors(contentColor = colors.danger),
                ) {
                    Text("解除配对", style = type.button)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { confirmRevoke = false },
                    enabled = !revoking,
                    colors = ButtonDefaults.textButtonColors(contentColor = colors.ink2),
                ) {
                    Text("取消", style = type.button)
                }
            },
        )
    }
}

@Composable
private fun MeInfoRow(label: String, value: String, dotColor: Color? = null) {
    val colors = DshTheme.colors
    val type = DshTheme.typography
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 24.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = type.meta, color = colors.ink2)
        Spacer(Modifier.width(12.dp))
        Spacer(Modifier.weight(1f))
        if (dotColor != null) {
            StatusDot(dotColor)
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = value,
            style = type.meta.copy(fontWeight = FontWeight.Medium),
            color = colors.ink,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.End,
        )
    }
}

@Composable
private fun InsetHairline() {
    DshDivider(Modifier.padding(horizontal = 24.dp))
}

// ---- Bottom tabs -----------------------------------------------------------------------------

@Composable
private fun BottomTabBar(
    selected: MainTab,
    onSelect: (MainTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DshTheme.colors
    val type = DshTheme.typography
    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MainTab.entries.forEach { tab ->
            val isSelected = tab == selected
            Column(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 56.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .selectable(selected = isSelected, role = Role.Tab, onClick = { onSelect(tab) })
                    .padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                TabIcon(tab = tab, selected = isSelected)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = tab.label,
                    style = if (isSelected) type.tabSelected else type.tab,
                    color = if (isSelected) colors.ink else colors.ink2,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun TabIcon(tab: MainTab, selected: Boolean) {
    val colors = DshTheme.colors
    val tint = if (selected) colors.ink else colors.placeholder
    when (tab) {
        MainTab.TASKS -> Box(Modifier.size(28.dp)) {
            if (selected) {
                Icon(
                    painter = painterResource(R.drawable.ic_tab_task_disc),
                    contentDescription = null,
                    tint = colors.ink,
                    modifier = Modifier.size(28.dp),
                )
                Icon(
                    painter = painterResource(R.drawable.ic_tab_task_needle),
                    contentDescription = null,
                    tint = colors.onInk,
                    modifier = Modifier.size(28.dp),
                )
            } else {
                Icon(
                    painter = painterResource(R.drawable.ic_tab_task),
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(28.dp),
                )
            }
        }
        MainTab.PROJECTS -> Icon(
            painter = painterResource(if (selected) R.drawable.ic_tab_projects_active else R.drawable.ic_tab_projects),
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(28.dp),
        )
        MainTab.ME -> Icon(
            painter = painterResource(if (selected) R.drawable.ic_tab_me_active else R.drawable.ic_tab_me),
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(28.dp),
        )
    }
}
