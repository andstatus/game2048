import korlibs.korge.tests.ViewsForTesting
import org.andstatus.game2048.model.Piece
import org.andstatus.game2048.model.PlyEnum
import org.andstatus.game2048.view.StringResources
import org.andstatus.game2048.view.StringResources.Companion.existingLangCodes
import org.andstatus.game2048.view.bundledFontLanguages
import org.andstatus.game2048.view.loadGameFont
import org.andstatus.game2048.view.usesBundledGameFont
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ResourceStringsTest : ViewsForTesting(log = true) {

    @Test
    fun loadsRegionalTranslations() = myViewsTest(this) {
        for (lang in existingLangCodes) {
            assertTrue(StringResources.load(lang).strings.isNotEmpty(), "Missing string resources for '$lang'")
        }
        assertEquals("ЛУЧШИЙ", StringResources.load("ru").text("best"))
        val chinese = StringResources.load("zh-rCN")
        assertEquals("最高", chinese.text("best"))
        assertEquals("pt-BR", StringResources.load("pt-Latn-BR").lang)
        assertTrue(usesBundledGameFont("pt-Latn-BR"))
        assertTrue(usesBundledGameFont("en-US"))
        assertFalse(usesBundledGameFont("zh-CN"))
        assertTrue(StringResources.load("pt-PT").strings.isEmpty())
        val hebrew = StringResources.load("iw-IL")
        assertEquals("שיא", hebrew.text("best"))
        assertEquals(StringResources.load("id").strings, StringResources.load("in-ID").strings)
        val defaultKeys = StringResources.load("").strings.keys
        for (locale in listOf(chinese, hebrew)) {
            val untranslated = defaultKeys - locale.strings.filterValues { it.isNotBlank() }.keys
            assertTrue(untranslated.isEmpty(), "Missing translations for ${locale.lang}: $untranslated")
        }
    }

    @Test
    fun bundledTrueTypeCoversLocalizedTextAndGameSymbols() = myViewsTest(this) {
        val english = StringResources.load("").strings.values
        val tileLabels = Piece.entries.map { it.text }
        val arrows = PlyEnum.UserPlies.map { it.symbol }
        val commonText = english + tileLabels + arrows + "0123456789: «»−-"

        for (lang in bundledFontLanguages) {
            val strings = StringResources.load(lang)
            val font = loadGameFont(strings.lang)
            assertEquals("ClearSans-Regular.ttf", font.name)
            val characters = (commonText + strings.strings.values).joinToString("").toSet()
            for (char in characters) {
                if (char.isWhitespace()) continue
                assertTrue(font.getGlyphMetrics(24.0, char.code).existing, "Missing glyph U+${char.code.toString(16)} in '$lang'")
            }
        }
    }
}
