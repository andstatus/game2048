package org.andstatus.game2048.presenter

import korlibs.time.Stopwatch
import korlibs.time.millisecondsLong
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import org.andstatus.game2048.model.GameModeEnum

internal suspend fun Presenter.showAiTip() {
    val result = aiPlayer.calcNextPly(model.gamePosition)
    if (model.gamePosition === result.initialPosition &&
        gameMode.aiEnabled &&
        gameMode.modeEnum == GameModeEnum.PLAY &&
        !result.isEmpty()
    ) {
        view.mainView.showStatusBar(result)
    }
}

internal suspend fun Presenter.aiPlayLoop() {
    while (gameMode.modeEnum == GameModeEnum.AI_PLAY && !model.noMoreMoves()) {
        val stopWatch = Stopwatch().start()
        delayWhilePresenting()
        if (gameMode.modeEnum != GameModeEnum.AI_PLAY) return
        val result = aiPlayer.calcNextPly(model.gamePosition)
        if (result.isEmpty()) return
        if (model.gamePosition !== result.initialPosition || gameMode.modeEnum != GameModeEnum.AI_PLAY) continue

        if (gameMode.speed in 1..3 || result.takenMillis > 500) {
            view.mainView.showStatusBar(result)
        } else {
            view.mainView.hideStatusBar()
        }
        delay(gameMode.delayMs.toLong() - stopWatch.elapsed.millisecondsLong)
        currentCoroutineContext().ensureActive()
        if (!isPresenting.value &&
            model.gamePosition === result.initialPosition &&
            gameMode.modeEnum == GameModeEnum.AI_PLAY
        ) {
            userMove(result.plyEnum)
        }
    }
}
