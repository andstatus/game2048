package org.andstatus.game2048.model

import korlibs.io.serialization.json.Json
import korlibs.io.serialization.json.toJson
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import org.andstatus.game2048.MyContext
import org.andstatus.game2048.myLog

private const val KEY_PLIES = "plies"

class PliesPageData(private val myContext: MyContext) {
    private val lock = SynchronizedObject()
    private val pages = linkedMapOf<Pair<Int, Int>, List<Ply>>()

    fun isLoaded(gameId: Int, pageNumber: Int): Boolean = synchronized(lock) {
        (gameId to pageNumber) in pages
    }

    fun load(shortRecord: ShortRecord, pageNumber: Int): List<Ply> = synchronized(lock) {
        val key = shortRecord.id to pageNumber
        val plies = pages[key] ?: run {
            val storageKey = storageKey(shortRecord.id, pageNumber)
            val data = myContext.storage.getOrNull(storageKey)
            if (data == null) {
                myLog("Missing game history page $storageKey")
                emptyList()
            } else {
                SequenceLineReader(sequenceOf(data)).use { readPlies(shortRecord, pageNumber, it, true) }
            }
        }
        cache(key, plies)
        plies
    }

    fun readSharedPlies(shortRecord: ShortRecord, pageNumber: Int, reader: SequenceLineReader): List<Ply> =
        readPlies(shortRecord, pageNumber, reader, false)

    private fun readPlies(
        shortRecord: ShortRecord,
        pageNumber: Int,
        reader: SequenceLineReader,
        readAll: Boolean
    ): List<Ply> {
        if (shortRecord.isStub) return emptyList()

        val list = ArrayList<Ply>()
        reader.readNext { strReader ->
            while (strReader.hasMore && (readAll || list.size < myContext.settings.pliesPageSize)) {
                Json.parse(strReader)
                    ?.let { Ply.fromJson(shortRecord.board, it) }
                    ?.let { list.add(it) }
            }
        }.onFailure {
            myLog("Failed to parse page $pageNumber, loaded ${list.size} plies, pos:${reader.posFromInput}: $it")
        }
        return list
    }

    fun save(shortRecord: ShortRecord, pageNumber: Int, plies: List<Ply>) {
        if (shortRecord.isStub) return

        synchronized(lock) {
            val key = storageKey(shortRecord.id, pageNumber)
            if (plies.isEmpty()) {
                myContext.storage.remove(key)
            } else {
                myContext.storage[key] = toJson(plies)
            }
            cache(shortRecord.id to pageNumber, plies)
        }
    }

    /** Returns true if the page was found in storage. */
    fun remove(gameId: Int, pageNumber: Int): Boolean = synchronized(lock) {
        pages.remove(gameId to pageNumber)
        myContext.storage.remove(storageKey(gameId, pageNumber))
    }

    private fun cache(key: Pair<Int, Int>, plies: List<Ply>) {
        pages.remove(key)
        pages[key] = plies
        if (pages.size > MAX_PAGES_STORED) pages.remove(pages.keys.first())
    }

    companion object {
        private const val MAX_PAGES_STORED = 5

        private fun storageKey(gameId: Int, pageNumber: Int): String = "$KEY_PLIES$gameId.$pageNumber"

        fun toJson(plies: List<Ply>): String = StringBuilder().also { stringBuilder ->
            plies.forEach { ply ->
                ply.toMap().toJson()
                    .let { json -> stringBuilder.append(json) }
            }
        }.toString()
    }
}
