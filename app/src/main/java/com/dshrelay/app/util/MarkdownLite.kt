package com.dshrelay.app.util

sealed interface MdBlock {
    data class Paragraph(val text: String) : MdBlock
    data class Heading(val text: String) : MdBlock
    data class Bullet(val text: String) : MdBlock
    data class Code(val text: String) : MdBlock
}

data class InlineRun(val text: String, val bold: Boolean = false, val code: Boolean = false)

/**
 * Very small Markdown subset used for assistant replies: headings, bullets, fenced code and
 * inline bold/code. Plain text keeps line breaks. Parsing is pure so it can run off the main thread
 * or be unit-tested; unknown syntax is rendered literally.
 */
object MarkdownLite {
    fun parse(source: String): List<MdBlock> {
        val blocks = ArrayList<MdBlock>()
        val paragraph = ArrayList<String>()
        val code = ArrayList<String>()
        var inCode = false

        fun flushParagraph() {
            if (paragraph.isNotEmpty()) {
                blocks.add(MdBlock.Paragraph(paragraph.joinToString("\n")))
                paragraph.clear()
            }
        }

        for (raw in source.replace("\r\n", "\n").split("\n")) {
            val trimmed = raw.trim()
            if (trimmed.startsWith("```")) {
                if (inCode) {
                    blocks.add(MdBlock.Code(code.joinToString("\n")))
                    code.clear()
                    inCode = false
                } else {
                    flushParagraph()
                    inCode = true
                }
                continue
            }
            if (inCode) {
                code.add(raw)
                continue
            }
            when {
                trimmed.isEmpty() -> flushParagraph()
                trimmed.startsWith("### ") -> {
                    flushParagraph()
                    blocks.add(MdBlock.Heading(trimmed.removePrefix("### ")))
                }
                trimmed.startsWith("## ") -> {
                    flushParagraph()
                    blocks.add(MdBlock.Heading(trimmed.removePrefix("## ")))
                }
                trimmed.startsWith("# ") -> {
                    flushParagraph()
                    blocks.add(MdBlock.Heading(trimmed.removePrefix("# ")))
                }
                trimmed.startsWith("- ") || trimmed.startsWith("* ") -> {
                    flushParagraph()
                    blocks.add(MdBlock.Bullet(trimmed.substring(2)))
                }
                else -> paragraph.add(raw.trimEnd())
            }
        }
        if (inCode) blocks.add(MdBlock.Code(code.joinToString("\n"))) else flushParagraph()
        return blocks
    }

    fun parseInline(text: String): List<InlineRun> {
        val runs = ArrayList<InlineRun>()
        val plain = StringBuilder()
        fun flush() {
            if (plain.isNotEmpty()) {
                runs.add(InlineRun(plain.toString()))
                plain.clear()
            }
        }
        var i = 0
        while (i < text.length) {
            if (text.startsWith("**", i)) {
                val end = text.indexOf("**", i + 2)
                if (end > i + 2) {
                    flush()
                    runs.add(InlineRun(text.substring(i + 2, end), bold = true))
                    i = end + 2
                    continue
                }
            }
            if (text[i] == '`') {
                val end = text.indexOf('`', i + 1)
                if (end > i + 1) {
                    flush()
                    runs.add(InlineRun(text.substring(i + 1, end), code = true))
                    i = end + 1
                    continue
                }
            }
            plain.append(text[i])
            i++
        }
        flush()
        if (runs.isEmpty()) runs.add(InlineRun(""))
        return runs
    }
}
