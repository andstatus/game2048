package org.andstatus.game2048.view

import korlibs.io.file.std.resourcesVfs
import korlibs.io.lang.FileNotFoundException
import korlibs.io.serialization.xml.Xml
import org.andstatus.game2048.myLog
import org.andstatus.game2048.orderGameLabel

class StringResources private constructor(
    val lang: String, val strings: Map<String, String>,
    private val defaultStrings: Map<String, String>
) {

    fun text(key: String): String = strings[key] ?: defaultStrings[key] ?: key
    fun label(key: String): String = orderGameLabel(text(key))
    val hasNonDefaultStrings: Boolean get() = strings.isNotEmpty()

    companion object {
        val existingLangCodes = listOf(
            "", "cs", "de", "es", "fr", "gl", "he", "id", "it", "ja", "ko", "nl", "pl", "pt-BR", "ru", "si", "tr", "uk", "vi", "zh"
        )

        suspend fun load(lang: String): StringResources {
            val pairLang = loadLang(lang)
            val pairDefault = if (pairLang.first.isEmpty()) pairLang else loadLang("")
            return StringResources(pairLang.first, pairLang.second, pairDefault.second)
                .also {
                    myLog("Loaded ${it.strings.size} strings for '${it.lang}' language and ${it.defaultStrings.size} default")
                }
        }

        private suspend fun loadLang(lang: String): Pair<String, Map<String, String>> {
            for (resourceCode in resourceLanguageCodes(lang)) {
                val strings = loadLangFile(resourceCode)
                if (strings.isNotEmpty()) return resourceCode.replaceFirst("-r", "-") to strings
            }
            return lang to emptyMap()
        }

        private suspend fun loadLangFile(lang: String): Map<String, String> =
            "res/values${if (lang.isEmpty()) "" else "-"}$lang/strings.xml"
                .let { path -> resourcesVfs[path] }
                // In Android it.exists() always returns false, so we have to catch exception instead of below:
                //    .let { if (it.exists()) it.readString() else ""}
                .let {
                    try {
                        it.readString()
                    } catch (e: FileNotFoundException) {
                        ""
                    }
                }
                .let { Xml(it) }
                .allChildren
                .mapNotNull { xml -> xml.attribute("name")?.let { it to xml.text.replace("\\n", "\n").replace("\\'", "'") } }
                .toMap()
    }
}

internal fun resourceLanguageCodes(lang: String): List<String> {
    val parts = lang.split('-')
    val language = when (val code = parts.first().lowercase()) {
        "in" -> "id"
        "iw" -> "he"
        else -> code
    }
    val region = parts.drop(1)
        .map { if (it.length == 3) it.removePrefix("r") else it }
        .firstOrNull { it.length == 2 && it.all(Char::isLetter) }
    return if (region == null) listOf(language) else listOf("$language-r${region.uppercase()}", language)
}
