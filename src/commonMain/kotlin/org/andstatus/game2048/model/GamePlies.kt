package org.andstatus.game2048.model

import korlibs.io.serialization.json.Json
import kotlinx.atomicfu.AtomicRef
import org.andstatus.game2048.MyContext
import org.andstatus.game2048.initAtomicReference
import org.andstatus.game2048.myLog

private const val KEY_PLIES_HEAD = "pliesHead"
private const val KEY_PLAYERS_MOVES = "playersMoves"

/** @author yvolk@yurivolkov.com */
class GamePlies(private val shortRecord: ShortRecord, private val reader: SequenceLineReader) {

    private constructor(shortRecord: ShortRecord, pages: List<PliesPage>) : this(shortRecord, emptySequenceLineReader) {
        if (pages.isNotEmpty()) {
            pagesRef.value = pages
        }
    }

    private val emptyFirstPage = PliesPage(shortRecord, 1, 1, 0, emptyList(), true)
    private val pagesRef: AtomicRef<List<PliesPage>> = initAtomicReference(listOf(emptyFirstPage))
    private val pages: List<PliesPage> get() = pagesRef.value
    val lastPage get() = pages.last()

    val isReady: Boolean
        get() = if (reader.isEmpty) lastPage.loaded else sharedPliesLoaded.isInitialized()

    private val sharedPliesLoaded = lazy {
        var pageNumber = 1
        var plyNumber = 1
        while (reader.hasMore) {
            val page = PliesPage.fromSharedJson(shortRecord, pageNumber, plyNumber, reader)
            if (page.size == 0) break

            page.save()
            pagesRef.value = if (pageNumber == 1) listOf(page) else pagesRef.value + page
            pageNumber += 1
            plyNumber += page.size
        }
    }

    fun load(): GamePlies {
        if (reader.isEmpty) lastPage.load() else sharedPliesLoaded.value
        return this
    }

    val size: Int get() = lastPage.nextPageFirstPlyNumber - 1

    operator fun get(num: Int): Ply =
        getOrNull(num) ?: throw IllegalArgumentException("No ply with index:$num found in ${toShortString()}")

    fun getOrNull(num: Int): Ply? {
        val page = pages.firstOrNull { num >= it.firstPlyNumber && num < it.nextPageFirstPlyNumber } ?: return null
        return page.load().getOrNull(num - page.firstPlyNumber) // Numbers start with plyNumber
    }

    operator fun plus(ply: Ply): GamePlies {
        val page = lastPage
        val plies = page.load()
        val pagesNew = if (plies.size == page.count && page.count < shortRecord.myContext.settings.pliesPageSize) {
            pages.dropLast(1) + PliesPage(shortRecord, page.pageNumber, page.firstPlyNumber, page.count + 1, plies + ply)
        } else {
            pages + PliesPage(shortRecord, page.pageNumber + 1, page.nextPageFirstPlyNumber, 1, listOf(ply))
        }
        return GamePlies(shortRecord, pagesNew)
    }

    fun take(n: Int): GamePlies = when {
        (n < 1) -> GamePlies(shortRecord, listOf(emptyFirstPage))
        else -> pages.fold(this) { acc, it ->
            if (n >= it.firstPlyNumber && n < it.nextPageFirstPlyNumber) {
                GamePlies(shortRecord, pages.take(it.pageNumber - 1) + it.take(n - it.firstPlyNumber))
            } else {
                acc
            }
        }
    }.also { newGamePlies ->
        deletePagesStartingWith(shortRecord.myContext, shortRecord.id, newGamePlies.pages.size + 1)
    }

    fun toLongString(): String = toShortString() + " " + lastPage.toLongString()

    fun save() {
        if (shortRecord.isStub) return

        val pagesToSave = pages
        pagesToSave.forEach { it.save() }
        shortRecord.myContext.storage[keyHead(shortRecord.id)] =
            pagesToSave.map { it.toHeaderMap() }.let(Json::stringify)
    }

    fun toSharedJsonSequence(): Sequence<String> {
        var pageNumber = 0
        return generateSequence {
            if (pageNumber < pages.size) {
                pageNumber += 1
                pages[pageNumber - 1].toJson()
            } else {
                null
            }
        }
    }

    fun toShortString(): String = if (lastPage === emptyFirstPage) {
        "emptyLastPage" + if (pages.size > 1) " of ${pages.size}" else ""
    } else {
        "$size plies in ${pages.size} pages" + if (isReady) "" else ", loading..."
    }

    companion object {

        fun fromId(shortRecord: ShortRecord): GamePlies = (
            shortRecord.myContext.storage
                .getOrNull(keyHead(shortRecord.id))
                ?.parseJsonArray()
                ?.mapIndexed { index, header -> PliesPage.fromId(shortRecord, index + 1, header) }
                ?.let {
                    if (it.isEmpty() || it[0].count == 0) emptyList() else it
                }
                ?.let { GamePlies(shortRecord, it) }
                ?: shortRecord.myContext.storage.getOrNull(shortRecord.keyGameRecord)
                    ?.let { pliesInHeader ->
                        fromSharedJson(shortRecord, SequenceLineReader(sequenceOf(pliesInHeader)))
                    }
                ?: GamePlies(shortRecord, emptyList())
        ).load()

        fun fromPlies(shortRecord: ShortRecord, plies: List<Ply>): GamePlies {
            var pages: List<PliesPage> = emptyList()
            var index = 0
            var firstPlyNumber = 1
            while (index < plies.size) {
                when {
                    plies.size - index <= shortRecord.myContext.settings.pliesPageSize -> {
                        PliesPage(
                            shortRecord, pages.size + 1, firstPlyNumber,
                            plies.size - index, plies.drop(index)
                        )
                    }

                    else -> {
                        PliesPage(
                            shortRecord,
                            pages.size + 1,
                            firstPlyNumber,
                            shortRecord.myContext.settings.pliesPageSize,
                            plies.drop(index).take(shortRecord.myContext.settings.pliesPageSize)
                        )
                    }
                }.also {
                    firstPlyNumber += it.size
                    index += it.size
                    pages = pages + it.save()
                }
            }
            return GamePlies(shortRecord, pages).let { gamePlies1 ->
                myLog("$shortRecord, Loaded ${gamePlies1.toShortString()}")
                gamePlies1.save()
                when {
                    (gamePlies1.pages.size > 1) ->
                        // Effectively free memory of previous pages
                        fromId(shortRecord).also { gamePlies ->
                            myLog("Reloaded multipage ${gamePlies.toShortString()}")
                        }

                    else -> gamePlies1
                }
            }
        }

        fun fromSharedJson(shortRecord: ShortRecord, reader: SequenceLineReader): GamePlies {
            val aMap: Map<String, Any> = reader.parseJsonMap()
            return if (aMap.containsKey(KEY_PLAYERS_MOVES)) {
                // TODO: For compatibility with previous versions
                (
                    aMap[KEY_PLAYERS_MOVES]?.parseJsonArray()
                        ?.mapNotNull { Ply.fromJson(shortRecord.board, it) }
                        ?: emptyList()
                )
                    .let { fromPlies(shortRecord, it) }
            } else {
                GamePlies(shortRecord, reader)
            }.also {
                if (it.size > shortRecord.finalPosition.plyNumber) {
                    // Fix for older versions, which didn't store move number
                    shortRecord.finalPosition.plyNumber = it.size
                }
            }
        }

        fun delete(myContext: MyContext, id: Int) {
            myContext.storage.remove(keyHead(id))
            deletePagesStartingWith(myContext, id, 1)
        }

        private fun deletePagesStartingWith(myContext: MyContext, gameId: Int, pageNumber: Int) {
            var pageNumber1 = pageNumber
            while (myContext.pliesPageData.remove(gameId, pageNumber1)) {
                pageNumber1 += 1
            }
        }

        private fun keyHead(id: Int) = KEY_PLIES_HEAD + id
    }
}
