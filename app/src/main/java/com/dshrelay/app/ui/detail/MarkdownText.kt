package com.dshrelay.app.ui.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dshrelay.app.ui.theme.DshTheme
import com.dshrelay.app.util.MarkdownLite
import com.dshrelay.app.util.MdBlock

/**
 * Lightweight renderer for assistant replies: paragraphs (line breaks preserved), headings,
 * bullets, fenced code blocks and inline **bold** / `code`. A trailing block cursor is appended
 * while the message is streaming.
 */
@Composable
fun MarkdownText(
    content: String,
    streaming: Boolean,
    modifier: Modifier = Modifier,
    textColor: Color = DshTheme.colors.ink,
) {
    val colors = DshTheme.colors
    val type = DshTheme.typography
    val blocks = remember(content) { MarkdownLite.parse(content) }

    if (blocks.isEmpty()) {
        if (!streaming) return
        Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
            Text("正在思考", style = type.meta, color = colors.ink3)
            Spacer(Modifier.width(6.dp))
            Box(Modifier.width(7.dp).height(16.dp).clip(RoundedCornerShape(2.dp)).background(colors.ink3))
        }
        return
    }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        blocks.forEachIndexed { index, block ->
            val cursor = streaming && index == blocks.lastIndex
            when (block) {
                is MdBlock.Paragraph -> Text(
                    text = inline(block.text, cursor, colors.ink, colors.subtle),
                    style = type.body,
                    color = textColor,
                )
                is MdBlock.Heading -> Text(
                    text = inline(block.text, cursor, colors.ink, colors.subtle),
                    style = type.body.copy(fontWeight = FontWeight.Bold, fontSize = 17.sp, lineHeight = 24.sp),
                    color = textColor,
                )
                is MdBlock.Bullet -> Row(verticalAlignment = Alignment.Top) {
                    Text("•", style = type.body, color = textColor, modifier = Modifier.width(14.dp))
                    Text(
                        text = inline(block.text, cursor, colors.ink, colors.subtle),
                        style = type.body,
                        color = textColor,
                        modifier = Modifier.weight(1f),
                    )
                }
                is MdBlock.Code -> Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.faint)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    Text(
                        text = block.text + if (cursor) " ▍" else "",
                        style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp, lineHeight = 20.sp),
                        color = textColor,
                    )
                }
            }
        }
    }
}

private fun inline(text: String, showCursor: Boolean, ink: Color, subtle: Color): AnnotatedString =
    buildAnnotatedString {
        MarkdownLite.parseInline(text).forEach { run ->
            val style = when {
                run.code -> SpanStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp, background = subtle)
                run.bold -> SpanStyle(fontWeight = FontWeight.Bold)
                else -> SpanStyle()
            }
            withStyle(style) { append(run.text) }
        }
        if (showCursor) {
            withStyle(SpanStyle(color = ink.copy(alpha = 0.35f))) { append(" ▍") }
        }
    }
