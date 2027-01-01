package com.dshrelay.app.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dshrelay.app.R
import com.dshrelay.app.ui.theme.DshElevation
import com.dshrelay.app.ui.theme.DshRadius
import com.dshrelay.app.ui.theme.DshTheme
import com.dshrelay.app.util.BannerTone
import com.dshrelay.app.util.ConnectionUi
import com.dshrelay.core.data.ConnectionState
import kotlinx.coroutines.delay

/** Warm, very light shadow per the design tokens. */
@Composable
fun Modifier.dshShadow(shape: Shape, elevation: Dp = DshElevation.soft): Modifier {
    val dark = DshTheme.colors.isDark
    val ambient = if (dark) Color(0x66000000) else Color(0x17111110)
    val spot = if (dark) Color(0x66000000) else Color(0x17111110)
    return this.shadow(elevation = elevation, shape = shape, clip = false, ambientColor = ambient, spotColor = spot)
}

/** White (or dark-theme card) rounded surface with the soft card shadow. */
@Composable
fun DshCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(DshRadius.card),
    content: @Composable () -> Unit,
) {
    val colors = DshTheme.colors
    Box(modifier = modifier.dshShadow(shape).background(colors.card, shape).clip(shape)) {
        content()
    }
}

@Composable
fun DshDivider(modifier: Modifier = Modifier, color: Color = DshTheme.colors.hairline) {
    Box(modifier.fillMaxWidth().height(1.dp).background(color))
}

@Composable
fun StatusDot(color: Color, size: Dp = 6.dp) {
    Box(Modifier.size(size).clip(CircleShape).background(color))
}

@Composable
fun CircleIconButton(
    @DrawableRes icon: Int,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    iconSize: Dp = 20.dp,
    tint: Color = DshTheme.colors.ink,
    enabled: Boolean = true,
    loading: Boolean = false,
) {
    val colors = DshTheme.colors
    Box(
        modifier = modifier
            .size(size)
            .dshShadow(CircleShape)
            .background(colors.card, CircleShape)
            .clip(CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (loading) {
            CircularProgressIndicator(modifier = Modifier.size(iconSize), color = tint, strokeWidth = 2.dp)
        } else {
            Icon(
                painter = painterResource(icon),
                contentDescription = contentDescription,
                modifier = Modifier.size(iconSize),
                tint = if (enabled) tint else colors.ink3,
            )
        }
    }
}

@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    loadingText: String? = null,
) {
    val colors = DshTheme.colors
    val shape = RoundedCornerShape(26.dp)
    val active = enabled && !loading
    val painted = enabled || loading
    Row(
        modifier = modifier
            .heightIn(min = 52.dp)
            .clip(shape)
            .background(if (painted) colors.ink else colors.controlDisabled)
            .clickable(enabled = active, role = Role.Button, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (loading) {
            CircularProgressIndicator(modifier = Modifier.size(18.dp), color = colors.onInk, strokeWidth = 2.dp)
            Spacer(Modifier.width(10.dp))
        }
        Text(
            text = if (loading && loadingText != null) loadingText else text,
            style = DshTheme.typography.button,
            color = if (painted) colors.onInk else colors.placeholder,
            maxLines = 1,
        )
    }
}

@Composable
fun TextActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = DshTheme.colors.ink,
    enabled: Boolean = true,
    style: TextStyle = DshTheme.typography.captionMedium,
) {
    val colors = DshTheme.colors
    Text(
        text = text,
        style = style,
        color = if (enabled) color else colors.ink3,
        maxLines = 1,
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 9.dp),
    )
}

@Composable
fun LoadingState(message: String, modifier: Modifier = Modifier) {
    val colors = DshTheme.colors
    Column(
        modifier = modifier.padding(horizontal = 24.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        CircularProgressIndicator(modifier = Modifier.size(26.dp), color = colors.ink2, strokeWidth = 2.5.dp)
        Spacer(Modifier.height(12.dp))
        Text(message, style = DshTheme.typography.meta, color = colors.ink2, textAlign = TextAlign.Center)
    }
}

@Composable
fun EmptyState(
    title: String,
    description: String,
    modifier: Modifier = Modifier,
    actionText: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val colors = DshTheme.colors
    val type = DshTheme.typography
    Column(
        modifier = modifier.padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(title, style = type.item, color = colors.ink, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(description, style = type.meta, color = colors.ink2, textAlign = TextAlign.Center)
        if (actionText != null && onAction != null) {
            Spacer(Modifier.height(10.dp))
            TextActionButton(text = actionText, onClick = onAction, style = type.captionMedium, color = colors.ink)
        }
    }
}

@Composable
fun ErrorState(
    title: String,
    detail: String?,
    onRetry: (() -> Unit)?,
    modifier: Modifier = Modifier,
    retryLabel: String = "重试",
) {
    val colors = DshTheme.colors
    val type = DshTheme.typography
    Column(
        modifier = modifier.padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(title, style = type.item, color = colors.ink, textAlign = TextAlign.Center)
        if (!detail.isNullOrBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(detail, style = type.meta, color = colors.ink2, textAlign = TextAlign.Center)
        }
        if (onRetry != null) {
            Spacer(Modifier.height(16.dp))
            PrimaryButton(text = retryLabel, onClick = onRetry, modifier = Modifier.heightIn(min = 44.dp))
        }
    }
}

/** Floating top toast used for transient errors and hints. Auto-dismisses and is tappable. */
@Composable
fun DshMessageBar(
    message: String?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    durationMillis: Long = 3800L,
    messageId: Any? = message,
) {
    val colors = DshTheme.colors
    val dismiss by rememberUpdatedState(onDismiss)
    LaunchedEffect(messageId) {
        if (message != null) {
            delay(durationMillis)
            dismiss()
        }
    }
    AnimatedVisibility(visible = message != null, enter = fadeIn(), exit = fadeOut(), modifier = modifier) {
        val text = message.orEmpty()
        Box(
            modifier = Modifier
                .padding(horizontal = 24.dp)
                .dshShadow(RoundedCornerShape(18.dp), DshElevation.float)
                .background(colors.ink, RoundedCornerShape(18.dp))
                .clickable(role = Role.Button, onClick = dismiss)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Text(
                text = text,
                style = DshTheme.typography.meta,
                color = colors.onInk,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Connection state banner shown under the header on home and detail screens. */
@Composable
fun ConnectionBannerView(
    connection: ConnectionState,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    retrying: Boolean = false,
) {
    val banner = ConnectionUi.banner(connection)
    AnimatedVisibility(
        visible = banner != null,
        enter = fadeIn() + expandVertically(),
        exit = fadeOut() + shrinkVertically(),
        modifier = modifier,
    ) {
        if (banner == null) return@AnimatedVisibility
        val colors = DshTheme.colors
        val type = DshTheme.typography
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 6.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(colors.faint)
                .padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (banner.tone == BannerTone.LOADING) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), color = colors.ink2, strokeWidth = 2.dp)
            } else {
                DshIcon(R.drawable.ic_info, contentDescription = null, tint = colors.danger, size = 18.dp)
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = banner.title,
                    style = type.exec.copy(fontWeight = FontWeight.Medium),
                    color = colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!banner.detail.isNullOrBlank()) {
                    Text(
                        text = banner.detail,
                        style = type.caption,
                        color = colors.ink2,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (banner.canRetry) {
                Spacer(Modifier.width(4.dp))
                if (retrying) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp).padding(4.dp), color = colors.ink2, strokeWidth = 2.dp)
                    Spacer(Modifier.width(10.dp))
                } else {
                    TextActionButton(text = "重试", onClick = onRetry, color = colors.ink, style = type.captionMedium)
                }
            }
        }
    }
}
