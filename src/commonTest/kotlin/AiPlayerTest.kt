import korlibs.graphics.AG
import korlibs.graphics.log.AGDummy
import korlibs.korge.tests.ViewsForTesting
import kotlinx.coroutines.withTimeout
import org.andstatus.game2048.KEY_CURRENT_GAME_ID
import org.andstatus.game2048.ai.AiAlgorithm
import org.andstatus.game2048.ai.AiPlayer
import org.andstatus.game2048.model.GameModeEnum
import org.andstatus.game2048.model.GamePosition
import org.andstatus.game2048.model.GameRecord
import org.andstatus.game2048.model.Piece
import org.andstatus.game2048.view.BoardSizeEnum
import org.andstatus.game2048.view.MainView
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

class AiPlayerTest : ViewsForTesting() {
    override fun createAg(): AG = AGDummy()

    @Test
    fun aiModesAfterChangingBoardSize() = myViewsTest(this) {
        val originalSettings = myContext.settings
        val originalGameId = myContext.currentGameId
        generateGame(7)
        waitForNextPresented { presenter.onToStartClick() }

        val nextSize = if (boardSize != BoardSizeEnum.SIZE5) BoardSizeEnum.SIZE5 else BoardSizeEnum.SIZE8
        presenter.onSelectBoardSize(nextSize)
        waitFor("New board after resizing") {
            gameStage.children.filterIsInstance<MainView>().any { it !== mainView }
        }
        val replacement = gameStage.children.filterIsInstance<MainView>().single().boardView.viewData
        val player = replacement.presenter
        val history = player.model.history
        val testGames = mutableSetOf(history.currentGame.id)
        try {
            replacement.waitForMainViewShown(false)
            val board = replacement.presenter.model.gamePosition.board
            assertEquals(nextSize, board.boardSize)
            val position = GamePosition(board).apply {
                this[board.toSquare(1, 1)] = Piece.N2
                this[board.toSquare(2, 2)] = Piece.N4
            }
            for (algorithm in listOf(AiAlgorithm.MAX_EMPTY_BLOCKS_OF_N_MOVES, AiAlgorithm.MAX_SCORE_OF_N_MOVES)) {
                replacement.myContext.update { it.copy(aiAlgorithm = algorithm) }
                val result = replacement.presenter.aiPlayer.calcNextPly(position)
                assertFalse(result.isEmpty(), "No move from $algorithm")
                assertFalse(position.userPly(result.plyEnum).ply.isEmpty(), "Invalid move from $algorithm")
                assertSame(position, result.initialPosition)
            }

            for (algorithm in AiAlgorithm.entries) {
                replacement.myContext.update { it.copy(aiAlgorithm = algorithm) }
                replacement.waitForNextPresented { player.onTryAgainClick() }
                testGames += history.currentGame.id

                val startMove = player.model.moveNumber
                val moves = if (algorithm == AiAlgorithm.MAX_EMPTY_BLOCKS_OF_N_MOVES) 8 else 4
                player.onAiStartClick()
                withTimeout(20_000) {
                    waitFor("$moves automatic moves with $algorithm") { player.model.moveNumber >= startMove + moves }
                    player.onAiStopClick()
                    waitFor("$algorithm stopped") { player.gameMode.modeEnum == GameModeEnum.PLAY }
                }
            }
        } finally {
            replacement.close()
            testGames.forEach { GameRecord.delete(replacement.myContext, it) }
            if (originalGameId == null) {
                myContext.storage.remove(KEY_CURRENT_GAME_ID)
            } else {
                myContext.storage[KEY_CURRENT_GAME_ID] = originalGameId
            }
            myContext.update { it.copy(boardSize = originalSettings.boardSize, aiAlgorithm = originalSettings.aiAlgorithm) }
        }
    }

    @Test
    fun aiPlayerTest() = myViewsTest(this) {
        val storedAiAlgorithm = presenter.model.myContext.settings.aiAlgorithm
        presenter.model.myContext.update {
            it.copy(aiAlgorithm = AiAlgorithm.LONGEST_RANDOM_PLAY)
        }
        val expectedPliesCount = 15
        generateGame(expectedPliesCount)

        val position1 = presenter.model.gamePosition.copy()
        val aiPlayer = AiPlayer(myContext)
        val aiResult = aiPlayer.calcNextPly(position1)
        assertTrue(
            aiResult.maxPosition.score > 100,
            aiResult.toString() +
                ", maxPosition: " + aiResult.maxPosition.toString()
        )

        presenter.model.myContext.update {
            it.copy(aiAlgorithm = storedAiAlgorithm)
        }
    }
}
