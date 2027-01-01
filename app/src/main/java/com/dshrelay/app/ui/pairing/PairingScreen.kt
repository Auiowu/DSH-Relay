package com.dshrelay.app.ui.pairing

import android.content.ClipboardManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dshrelay.app.R
import com.dshrelay.app.ui.components.DshCard
import com.dshrelay.app.ui.components.DshIcon
import com.dshrelay.app.ui.components.DshMessageBar
import com.dshrelay.app.ui.components.PrimaryButton
import com.dshrelay.app.ui.components.TextActionButton
import com.dshrelay.app.ui.theme.DshTheme
import com.dshrelay.app.util.PairingCopy

/** Pairing screen: paste a pairing URI, optionally rename the device, then connect. */
@Composable
fun PairingScreen(
    viewModel: PairingViewModel,
    notice: String?,
    onDismissNotice: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DshTheme.colors
    val type = DshTheme.typography
    val state by viewModel.state.collectAsStateWithLifecycle()
    val focusManager = LocalFocusManager.current
    val context = LocalContext.current

    Box(modifier.fillMaxSize().background(colors.canvas)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp),
        ) {
            Spacer(Modifier.height(40.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier.size(44.dp).clip(CircleShape).background(colors.ink),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_tab_task_needle),
                        contentDescription = null,
                        tint = colors.onInk,
                        modifier = Modifier.size(28.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Text("DSH Relay", style = type.brand, color = colors.ink)
            }
            Spacer(Modifier.height(24.dp))
            Text("连接电脑上的 DeepSeek Harness", style = type.page, color = colors.ink)
            Spacer(Modifier.height(10.dp))
            Text(
                PairingCopy.INTRO,
                style = type.meta,
                color = colors.ink2,
            )
            Spacer(Modifier.height(24.dp))

            DshCard(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().padding(20.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("配对链接", style = type.captionMedium, color = colors.ink2, modifier = Modifier.weight(1f))
                        TextActionButton(
                            text = "粘贴",
                            onClick = {
                                val clipboard = context.getSystemService(ClipboardManager::class.java)
                                val pasted = try {
                                    clipboard?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()
                                } catch (_: Exception) {
                                    null
                                }
                                if (pasted.isNullOrBlank()) viewModel.onClipboardEmpty() else viewModel.onUriChange(pasted.trim())
                            },
                            style = type.captionMedium,
                            color = colors.ink,
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    val fieldShape = RoundedCornerShape(16.dp)
                    val monoStyle = TextStyle(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 13.sp,
                        lineHeight = 20.sp,
                        color = colors.ink,
                    )
                    BasicTextField(
                        value = state.uri,
                        onValueChange = viewModel::onUriChange,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 88.dp)
                            .clip(fieldShape)
                            .background(colors.faint)
                            .padding(14.dp),
                        textStyle = monoStyle,
                        cursorBrush = SolidColor(colors.ink),
                        maxLines = 4,
                        enabled = !state.pairing,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Uri,
                            autoCorrectEnabled = false,
                            imeAction = ImeAction.Done,
                        ),
                        keyboardActions = KeyboardActions(onDone = {
                            focusManager.clearFocus()
                            viewModel.pair()
                        }),
                        decorationBox = { innerTextField ->
                            Box {
                                if (state.uri.isEmpty()) {
                                    Text("dshrelay://pair?...", style = monoStyle, color = colors.placeholder)
                                }
                                innerTextField()
                            }
                        },
                    )

                    if (state.errorTitle != null) {
                        Spacer(Modifier.height(12.dp))
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(colors.dangerSoft)
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                        ) {
                            Text(
                                text = state.errorTitle.orEmpty(),
                                style = type.meta.copy(fontWeight = FontWeight.Medium),
                                color = colors.danger,
                            )
                            if (!state.errorDetail.isNullOrBlank()) {
                                Spacer(Modifier.height(2.dp))
                                Text(state.errorDetail.orEmpty(), style = type.caption, color = colors.ink2)
                            }
                        }
                    }

                    Spacer(Modifier.height(16.dp))
                    Text("设备名称", style = type.captionMedium, color = colors.ink2)
                    Spacer(Modifier.height(6.dp))
                    BasicTextField(
                        value = state.deviceName,
                        onValueChange = viewModel::onDeviceNameChange,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(fieldShape)
                            .background(colors.faint)
                            .padding(horizontal = 14.dp, vertical = 13.dp),
                        textStyle = type.bodyStrong.copy(color = colors.ink),
                        cursorBrush = SolidColor(colors.ink),
                        singleLine = true,
                        enabled = !state.pairing,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Text,
                            autoCorrectEnabled = false,
                            imeAction = ImeAction.Done,
                        ),
                        keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                        decorationBox = { innerTextField ->
                            Box {
                                if (state.deviceName.isEmpty()) {
                                    Text("Android", style = type.bodyStrong, color = colors.placeholder)
                                }
                                innerTextField()
                            }
                        },
                    )

                    Spacer(Modifier.height(20.dp))
                    PrimaryButton(
                        text = "配对并连接",
                        loading = state.pairing,
                        loadingText = "正在配对…",
                        enabled = state.canSubmit,
                        onClick = {
                            focusManager.clearFocus()
                            viewModel.pair()
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            Spacer(Modifier.height(24.dp))
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(colors.faint)
                    .padding(horizontal = 18.dp, vertical = 16.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    DshIcon(R.drawable.ic_info, contentDescription = null, tint = colors.ink2, size = 18.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(PairingCopy.HELP_TITLE, style = type.bodyStrong, color = colors.ink)
                }
                Spacer(Modifier.height(8.dp))
                Text(PairingCopy.HELP_STEP_1, style = type.meta, color = colors.ink2)
                Spacer(Modifier.height(4.dp))
                Text(PairingCopy.HELP_STEP_2, style = type.meta, color = colors.ink2)
                Spacer(Modifier.height(2.dp))
                Text(PairingCopy.HELP_DOC_URL, style = type.caption, color = colors.ink3)
                Spacer(Modifier.height(4.dp))
                Text(PairingCopy.HELP_STEP_3, style = type.meta, color = colors.ink2)
                Spacer(Modifier.height(8.dp))
                Text(PairingCopy.HELP_TIP, style = type.caption, color = colors.ink3)
            }
            Spacer(Modifier.height(32.dp))
        }

        DshMessageBar(
            message = notice,
            onDismiss = onDismissNotice,
            modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 8.dp),
        )
    }
}
