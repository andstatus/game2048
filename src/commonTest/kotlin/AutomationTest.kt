import korlibs.korge.tests.ViewsForTesting
import kotlinx.coroutines.delay
import org.andstatus.game2048.ai.AiAlgorithm
import org.andstatus.game2048.model.GameModeEnum
import kotlin.test.Test
import kotlin.test.assertEquals

class AutomationTest : ViewsForTesting() {
    @Test
    fun stopDuringReplayAnimationPreventsAnotherMove() = myViewsTest(this) {
        generateGame(9)
        presenter.onBackwardsClick()
        waitFor("replay move being animated") {
            presenter.gameMode.modeEnum == GameModeEnum.BACKWARDS && presenter.isPresenting.value
        }

        val startedAnimations = presenter.presentedCounter.value
        val lastPosition = presenter.model.gamePosition
        presenter.onStopClick()

        waitFor("replay stopped") {
            presenter.gameMode.modeEnum == GameModeEnum.WATCH && !presenter.isPresenting.value
        }
        assertEquals(startedAnimations, presenter.presentedCounter.value)
        assertEquals(lastPosition, presenter.model.gamePosition)
    }

    @Test
    fun stopSupersedesAiStartQueuedDuringAnAnimation() = myViewsTest(this) {
        val originalAlgorithm = myContext.settings.aiAlgorithm
        myContext.update { it.copy(aiAlgorithm = AiAlgorithm.RANDOM) }
        try {
            generateGame(7)
            presenter.onUndoClick()
            waitFor("undo being animated") { presenter.isPresenting.value }
            val startedAnimations = presenter.presentedCounter.value
            presenter.onAiStartClick()
            presenter.onAiStopClick()

            waitFor("undo finished") { !presenter.isPresenting.value }
            delay(presenter.gameMode.delayMs.toLong() * 2)
            assertEquals(GameModeEnum.PLAY, presenter.gameMode.modeEnum)
            assertEquals(startedAnimations, presenter.presentedCounter.value)
        } finally {
            myContext.update { it.copy(aiAlgorithm = originalAlgorithm) }
        }
    }
}
