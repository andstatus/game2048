package org.andstatus.game2048.model

import korlibs.io.serialization.json.toJson
import korlibs.time.DateFormat
import korlibs.time.DateTime
import korlibs.time.DateTimeTz
import korlibs.time.parse
import org.andstatus.game2048.MyContext
import org.andstatus.game2048.STUB_GAME_ID

private const val KEY_GAME = "game"
private const val KEY_NOTE = "note"
private const val KEY_ID = "id"
private const val KEY_START = "start"
private const val KEY_FINAL_POSITION = "finalBoard"
private const val KEY_BOOKMARKS = "bookmarks"

class ShortRecord(
    val myContext: MyContext, val board: Board, val note: String, var id: Int, val start: DateTimeTz,
    val finalPosition: GamePosition, val bookmarks: List<GamePosition>
) {

    val isStub = id == STUB_GAME_ID

    override fun toString(): String =
        if (isStub) {
            "Stub"
        } else {
            "id:$id score:${finalPosition.score} ${finalPosition.startingDateTimeString}"
        }

    val jsonFileName: String
        get() =
            "${start.format(FILENAME_FORMAT)}_${finalPosition.score}.game2048.json"

    fun save() {
        if (isStub) return

        toSharedJson().let {
            myContext.storage[keyGameRecord] = it
        }
    }

    fun toSharedJson(): String = toMap().toJson()

    fun toMap(): Map<String, Any> = mapOf(
        KEY_NOTE to note,
        KEY_START to start.format(DateFormat.FORMAT1),
        KEY_FINAL_POSITION to finalPosition.toMap(),
        KEY_BOOKMARKS to bookmarks.map { it.toMap() },
        KEY_ID to id,
        "type" to "org.andstatus.game2048:GameRecord:2",
    )

    val keyGameRecord get() = keyGameRecord(id)

    fun replayedAtPosition(position: GamePosition): ShortRecord =
        ShortRecord(
            myContext, board, note, id, start, position,
            bookmarks.filterNot { it.plyNumber >= position.plyNumber }
        )

    companion object {
        val FILENAME_FORMAT = DateFormat("yyyy-MM-dd-HH-mm")

        fun fromId(myContext: MyContext, id: Int): ShortRecord? =
            myContext.storage.getOrNull(keyGameRecord(id))
                ?.let { fromSharedJson(myContext, SequenceLineReader(sequenceOf(it)), id) }

        private fun keyGameRecord(id: Int) = KEY_GAME + id

        fun sharedJsonToId(json: String, defaultId: Int): Int = json.parseJsonMap()[KEY_ID] as Int? ?: defaultId

        fun fromSharedJson(myContext: MyContext, json: SequenceLineReader, newId: Int): ShortRecord? {
            val aMap = json.parseJsonMap()
            val note: String = aMap[KEY_NOTE] as String? ?: ""
            val start: DateTimeTz = aMap[KEY_START]?.let { DateTime.parse(it as String) } ?: return null

            val finalPosition: GamePosition = aMap[KEY_FINAL_POSITION]
                ?.let { GamePosition.fromJson(json = it, myContext = myContext) }
                ?: return null

            val board = Board(myContext.settings, finalPosition.board.boardSize)
            val bookmarks: List<GamePosition> = aMap[KEY_BOOKMARKS]?.parseJsonArray()
                ?.mapNotNull { GamePosition.fromJson(json = it, myContext = myContext) }
                ?: emptyList()
            return ShortRecord(myContext, board, note, newId, start, finalPosition, bookmarks)
        }

        fun delete(myContext: MyContext, id: Int): Boolean =
            myContext.storage.remove(keyGameRecord(id))
    }
}
