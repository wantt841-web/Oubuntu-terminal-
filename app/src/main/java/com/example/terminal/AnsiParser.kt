package com.example.terminal

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration

object AnsiParser {

    private val defaultFg = Color(0xFFF2F2F2)

    private val standardColors = listOf(
        Color(0xFF2E3436), // 0 Black
        Color(0xFFDF382C), // 1 Red (Ubuntu)
        Color(0xFF38B44A), // 2 Green (Ubuntu)
        Color(0xFFF39C12), // 3 Yellow / Amber
        Color(0xFF3465A4), // 4 Blue
        Color(0xFF9B59B6), // 5 Magenta / Aubergine
        Color(0xFF34B3E4), // 6 Cyan
        Color(0xFFD3D7CF)  // 7 White
    )

    private val brightColors = listOf(
        Color(0xFF6E7681), // 8 Bright Black
        Color(0xFFFF6B5B), // 9 Bright Red
        Color(0xFF56D364), // 10 Bright Green
        Color(0xFFFFD166), // 11 Bright Yellow
        Color(0xFF58A6FF), // 12 Bright Blue
        Color(0xFFD2A8FF), // 13 Bright Magenta
        Color(0xFF79C0FF), // 14 Bright Cyan
        Color(0xFFFFFFFF)  // 15 Bright White
    )

    fun parseToAnnotatedString(lines: List<String>): AnnotatedString {
        return buildAnnotatedString {
            var fg: Color? = null
            var bg: Color? = null
            var bold = false
            var italic = false
            var underline = false

            lines.forEachIndexed { lineIdx, rawLine ->
                if (lineIdx > 0) append('\n')
                var i = 0
                while (i < rawLine.length) {
                    val ch = rawLine[i]
                    if (ch == '\u001B' && i + 1 < rawLine.length) {
                        val next = rawLine[i + 1]
                        if (next == '[') {
                            // CSI sequence ESC [ ... finalByte
                            var j = i + 2
                            while (j < rawLine.length && rawLine[j] !in '@'..'~') {
                                j++
                            }
                            if (j < rawLine.length) {
                                val params = rawLine.substring(i + 2, j)
                                val cmd = rawLine[j]
                                if (cmd == 'm') {
                                    val codes = if (params.isEmpty()) listOf(0) else params.split(';').mapNotNull { it.toIntOrNull() }
                                    var k = 0
                                    while (k < codes.size) {
                                        when (val c = codes[k]) {
                                            0 -> {
                                                fg = null; bg = null; bold = false; italic = false; underline = false
                                            }
                                            1 -> bold = true
                                            3 -> italic = true
                                            4 -> underline = true
                                            22 -> bold = false
                                            23 -> italic = false
                                            24 -> underline = false
                                            in 30..37 -> fg = standardColors[c - 30]
                                            39 -> fg = null
                                            in 40..47 -> bg = standardColors[c - 40]
                                            49 -> bg = null
                                            in 90..97 -> fg = brightColors[c - 90]
                                            in 100..107 -> bg = brightColors[c - 100]
                                            38 -> {
                                                if (k + 2 < codes.size && codes[k + 1] == 5) {
                                                    fg = color256(codes[k + 2])
                                                    k += 2
                                                } else if (k + 4 < codes.size && codes[k + 1] == 2) {
                                                    fg = Color(codes[k + 2].coerceIn(0, 255), codes[k + 3].coerceIn(0, 255), codes[k + 4].coerceIn(0, 255))
                                                    k += 4
                                                }
                                            }
                                            48 -> {
                                                if (k + 2 < codes.size && codes[k + 1] == 5) {
                                                    bg = color256(codes[k + 2])
                                                    k += 2
                                                } else if (k + 4 < codes.size && codes[k + 1] == 2) {
                                                    bg = Color(codes[k + 2].coerceIn(0, 255), codes[k + 3].coerceIn(0, 255), codes[k + 4].coerceIn(0, 255))
                                                    k += 4
                                                }
                                            }
                                        }
                                        k++
                                    }
                                }
                                i = j + 1
                                continue
                            }
                        } else if (next == ']') {
                            // OSC sequence terminated by BEL (\u0007) or ST (\u001B\\)
                            val bel = rawLine.indexOf('\u0007', i + 2)
                            if (bel != -1) {
                                i = bel + 1
                                continue
                            }
                        }
                    }

                    // Printable character
                    if (ch >= ' ' || ch == '\t') {
                        val start = length
                        append(ch)
                        val span = SpanStyle(
                            color = fg ?: defaultFg,
                            background = bg ?: Color.Unspecified,
                            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
                            fontStyle = if (italic) FontStyle.Italic else FontStyle.Normal,
                            textDecoration = if (underline) TextDecoration.Underline else TextDecoration.None
                        )
                        addStyle(span, start, length)
                    }
                    i++
                }
            }
        }
    }

    private fun color256(n: Int): Color {
        val idx = n.coerceIn(0, 255)
        if (idx < 8) return standardColors[idx]
        if (idx < 16) return brightColors[idx - 8]
        if (idx < 232) {
            val v = idx - 16
            val r = (v / 36) * 51
            val g = ((v % 36) / 6) * 51
            val b = (v % 6) * 51
            return Color(r, g, b)
        }
        val gray = (idx - 232) * 10 + 8
        return Color(gray, gray, gray)
    }
}
