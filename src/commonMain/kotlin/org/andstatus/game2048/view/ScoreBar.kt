package org.andstatus.game2048.view

import korlibs.image.text.TextAlignment
import korlibs.korge.input.onClick
import korlibs.korge.view.Container
import korlibs.korge.view.Text
import korlibs.korge.view.addTo
import korlibs.korge.view.align.centerXOn
import korlibs.korge.view.position
import korlibs.korge.view.positionY
import korlibs.korge.view.roundRect
import korlibs.korge.view.text
import korlibs.math.geom.RectCorners
import korlibs.math.geom.Size
import kotlin.math.abs

fun ViewData.setupScoreBar(): ScoreBar {
    return ScoreBar(this)
}

class ScoreBar(val viewData: ViewData) : Container() {
    val gameTime: Text
    val moveNumber: Text
    var score: Text
    val bestScore: Text
    val retries: Text

    init {
        with(viewData) {
            val scoreButtonWidth = (viewData.boardWidth - 2 * buttonMargin) / 3
            val barTopInd = 1
            val textYLabelPadding = 28 * gameScale
            val textYPadding = textYLabelPadding * 0.6
            val scoreLabelSize = buttonSize * 0.53f
            val scoreTextSize = buttonSize * 0.66f

            fun scoreLabel(key: String, x: Float, y: Float) {
                val label = stringResources.label(key)
                val size = font.fitTextSize(label, scoreLabelSize, (scoreButtonWidth - 2 * cellMargin).toDouble())
                text(label, size, gameColors.buttonLabelText, font, TextAlignment.MIDDLE_CENTER) {
                    position(x + scoreButtonWidth / 2, y + textYLabelPadding)
                }
            }

            var posX = statusBarLeft
            val bgScore = roundRect(Size(scoreButtonWidth, buttonSize), RectCorners(buttonRadius), fill = gameColors.buttonBackground) {
                position(posX, buttonYs[barTopInd + 1])
            }
            scoreLabel("score_upper", posX, buttonYs[barTopInd + 1])
            score = text("", scoreTextSize, gameColors.buttonText, font, TextAlignment.MIDDLE_CENTER) {
                centerXOn(bgScore)
                positionY(buttonYs[barTopInd + 1] + scoreLabelSize + textYPadding)
            }

            val bgRetries = roundRect(Size(scoreButtonWidth, buttonSize), RectCorners(buttonRadius), fill = gameColors.buttonBackground) {
                position(posX, buttonYs[barTopInd + 2])
            }
            scoreLabel("retries", posX, buttonYs[barTopInd + 2])
            retries = text("", scoreTextSize, gameColors.buttonText, font, TextAlignment.MIDDLE_CENTER) {
                centerXOn(bgRetries)
                positionY(buttonYs[barTopInd + 2] + scoreLabelSize + textYPadding)
            }

            posX += scoreButtonWidth + buttonMargin
            val bgBest = roundRect(Size(scoreButtonWidth, buttonSize), RectCorners(buttonRadius), fill = gameColors.buttonBackground) {
                position(posX, buttonYs[barTopInd + 1])
            }
            scoreLabel("best", posX, buttonYs[barTopInd + 1])
            bestScore = text("", scoreTextSize, gameColors.buttonText, font, TextAlignment.MIDDLE_CENTER) {
                centerXOn(bgBest)
                positionY(buttonYs[barTopInd + 1] + scoreLabelSize + textYPadding)
            }

            posX += scoreButtonWidth + buttonMargin
            val bgMove = roundRect(Size(scoreButtonWidth, buttonSize), RectCorners(buttonRadius), fill = gameColors.buttonBackground) {
                position(posX, buttonYs[barTopInd + 1])
                onClick {
                    presenter.onMoveButtonClick()
                }
            }
            scoreLabel("move_upper", posX, buttonYs[barTopInd + 1])
            moveNumber = text("", scoreTextSize, gameColors.buttonText, font, TextAlignment.MIDDLE_CENTER) {
                centerXOn(bgMove)
                positionY(buttonYs[barTopInd + 1] + scoreLabelSize + textYPadding)
            }

            val bgTime = roundRect(Size(scoreButtonWidth, buttonSize), RectCorners(buttonRadius), fill = gameColors.buttonBackground) {
                position(posX, buttonYs[barTopInd + 2])
            }
            scoreLabel("time", posX, buttonYs[barTopInd + 2])
            gameTime = text("00:00:00", scoreLabelSize, gameColors.buttonText, font, TextAlignment.MIDDLE_CENTER) {
                centerXOn(bgTime)
                positionY(buttonYs[barTopInd + 2] + scoreLabelSize + textYPadding)
            }
        }
    }

    fun show(parent: Container, playSpeed: Int) {
        addTo(parent)
        moveNumber.text = viewData.presenter.model.moveNumber.toString() +
            (if (playSpeed < 0) " «" else "") +
            (if (playSpeed > 0) " »" else "") +
            (if (playSpeed != 0) abs(playSpeed) else "")
        bestScore.text = viewData.presenter.bestScore.toString()
        score.text = viewData.presenter.score.toString()
        retries.text = viewData.presenter.retries.toString()
    }
}
