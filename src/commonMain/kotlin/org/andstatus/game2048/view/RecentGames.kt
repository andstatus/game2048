package org.andstatus.game2048.view

import org.andstatus.game2048.model.ShortRecord

fun ViewData.showRecentGames(recentGames: List<ShortRecord>) = myWindow("recent_games") {
    val columns = listOf(
        "score" to 3.1, "board_size" to 2.0, "last_changed" to 6.4,
        "duration" to 4.6, "id" to 1.4, "note" to 0.0
    )
    val rows = recentGames.sortedByDescending { it.finalPosition.startingDateTime }.map { game ->
        game.id to listOf(
            game.finalPosition.score.toString(),
            stringResources.label(game.board.boardSize.labelKey),
            game.finalPosition.startingDateTimeString,
            game.finalPosition.gameClock.playedSecondsString,
            game.id.toString(),
            game.note.replace('\r', ' ').replace('\n', ' ')
        )
    }

    scrollableTable(columns, rows) { presenter.onHistoryItemClick(it) }
}
