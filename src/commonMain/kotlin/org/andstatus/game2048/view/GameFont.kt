package org.andstatus.game2048.view

import korlibs.datastructure.Extra
import korlibs.image.font.Font
import korlibs.image.font.FontMetrics
import korlibs.image.font.GlyphMetrics
import korlibs.image.font.GlyphPath
import korlibs.image.font.VectorFont
import korlibs.image.font.getTextBounds
import korlibs.image.font.readTtfFont
import korlibs.io.file.std.resourcesVfs
import korlibs.io.lang.WStringReader
import korlibs.platform.Platform
import org.andstatus.game2048.myMeasured

internal val bundledFontLanguages = setOf(
    "", "cs", "de", "es", "fr", "gl", "id", "it", "nl", "pl", "pt-rBR", "ru", "tr", "uk", "vi"
)

internal fun usesBundledGameFont(language: String): Boolean =
    resourceLanguageCodes(language).any { it == "en" || it in bundledFontLanguages }

internal fun gameTextLanguage(language: String): String =
    if (Platform.isAndroid || usesBundledGameFont(language)) language else ""

internal expect suspend fun platformGameFont(language: String): VectorFont

internal suspend fun loadGameFont(language: String): VectorFont = ScaledGameFont(platformGameFont(language))

internal suspend fun loadBundledGameFont(): VectorFont = myMeasured("Bundled Clear Sans loaded") {
    resourcesVfs["assets/fonts/ClearSans-Regular.ttf"].readTtfFont()
}

internal fun Font.fitTextSize(text: String, preferredSize: Float, availableWidth: Double): Float {
    val width = getTextBounds(preferredSize.toDouble(), text).width
    return if (width > availableWidth) (preferredSize * availableWidth / width).toFloat() else preferredSize
}

// Match the footprint of the original 2048 labels at the existing layout sizes.
private const val GAME_FONT_SCALE = 0.7

private class ScaledGameFont(private val font: VectorFont) : VectorFont, Extra by Extra.Mixin() {
    override val name get() = font.name

    override fun getFontMetrics(size: Double, metrics: FontMetrics): FontMetrics =
        font.getFontMetrics(size * GAME_FONT_SCALE, metrics)

    override fun getGlyphMetrics(
        size: Double,
        codePoint: Int,
        metrics: GlyphMetrics,
        reader: WStringReader?
    ): GlyphMetrics = font.getGlyphMetrics(size * GAME_FONT_SCALE, codePoint, metrics, reader)

    override fun getGlyphPath(size: Double, codePoint: Int, path: GlyphPath, reader: WStringReader?): GlyphPath? =
        font.getGlyphPath(size * GAME_FONT_SCALE, codePoint, path, reader)

    override fun getKerning(size: Double, leftCodePoint: Int, rightCodePoint: Int): Double =
        font.getKerning(size * GAME_FONT_SCALE, leftCodePoint, rightCodePoint)
}
