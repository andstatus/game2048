package org.andstatus.game2048.view

import org.andstatus.game2048.model.GameRecord

fun ViewData.showBookmarks(game: GameRecord) = myWindow("goto_bookmark") {
    val columns = listOf("score" to 3.1, "move" to 2.7, "last_changed" to 6.4, "duration" to 4.6)
    val record = game.shortRecord
    val positions = buildList {
        if (record.bookmarks.none { it.plyNumber == record.finalPosition.plyNumber }) {
            add(record.finalPosition)
        }
        addAll(record.bookmarks.sortedByDescending { it.plyNumber })
    }
    val rows = positions.map { position ->
        position to listOf(
            position.score.toString(),
            position.moveNumber.toString(),
            position.startingDateTimeString,
            position.gameClock.playedSecondsString
        )
    }

    scrollableTable(columns, rows) { presenter.onGoToBookmarkClick(it) }
}
