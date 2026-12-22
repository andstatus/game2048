package org.andstatus.game2048.model

import kotlinx.atomicfu.atomic

private const val KEY_PAGE_NUMBER = "page"
private const val KEY_FIRST_PLY_NUMBER = "first"
private const val KEY_COUNT = "count"

class PliesPage(
    val shortRecord: ShortRecord,
    val pageNumber: Int,
    val firstPlyNumber: Int,
    val count: Int,
    unsavedPlies: List<Ply>?,
    val isFirstEmpty: Boolean = false
) {
    // Keep unsaved moves with the page until storage accepts them.
    private val pending = atomic(unsavedPlies)
    private val pageData get() = shortRecord.myContext.pliesPageData

    val nextPageFirstPlyNumber get() = firstPlyNumber + count
    val size get() = count
    val loaded get() = isFirstEmpty || pending.value != null || pageData.isLoaded(shortRecord.id, pageNumber)

    fun load(): List<Ply> =
        if (isFirstEmpty) emptyList() else pending.value ?: pageData.load(shortRecord, pageNumber)

    fun take(n: Int): PliesPage {
        val plies = load().take(n)
        return PliesPage(shortRecord, pageNumber, firstPlyNumber, plies.size, plies)
    }

    fun toLongString(): String = load().mapIndexed { ind, playerMove ->
        "\n" + (ind + 1).toString() + ":" + playerMove
    }.toString()

    fun save(): PliesPage {
        if (!isFirstEmpty && !shortRecord.isStub) {
            pending.value?.let { plies ->
                pageData.save(shortRecord, pageNumber, plies)
                pending.value = null
            }
        }
        return this
    }

    fun toHeaderMap(): Map<String, Any> = mapOf(
        KEY_PAGE_NUMBER to pageNumber,
        KEY_FIRST_PLY_NUMBER to firstPlyNumber,
        KEY_COUNT to count
    )

    fun toJson(): String = PliesPageData.toJson(load())

    companion object {
        fun fromSharedJson(
            shortRecord: ShortRecord,
            pageNumber: Int,
            plyNumber: Int,
            reader: SequenceLineReader
        ): PliesPage =
            shortRecord.myContext.pliesPageData.readSharedPlies(shortRecord, pageNumber, reader).let {
                PliesPage(shortRecord, pageNumber, plyNumber, it.size, it)
            }

        fun fromId(shortRecord: ShortRecord, pageNumberIn: Int, jsonHeader: Any): PliesPage =
            jsonHeader.parseJsonMap().let {
                val pageNumber: Int = it[KEY_PAGE_NUMBER] as Int? ?: 0
                val plyNumber: Int = it[KEY_FIRST_PLY_NUMBER] as Int? ?: 0
                val count: Int = it[KEY_COUNT] as Int? ?: 0
                if (pageNumber != pageNumberIn) throw IllegalArgumentException("Wrong page number stored: $pageNumber at $pageNumberIn position")
                PliesPage(shortRecord, pageNumber, plyNumber, count, null)
            }
    }
}
