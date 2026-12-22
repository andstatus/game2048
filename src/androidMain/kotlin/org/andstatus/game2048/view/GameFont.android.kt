package org.andstatus.game2048.view

import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.Typeface
import korlibs.datastructure.Extra
import korlibs.image.font.FontMetrics
import korlibs.image.font.GlyphMetrics
import korlibs.image.font.GlyphPath
import korlibs.image.font.VectorFont
import korlibs.io.lang.WStringReader
import korlibs.math.geom.Matrix
import korlibs.math.geom.vector.VectorPath
import org.andstatus.game2048.myMeasured
import java.util.Locale
import kotlin.math.ceil

private const val REFERENCE_SIZE = 64.0
private const val OUTLINE_SAMPLE_SPACING = 4f

internal actual suspend fun platformGameFont(language: String): VectorFont =
    if (usesBundledGameFont(language)) {
        loadBundledGameFont()
    } else {
        myMeasured("Android system game font loaded") { AndroidGameFont(language) }
    }

private class AndroidGameFont(language: String) : VectorFont, Extra by Extra.Mixin() {
    override val name = "Android sans-serif"

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        // Let Android resolve missing characters through its system fallback chain.
        typeface = Typeface.DEFAULT
        textLocale = if (language.isEmpty()) Locale.getDefault() else Locale.forLanguageTag(language)
        textSize = REFERENCE_SIZE.toFloat()
    }
    private val fontMetrics = paint.fontMetrics.let {
        FontMetrics(
            size = REFERENCE_SIZE,
            top = -it.top.toDouble(),
            ascent = -it.ascent.toDouble(),
            descent = -it.descent.toDouble(),
            bottom = -it.bottom.toDouble(),
            lineGap = it.leading.toDouble()
        )
    }

    private val glyphs = mutableMapOf<Int, Glyph>()

    private fun glyph(codePoint: Int): Glyph = glyphs.getOrPut(codePoint) {
        val character = String(Character.toChars(codePoint))
        val existing = character.isBlank() || paint.hasGlyph(character)
        val text = if (existing) character else "\uFFFD"

        val outline = Path().apply { paint.getTextPath(text, 0, text.length, 0f, 0f, this) }.toVectorPath()
        val metrics = GlyphMetrics(REFERENCE_SIZE, existing, codePoint, outline.getBounds(), paint.measureText(text).toDouble())
        Glyph(metrics, outline)
    }

    override fun getFontMetrics(size: Double, metrics: FontMetrics): FontMetrics =
        metrics.copyFromNewSize(fontMetrics, size)

    override fun getGlyphMetrics(size: Double, codePoint: Int, metrics: GlyphMetrics, reader: WStringReader?): GlyphMetrics {
        reader?.skip(1)
        return metrics.copyFromNewSize(glyph(codePoint).metrics, size)
    }

    override fun getGlyphPath(size: Double, codePoint: Int, path: GlyphPath, reader: WStringReader?): GlyphPath {
        reader?.skip(1)
        val scale = size / REFERENCE_SIZE
        path.path = glyph(codePoint).outline
        path.transform = Matrix.IDENTITY.scaled(scale, scale)
        path.scale = scale
        return path
    }

    override fun getKerning(size: Double, leftCodePoint: Int, rightCodePoint: Int): Double = 0.0

    private data class Glyph(val metrics: GlyphMetrics, val outline: VectorPath)
}

// PathMeasure is available on every supported Android version. Cache the resulting outline per glyph.
private fun Path.toVectorPath(): VectorPath = VectorPath().apply {
    val contour = PathMeasure(this@toVectorPath, true)
    val point = FloatArray(2)
    do {
        val length = contour.length
        if (length <= 0f || !contour.getPosTan(0f, point, null)) continue
        moveTo(point[0], point[1])
        // Limit the number of segments KorGE tessellates, while keeping small closed contours.
        val steps = ceil(length / OUTLINE_SAMPLE_SPACING).toInt().coerceAtLeast(3)
        for (step in 1 until steps) {
            contour.getPosTan(length * step / steps, point, null)
            lineTo(point[0], point[1])
        }
        close()
    } while (contour.nextContour())
}
