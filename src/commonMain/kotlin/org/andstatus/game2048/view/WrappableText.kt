package org.andstatus.game2048.view

import korlibs.image.color.Colors
import korlibs.image.color.RGBA
import korlibs.image.font.DefaultTtfFont
import korlibs.image.font.Font
import korlibs.image.font.TextMetrics
import korlibs.image.font.getTextBounds
import korlibs.image.text.ITextRendererActions
import korlibs.image.text.TextAlignment
import korlibs.image.text.TextRenderer
import korlibs.io.lang.WStringReader
import korlibs.io.lang.keep
import korlibs.io.resources.Resourceable
import korlibs.korge.view.Container
import korlibs.korge.view.Text
import korlibs.korge.view.ViewDslMarker
import korlibs.korge.view.addTo
import korlibs.math.geom.Rectangle
import org.andstatus.game2048.myLog
import org.andstatus.game2048.orderGameLabel

/** Based on https://forum.korge.org/topic/40/text-wrapping/3 */
enum class Gravity {
    LEFT,
    CENTER,
    RIGHT
}

inline fun Container.wrappableText(
    text: String,
    wrapWidth: Double,
    textSize: Double = 16.0,
    color: RGBA = Colors.WHITE,
    font: Resourceable<out Font> = DefaultTtfFont,
    gravity: Gravity = Gravity.CENTER,
    callback: @ViewDslMarker WrappableText.() -> Unit = {}
) = WrappableText(
    text,
    textSize = textSize,
    color = color,
    font = font,
    wrapWidth = wrapWidth,
    renderer = WrappableTextRenderer(wrapWidth, gravity)
).addTo(this, callback)

class WrappableText(
    text: String, textSize: Double = DEFAULT_TEXT_SIZE,
    color: RGBA = Colors.WHITE, font: Resourceable<out Font> = DefaultTtfFont,
    alignment: TextAlignment = TextAlignment.TOP_LEFT,
    wrapWidth: Double,
    renderer: TextRenderer<String>,
    autoScaling: Boolean = true
) : Text(text, textSize, color, font, alignment, renderer, autoScaling) {
    init {
        val f = this.font.getOrNull()

        if (f is Font) {
            val metrics: TextMetrics = f.getTextBounds(textSize, text, renderer = renderer)
            setTextBounds(Rectangle(0.0, 0.0, wrapWidth, metrics.bounds.height))
        }
    }
}

class WrappableTextRenderer(private val wrapWidth: Double, private val gravity: Gravity) : TextRenderer<String> {

    override fun ITextRendererActions.run(text: String, size: Double, defaultFont: Font) {
        myLog("To wrap at $wrapWidth: $text")
        val reader = WStringReader(text)

        reset()
        setFont(defaultFont, size)

        val lines = mutableListOf(Line())
        val spaceWidth = getGlyphMetrics(reader, ' '.code).xadvance + getKerning(' '.code, 'A'.code)

        for (wrapped in text.split('\n')) {
            var curX = 0.0
            for (word in wrapped.split(' ')) {
                var wordWidth = 0.0
                var curWord = ""
                for (n in word.indices) {
                    val c = word[n].code
                    val c1 = word.getOrElse(n + 1) { '\u0000' }.code

                    val g = getGlyphMetrics(reader, c)
                    val kerning = getKerning(c, c1)
                    val charWidth = g.xadvance + kerning

                    if (wordWidth + charWidth + spaceWidth > wrapWidth) {
                        // Wrap inside the word
                        val word1 = Word(curWord, wordWidth)
                        if (lines.last().words.isEmpty()) {
                            lines.last().words.add(word1)
                        } else {
                            lines.add(Line(mutableListOf(word1)))
                        }
                        curX = 0.0
                        wordWidth = 0.0
                        curWord = ""
                        lines.add(Line())
                    }

                    wordWidth += charWidth
                    curWord += c.toChar()
                }

                curX += wordWidth + spaceWidth

                if (curX > wrapWidth) {
                    lines.add(Line())
                    curX = wordWidth + spaceWidth
                }

                lines.last().words.add(Word(curWord, wordWidth))
            }
            lines.add(Line())
        }

        for (line in lines) {
            myLog("Line ${line.calculateWidth(spaceWidth)}: $line")
            // Wrap in reading order, then reorder each line for the glyph renderer.
            val visualLine = orderGameLabel(line.words.joinToString(" ") { it.text })
            if (visualLine.isNotEmpty()) {
                val remainingWidth = wrapWidth - line.calculateWidth(spaceWidth)
                advance(
                    when (gravity) {
                        Gravity.LEFT -> 0.0
                        Gravity.CENTER -> remainingWidth / 2
                        Gravity.RIGHT -> remainingWidth
                    }
                )

                val visualReader = WStringReader(visualLine)
                while (visualReader.hasMore) {
                    val codePoint = visualReader.peek().codePoint
                    val nextCodePoint = visualReader.peek(1).codePoint
                    val position = visualReader.position
                    val glyph = visualReader.keep { getGlyphMetrics(visualReader, codePoint) }
                    val width = glyph.xadvance + getKerning(codePoint, nextCodePoint)
                    put(visualReader, codePoint)
                    advance(width)
                    if (visualReader.position <= position) visualReader.skip(1)
                }
            }

            newLine(lineHeight, false)
        }
    }

    private data class Line(
        val words: MutableList<Word> = mutableListOf()
    ) {
        fun calculateWidth(spaceWidth: Double): Double {
            return words.sumOf { it.width } + (words.size - 1) * spaceWidth
        }
    }

    private data class Word(val text: String, val width: Double)
}
