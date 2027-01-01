package com.dshrelay.app.ui.detail

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dshrelay.app.R
import com.dshrelay.app.ui.components.DshDivider
import com.dshrelay.app.ui.components.DshIcon
import com.dshrelay.app.ui.components.dshShadow
import com.dshrelay.app.ui.theme.DshElevation
import com.dshrelay.app.ui.theme.DshTheme
import com.dshrelay.app.util.ComposerSettings
import com.dshrelay.core.data.ModelChoice
import com.dshrelay.core.data.RelayOptions
import com.dshrelay.core.data.SessionSettings

// ---- Collapsed 56dp pill ---------------------------------------------------------------------

@Composable
fun CollapsedComposer(
    placeholder: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DshTheme.colors
    val type = DshTheme.typography
    val shape = RoundedCornerShape(28.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .dshShadow(shape, DshElevation.float)
            .background(colors.card, shape)
            .clip(shape)
            .clickable(role = Role.Button, onClickLabel = "展开输入框", onClick = onClick)
            .padding(start = 14.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DshIcon(R.drawable.ic_voice, contentDescription = null, tint = colors.ink, size = 24.dp)
        Spacer(Modifier.width(14.dp))
        Text(
            text = placeholder,
            style = type.placeholder,
            color = colors.placeholder,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        Box(
            modifier = Modifier.size(36.dp).clip(CircleShape).background(colors.controlDisabled),
            contentAlignment = Alignment.Center,
        ) {
            DshIcon(R.drawable.ic_arrow_up, contentDescription = null, tint = colors.sendOffGlyph, size = 18.dp)
        }
    }
}

// ---- Expanded 132dp input card ---------------------------------------------------------------

@Composable
fun ExpandedComposer(
    draft: String,
    onDraftChange: (String) -> Unit,
    onSend: () -> Unit,
    sending: Boolean,
    connected: Boolean,
    options: RelayOptions,
    settings: SessionSettings,
    onModelClick: () -> Unit,
    onVoiceClick: () -> Unit,
    onPlusClick: () -> Unit,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
    interactive: Boolean = true,
) {
    val colors = DshTheme.colors
    val type = DshTheme.typography
    val shape = RoundedCornerShape(28.dp)
    val fallbackFocus = remember { FocusRequester() }
    val fieldFocus = focusRequester ?: fallbackFocus
    val trimmed = draft.trim()
    val filled = trimmed.isNotEmpty() && connected
    val sendAllowed = filled && !sending

    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 132.dp)
            .dshShadow(shape, DshElevation.float)
            .background(colors.card, shape)
            .clip(shape),
    ) {
        Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp, top = 16.dp, bottom = 12.dp)) {
            BasicTextField(
                value = draft,
                onValueChange = onDraftChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(fieldFocus)
                    .heightIn(min = 44.dp, max = 128.dp)
                    .padding(end = 4.dp),
                enabled = interactive,
                textStyle = type.bodyStrong.copy(color = colors.ink),
                cursorBrush = SolidColor(colors.ink),
                maxLines = 6,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Text,
                    capitalization = KeyboardCapitalization.Sentences,
                    autoCorrectEnabled = true,
                    imeAction = ImeAction.Default,
                ),
                decorationBox = { innerTextField ->
                    Box {
                        if (draft.isEmpty()) {
                            Text("给 DSH 发消息…", style = type.placeholder, color = colors.placeholder)
                        }
                        innerTextField()
                    }
                },
            )
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconActionButton(
                    icon = R.drawable.ic_voice,
                    contentDescription = "语音输入",
                    onClick = onVoiceClick,
                    tint = colors.ink,
                )
                Spacer(Modifier.width(8.dp))
                ModelPill(
                    label = ComposerSettings.modelPillLabel(options, settings),
                    available = options.modelsSupported,
                    onClick = onModelClick,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                IconActionButton(
                    icon = R.drawable.ic_plus,
                    contentDescription = "添加附件",
                    onClick = onPlusClick,
                    tint = colors.ink,
                    iconSize = 22.dp,
                )
                Spacer(Modifier.width(2.dp))
                SendButton(enabled = sendAllowed, filled = filled, sending = sending, onClick = onSend)
            }
        }
    }
}

@Composable
private fun IconActionButton(
    icon: Int,
    contentDescription: String,
    onClick: () -> Unit,
    tint: Color,
    modifier: Modifier = Modifier,
    iconSize: Dp = 24.dp,
) {
    Box(
        modifier = modifier.size(40.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        DshIcon(icon, contentDescription = contentDescription, tint = tint, size = iconSize)
    }
}

@Composable
private fun ModelPill(
    label: String,
    available: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DshTheme.colors
    Box(modifier = modifier, contentAlignment = Alignment.CenterStart) {
        Row(
            modifier = Modifier
                .heightIn(min = 36.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(colors.subtle)
                .clickable(role = Role.Button, onClickLabel = "打开对话设置", onClick = onClick)
                .padding(start = 14.dp, end = 12.dp, top = 9.dp, bottom = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium),
                color = if (available) colors.ink else colors.ink3,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Spacer(Modifier.width(6.dp))
            DshIcon(
                R.drawable.ic_chevron_down,
                contentDescription = null,
                tint = if (available) colors.ink else colors.ink3,
                size = 14.dp,
            )
        }
    }
}

@Composable
private fun SendButton(enabled: Boolean, filled: Boolean, sending: Boolean, onClick: () -> Unit) {
    val colors = DshTheme.colors
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .semantics { contentDescription = "发送" }
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier.size(36.dp).clip(CircleShape).background(if (filled) colors.ink else colors.controlDisabled),
            contentAlignment = Alignment.Center,
        ) {
            if (sending) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    color = if (filled) colors.onInk else colors.ink3,
                    strokeWidth = 2.dp,
                )
            } else {
                DshIcon(
                    R.drawable.ic_arrow_up,
                    contentDescription = null,
                    tint = if (filled) colors.onInk else colors.sendOffGlyph,
                    size = 18.dp,
                )
            }
        }
    }
}

// ---- Three-row selector ----------------------------------------------------------------------

@Composable
fun SelectorPanel(
    options: RelayOptions,
    settings: SessionSettings,
    onModelsClick: () -> Unit,
    onReasoningClick: () -> Unit,
    onTeamClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DshTheme.colors
    val shape = RoundedCornerShape(24.dp)
    val reasoningAvailable = ComposerSettings.reasoningSelectable(options, settings)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .dshShadow(shape, DshElevation.panel)
            .background(colors.selectorBg, shape)
            .clip(shape)
            .pointerInput(Unit) { detectTapGestures { } },
    ) {
        SelectorRow(
            label = "模型",
            value = ComposerSettings.modelSelectorValue(options, settings),
            enabled = ComposerSettings.modelsSelectable(options),
            onClick = onModelsClick,
        )
        DshDivider(Modifier.padding(horizontal = 20.dp), color = colors.selectorLine)
        SelectorRow(
            label = "推理等级",
            value = if (reasoningAvailable) ComposerSettings.reasoningLabel(options, settings) else "不支持",
            enabled = reasoningAvailable,
            onClick = onReasoningClick,
        )
        DshDivider(Modifier.padding(horizontal = 20.dp), color = colors.selectorLine)
        SelectorRow(
            label = "智能体团队协作",
            value = ComposerSettings.teamSelectorValue(options, settings),
            enabled = options.teamSupported,
            onClick = onTeamClick,
        )
    }
}

@Composable
private fun SelectorRow(
    label: String,
    value: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = DshTheme.colors
    val type = DshTheme.typography
    val labelColor = if (enabled) colors.selectorLabel else colors.selectorLabel.copy(alpha = 0.45f)
    val valueColor = if (enabled) colors.selectorValue else colors.selectorValue.copy(alpha = 0.6f)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = type.selectorLabel, color = labelColor, maxLines = 1)
        Spacer(Modifier.width(12.dp))
        Text(
            text = value,
            style = type.selectorValue,
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        DshIcon(
            R.drawable.ic_chevron_right,
            contentDescription = null,
            tint = if (enabled) colors.selectorChev else colors.selectorChev.copy(alpha = 0.45f),
            size = 16.dp,
        )
    }
}

// ---- Bottom sheet shell ----------------------------------------------------------------------

@Composable
fun DshSheet(
    title: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = DshTheme.colors
    val type = DshTheme.typography
    val shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    val windowHeight = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
    val maxHeight = windowHeight * 0.86f
    Column(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(max = maxHeight)
            .dshShadow(shape, DshElevation.sheet)
            .background(colors.card, shape)
            .clip(shape)
            .navigationBarsPadding()
            .pointerInput(Unit) { detectTapGestures { } },
    ) {
        Box(Modifier.fillMaxWidth().padding(top = 10.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.size(width = 36.dp, height = 4.dp).clip(RoundedCornerShape(2.dp)).background(colors.handle))
        }
        Spacer(Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp).heightIn(min = 44.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                style = type.sheetTitle,
                color = colors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Box(
                modifier = Modifier.size(44.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onDismiss),
                contentAlignment = Alignment.Center,
            ) {
                DshIcon(R.drawable.ic_x, contentDescription = "关闭", tint = colors.ink, size = 20.dp)
            }
        }
        Spacer(Modifier.height(6.dp))
        Column(
            modifier = Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()),
            content = content,
        )
    }
}

@Composable
fun ModelSheet(
    options: RelayOptions,
    settings: SessionSettings,
    updating: Boolean,
    onDismiss: () -> Unit,
    onSelect: (ModelChoice) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DshTheme.colors
    val type = DshTheme.typography
    val selectedId = ComposerSettings.effectiveModel(options, settings)?.id
    DshSheet(title = "选择模型", onDismiss = onDismiss, modifier = modifier) {
        if (options.models.isEmpty()) {
            Text(
                "当前 DSH 没有提供可选的模型。",
                style = type.meta,
                color = colors.ink2,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp),
            )
        }
        options.models.forEachIndexed { index, model ->
            val selected = model.id == selectedId
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 60.dp)
                    .selectable(selected = selected, enabled = !updating, role = Role.RadioButton, onClick = { onSelect(model) })
                    .padding(horizontal = 24.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = model.label,
                    style = if (selected) type.optionSelected else type.option,
                    color = colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (selected) {
                    Spacer(Modifier.width(12.dp))
                    DshIcon(R.drawable.ic_check, contentDescription = null, tint = colors.ink, size = 20.dp)
                }
            }
            if (index < options.models.lastIndex) {
                DshDivider(Modifier.padding(horizontal = 24.dp))
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
fun ReasoningSheet(
    options: RelayOptions,
    settings: SessionSettings,
    updating: Boolean,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DshTheme.colors
    val type = DshTheme.typography
    val choice = ComposerSettings.reasoningChoice(options, settings)
    val selectedId = ComposerSettings.currentReasoningId(options, settings)
    DshSheet(title = "推理等级", onDismiss = onDismiss, modifier = modifier) {
        if (choice == null) {
            Text(
                "当前模型不支持在手机上调整推理等级。",
                style = type.meta,
                color = colors.ink2,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp),
            )
        } else {
            choice.options.forEachIndexed { index, option ->
                val selected = option.id == selectedId
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 60.dp)
                        .selectable(selected = selected, enabled = !updating, role = Role.RadioButton, onClick = { onSelect(option.id) })
                        .padding(horizontal = 24.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = option.label,
                        style = if (selected) type.optionSelectedBold else type.option,
                        color = colors.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (selected) {
                        Spacer(Modifier.width(12.dp))
                        DshIcon(R.drawable.ic_check, contentDescription = null, tint = colors.ink, size = 20.dp)
                    }
                }
                if (index < choice.options.lastIndex) {
                    DshDivider(Modifier.padding(horizontal = 24.dp))
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
fun TeamSheet(
    options: RelayOptions,
    settings: SessionSettings,
    updating: Boolean,
    onDismiss: () -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
    onParallelChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DshTheme.colors
    val type = DshTheme.typography
    val teamSupported = options.teamSupported
    val range = ComposerSettings.teamParallelRange(options)
    val enabled = settings.teamEnabled
    val parallelValue = ComposerSettings.teamParallelValue(options, settings)
    val note = ComposerSettings.teamUnavailableNote(options)

    DshSheet(title = "智能体团队协作", onDismiss = onDismiss, modifier = modifier) {
        Text(
            text = "复杂任务可自动拆解，交给多个子代理并行处理。",
            style = type.sheetDescription,
            color = colors.ink2,
            modifier = Modifier.padding(horizontal = 24.dp),
        )
        Spacer(Modifier.height(18.dp))
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp).heightIn(min = 44.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = "启用团队协作",
                    style = type.sheetOptionTitle,
                    color = if (teamSupported) colors.ink else colors.ink3,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "开启后，新任务会按复杂度自动使用子代理",
                    style = type.sheetOptionHint,
                    color = colors.ink2,
                )
            }
            Spacer(Modifier.width(12.dp))
            DshSwitch(
                checked = enabled,
                enabled = teamSupported && !updating,
                onCheckedChange = onToggleEnabled,
            )
        }
        Spacer(Modifier.height(14.dp))
        DshDivider(Modifier.padding(horizontal = 24.dp))
        Spacer(Modifier.height(14.dp))
        if (range != null) {
            val stepperEnabled = teamSupported && enabled && !updating && parallelValue != null
            val titleColor = if (stepperEnabled) colors.ink else colors.ink3
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp).heightIn(min = 44.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "最多并行子代理",
                    style = type.sheetOptionTitle,
                    color = titleColor,
                    modifier = Modifier.weight(1f),
                )
                StepButton(
                    icon = R.drawable.ic_minus,
                    contentDescription = "减少并行上限",
                    enabled = stepperEnabled && parallelValue != null && parallelValue > range.first,
                    onClick = { parallelValue?.let { onParallelChange(it - 1) } },
                )
                Box(Modifier.width(36.dp), contentAlignment = Alignment.Center) {
                    Text(
                        text = parallelValue?.toString() ?: "—",
                        style = TextStyle(fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold),
                        color = titleColor,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                    )
                }
                StepButton(
                    icon = R.drawable.ic_plus_bold,
                    contentDescription = "增加并行上限",
                    enabled = stepperEnabled && parallelValue != null && parallelValue < range.last,
                    onClick = { parallelValue?.let { onParallelChange(it + 1) } },
                )
            }
        } else {
            Text(
                text = "最多并行子代理",
                style = type.sheetOptionTitle,
                color = colors.ink3,
                modifier = Modifier.padding(horizontal = 24.dp),
            )
        }
        if (note != null) {
            Text(
                text = note,
                style = type.sheetOptionHint,
                color = colors.ink2,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            )
        }
        Spacer(Modifier.height(10.dp))
        DshDivider(Modifier.padding(horizontal = 24.dp))
        Spacer(Modifier.height(16.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(colors.faint)
                .padding(horizontal = 20.dp, vertical = 16.dp),
        ) {
            Text(
                text = "主代理负责拆解与汇总，子代理并行处理检索、修改与检查；过程与结果仍可在电脑端 DSH 中查看。",
                style = type.infoCardText,
                color = colors.ink,
            )
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun DshSwitch(checked: Boolean, enabled: Boolean, onCheckedChange: (Boolean) -> Unit) {
    val colors = DshTheme.colors
    val thumbOffset by animateDpAsState(targetValue = if (checked) 20.dp else 2.dp, label = "switchThumb")
    Box(
        modifier = Modifier
            .size(width = 44.dp, height = 26.dp)
            .clip(CircleShape)
            .background(
                when {
                    checked && enabled -> colors.ink
                    checked -> colors.ink.copy(alpha = 0.55f)
                    else -> colors.switchOff
                },
            )
            .semantics { contentDescription = "启用团队协作" }
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange),
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .offset { IntOffset(thumbOffset.roundToPx(), 0) }
                .size(22.dp)
                .clip(CircleShape)
                .background(if (checked) colors.knobOn else colors.knobOff),
        )
    }
}

@Composable
private fun StepButton(
    icon: Int,
    contentDescription: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = DshTheme.colors
    Box(
        modifier = Modifier.size(40.dp).clip(CircleShape).clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier.size(32.dp).clip(CircleShape).background(if (enabled) colors.subtle else colors.disabledFill),
            contentAlignment = Alignment.Center,
        ) {
            DshIcon(
                icon,
                contentDescription = contentDescription,
                tint = if (enabled) colors.ink else colors.disabledGlyph,
                size = 16.dp,
            )
        }
    }
}

// ---- Overlays --------------------------------------------------------------------------------

@Composable
private fun EnterFromBottom(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val state = remember { MutableTransitionState(false).apply { targetState = true } }
    AnimatedVisibility(
        visibleState = state,
        enter = fadeIn(tween(160)) + slideInVertically(tween(200)) { it / 8 },
        exit = fadeOut(tween(100)),
        modifier = modifier,
    ) {
        content()
    }
}

@Composable
fun SelectorOverlay(
    options: RelayOptions,
    settings: SessionSettings,
    onDismiss: () -> Unit,
    onModelsClick: () -> Unit,
    onReasoningClick: () -> Unit,
    onTeamClick: () -> Unit,
    focusRequester: FocusRequester,
    modifier: Modifier = Modifier,
    composerContent: @Composable () -> Unit,
) {
    val colors = DshTheme.colors
    val dismiss by rememberUpdatedState(onDismiss)
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.selectorScrim)
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown && event.key == Key.Escape) {
                    dismiss()
                    true
                } else {
                    false
                }
            }
            .clickable(interactionSource = interaction, indication = null, onClick = onDismiss),
    ) {
        EnterFromBottom(modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
                    .padding(horizontal = 24.dp),
            ) {
                SelectorPanel(
                    options = options,
                    settings = settings,
                    onModelsClick = onModelsClick,
                    onReasoningClick = onReasoningClick,
                    onTeamClick = onTeamClick,
                )
                Spacer(Modifier.height(16.dp))
                Box(Modifier.pointerInput(Unit) { detectTapGestures { } }) {
                    composerContent()
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@Composable
fun SheetOverlay(
    onDismiss: () -> Unit,
    focusRequester: FocusRequester,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val colors = DshTheme.colors
    val dismiss by rememberUpdatedState(onDismiss)
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.scrim)
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown && event.key == Key.Escape) {
                    dismiss()
                    true
                } else {
                    false
                }
            }
            .clickable(interactionSource = interaction, indication = null, onClick = onDismiss),
    ) {
        EnterFromBottom(modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
            content()
        }
    }
}