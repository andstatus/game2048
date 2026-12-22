import korlibs.korge.tests.ViewsForTesting
import org.andstatus.game2048.MyContext
import org.andstatus.game2048.model.GamePosition
import org.andstatus.game2048.model.History
import org.andstatus.game2048.model.Piece
import org.andstatus.game2048.model.PlacedPiece
import org.andstatus.game2048.model.Ply
import org.andstatus.game2048.model.PlyAndPosition
import org.andstatus.game2048.model.parseJsonArray
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class MultiPageTest : ViewsForTesting(log = true) {

    @Test
    fun longGameCanBeReplayedAcrossEvictedPages() = myViewsTest(this) {
        val history = presenter.model.history
        val lastPly = 7_001
        val gameId = history.addComputerPlies(lastPly)
        try {
            assertEquals(1_000, history.currentGame.gamePlies[1_000].seconds)
            history.saveCurrent()
            myContext.storage.flush()
            val restored = History(MyContext.load(gameStage))
            assertNotNull(restored.openGame(gameId))

            for (plyNumber in lastPly downTo 2) {
                assertEquals(plyNumber, restored.undo()?.seconds, "Undo at ply $plyNumber")
            }
            assertFalse(restored.canUndo())
            for (plyNumber in 2..lastPly) {
                assertEquals(plyNumber, restored.redo()?.seconds, "Redo at ply $plyNumber")
            }
            assertFalse(restored.canRedo())
        } finally {
            history.deleteCurrent()
        }
    }

    @Test
    fun replayStopsAtMissingFirstPageWithoutMovingThePointer() = myViewsTest(this) {
        val pageSize = myContext.settings.pliesPageSize
        myContext.update { it.copy(pliesPageSize = 4) }
        val history = presenter.model.history
        val gameId = history.addComputerPlies(9)
        try {
            history.saveCurrent()
            myContext.pliesPageData.remove(gameId, 1)
            val restored = History(myContext)
            assertNotNull(restored.openGame(gameId))

            for (plyNumber in 9 downTo 5) {
                assertEquals(plyNumber, restored.undo()?.seconds)
            }
            assertFalse(restored.canUndo())
            assertNull(restored.undo())
            assertEquals(5, restored.redoPlyPointer)
            assertEquals(5, restored.redo()?.seconds)

            restored.redoPlyPointer = 1
            assertFalse(restored.canRedo())
            assertNull(restored.redo())
            assertEquals(1, restored.redoPlyPointer)
        } finally {
            history.deleteCurrent()
            myContext.pliesPageData.remove(gameId, 2)
            myContext.pliesPageData.remove(gameId, 3)
            myContext.update { it.copy(pliesPageSize = pageSize) }
        }
    }

    private fun History.addComputerPlies(count: Int): Int {
        val game = openNewGame()
        val board = game.shortRecord.board
        val piece = PlacedPiece(Piece.N2, board.toSquare(0, 0))
        for (number in 1..count) {
            add(PlyAndPosition(Ply.computerPly(piece, number), GamePosition(board, score = 4, plyNumber = number)))
        }
        return game.id
    }

    @Test
    fun multiPageTest() = myViewsTest(this) {
        val storedPliesPageSize = presenter.model.myContext.settings.pliesPageSize
        val pliesPerPage = 6
        val expectedPages = 3
        val expectedPliesCount = pliesPerPage * expectedPages - 3
        presenter.model.myContext.update {
            it.copy(pliesPageSize = pliesPerPage)
        }
        generateGame(expectedPliesCount)

        val game1 = presenter.model.history.currentGame
        assertEquals(
            expectedPages, game1.gamePlies.lastPage.pageNumber,
            "Generated game pages ${currentGameString()}"
        )

        if (presenter.model.history.recentGames.none { it.id != game1.id }) {
            generateGame(expectedPliesCount + 4)
        }
        presenter.model.history.recentGames.first { it.id != game1.id }.let { shortRecord ->
            waitForNextPresented {
                presenter.onHistoryItemClick(shortRecord.id)
            }
        }

        val headerJson = presenter.model.history.myContext.storage.getOrNull("pliesHead" + game1.id)
            ?.parseJsonArray()
        assertEquals(expectedPages, headerJson?.size, "Generated game pages $game1")

        waitForNextPresented {
            presenter.onHistoryItemClick(game1.id)
        }
        waitFor("Game ${game1.shortRecord} opened") {
            presenter.model.history.currentGame.id == game1.id
        }
        val game2 = presenter.model.history.currentGame
        assertEquals(
            expectedPages, game2.gamePlies.lastPage.pageNumber,
            "Restored from id ${currentGameString()}"
        )

        presenter.model.myContext.update {
            it.copy(pliesPageSize = storedPliesPageSize)
        }
    }
}
