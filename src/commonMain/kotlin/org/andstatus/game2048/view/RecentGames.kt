package org.andstatus.game2048.view

import korlibs.image.font.getTextBounds
import korlibs.image.text.TextAlignment
import korlibs.korge.annotations.KorgeExperimental
import korlibs.korge.ui.uiScrollable
import korlibs.korge.view.Container
import korlibs.korge.view.container
import korlibs.korge.view.position
import korlibs.korge.view.roundRect
import korlibs.korge.view.text
import korlibs.math.geom.RectCorners
import korlibs.math.geom.Size
import org.andstatus.game2048.model.ShortRecord

@OptIn(KorgeExperimental::class)
fun ViewData.showRecentGames(recentGames: List<ShortRecord>) = myWindow("recent_games") {
    val listTop = winTop + cellMargin + buttonSize + buttonMargin
    val itemHeight = buttonSize
    val textSize = defaultTextSize
    val columnKeys = listOf("score", "board_size", "last_changed", "duration", "id", "note")
    val headers = columnKeys.map { stringResources.label(it) }
    val rows = recentGames.sortedByDescending { it.finalPosition.startingDateTime }.map { game ->
        game.id to listOf(
            game.finalPosition.score.toString(),
            stringResources.label(game.board.boardSize.labelKey),
            game.finalPosition.startingDateTimeString,
            game.finalPosition.gameClock.playedSecondsString,
            game.id.toString(),
            game.note
        )
    }

    fun textWidth(value: String): Double = font.getTextBounds(textSize.toDouble(), value).width

    val minimumWidths = listOf(3.1, 2.0, 6.4, 4.6, 1.4, 0.0)
    val columnWidths = minimumWidths.mapIndexed { column, minimumWidth ->
        val headerWidth = textWidth(headers[column])
        val valueWidth = rows.maxOfOrNull { (_, values) -> textWidth(values[column]) } ?: 0.0
        maxOf(textSize * minimumWidth, maxOf(headerWidth, valueWidth) + cellMargin)
    }
    val columnEdges = columnWidths.runningFold(cellMargin.toDouble()) { left, width -> left + width }
    val rowWidth = maxOf(winWidth * 2, columnEdges.last())

    fun Container.oneRow(index: Int, values: List<String>, action: () -> Unit) {
        container {
            roundRect(Size(rowWidth, itemHeight), RectCorners(buttonRadius), fill = gameColors.buttonBackground)
            values.forEachIndexed { column, value ->
                if (value.isNotBlank()) {
                    text(value, textSize, gameColors.buttonText, font, TextAlignment.MIDDLE_LEFT) {
                        position(columnEdges[column], itemHeight / 2)
                    }
                }
            }

            position(0.0f, index * (itemHeight + cellMargin))
            customOnClick { action() }
        }
    }

    uiScrollable(config = {
        position(winLeft + cellMargin, listTop)
        scaledWidth = winWidth - cellMargin * 2
        scaledHeight = winTop + winHeight - listTop - cellMargin
        backgroundColor = gameColors.stageBackground
    }) {
        oneRow(0, headers) {}
        rows.forEachIndexed { index, (id, values) ->
            oneRow(index + 1, values) {
                window.removeFromParent()
                presenter.onHistoryItemClick(id)
            }
        }
    }
}