package org.andstatus.game2048.model

import korlibs.time.DateTimeTz
import korlibs.time.weeks
import kotlinx.atomicfu.AtomicInt
import kotlinx.atomicfu.AtomicRef
import kotlinx.atomicfu.atomic
import kotlinx.coroutines.coroutineScope
import org.andstatus.game2048.KEY_CURRENT_GAME_ID
import org.andstatus.game2048.MyContext
import org.andstatus.game2048.STUB_GAME_ID
import org.andstatus.game2048.model.GameRecord.Companion.makeGameRecord
import org.andstatus.game2048.myLog
import org.andstatus.game2048.myMeasuredIt
import kotlin.math.max

const val KEY_GAME_MODE = "gameMode"

/** @author yvolk@yurivolkov.com */
class History(
    val myContext: MyContext
) {
    private val stubGame: GameRecord = GameRecord.newEmpty(myContext, STUB_GAME_ID).load()
    private val recentGamesRef: AtomicRef<List<ShortRecord>> = atomic(emptyList())
    val recentGames get() = recentGamesRef.value
    private val currentGameRef: AtomicRef<GameRecord> = atomic(stubGame)
    val currentGame: GameRecord get() = currentGameRef.value

    // 1. Info on previous games
    private val bestScoreStoredRef: AtomicInt = atomic(0)
    val bestScore: Int get() = max(currentGame.score, bestScoreStoredRef.value)

    // 2. This game, see for the inspiration https://en.wikipedia.org/wiki/Portable_Game_Notation

    /** 0 means that the pointer is turned off */
    var redoPlyPointer: Int = 0
    val gameMode: GameMode = GameMode().apply {
        modeEnum = GameModeEnum.fromId(myContext.storage.getOrNull(KEY_GAME_MODE) ?: "").let {
            when (it) {
                GameModeEnum.AI_PLAY, GameModeEnum.PLAY -> GameModeEnum.PLAY
                else -> GameModeEnum.WATCH
            }
        }
    }

    companion object {
        suspend fun load(myContext: MyContext): History = coroutineScope {
            History(myContext).also { history ->
                myContext.currentGameId?.let { gameId ->
                    myMeasuredIt("Current game loaded") {
                        history.openGame(gameId)
                    }
                }
            }
        }
    }

    private fun ensureRecentGames(): History = if (recentGames.isEmpty()) loadRecentGames() else this

    fun loadRecentGames(): History {
        myMeasuredIt("Recent games loaded") {
            recentGamesRef.value = myContext.settings.gameIdsRange.fold(emptyList()) { acc, ind ->
                ShortRecord.fromId(myContext, ind)
                    ?.let { acc + it } ?: acc
            }
            "${recentGames.size} records"
        }
        return this
    }

    fun openNewGame(): GameRecord = GameRecord.newEmpty(myContext, idForNewGame()).load().let {
        openGameRecord(it, it.id) ?: throw IllegalStateException("Failed to open new game")
    }

    fun openGame(id: Int): GameRecord? =
        currentGame.let {
            if (it.id == id) {
                return it
            } else {
                null
            }
        }
            ?: GameRecord.fromId(myContext, id)
                ?.also { openGameRecord(it, id) }

    fun openGameRecord(gameIn: GameRecord?, id: Int): GameRecord? = gameIn
        ?.also { game ->
            if (game.id == id) {
                myLog("Opened game $game")
            } else {
                myLog("Fixed id $id while opening game $game")
                game.id = id
            }
            currentGameRef.value = game
            myContext.storage[KEY_CURRENT_GAME_ID] = game.id
            bestScoreStoredRef.value = myContext.storage.getInt(game.boardSize.keyBest, 0)
            saveBestScore(game)
            gameMode.modeEnum =
                if (game.shortRecord.finalPosition.noMoreMoves()) GameModeEnum.WATCH else GameModeEnum.PLAY
        }
        ?: run {
            myLog("Failed to open game $id")
            null
        }

    fun saveCurrent() {
        myContext.storage[KEY_GAME_MODE] = gameMode.modeEnum.id
        val game = currentGame
        if (!game.canBeSaved) return

        myMeasuredIt("Game saved") {
            saveBestScore(game)
            game.save()
            myContext.storage[KEY_CURRENT_GAME_ID] = game.id
            game
        }
        loadRecentGames()
    }

    private fun saveBestScore(game: GameRecord) {
        (game.score).let { score ->
            if (bestScoreStoredRef.value < score) {
                myContext.storage[game.boardSize.keyBest] = score
                bestScoreStoredRef.value = score
            }
        }
    }

    fun idForNewGame(): Int = ensureRecentGames()
        .let { idToDelete() ?: unusedGameId() }
        .also {
            deleteGame(it)
            myLog("idForNewGame: $it")
        }

    private fun idToDelete() = if (recentGames.size > myContext.settings.maxOlderGames) {
        val keepAfter = DateTimeTz.nowLocal().minus(1.weeks)
        val olderGames = recentGames.filterNot {
            it.finalPosition.startingDateTime >= keepAfter || it.id == currentGame.id
        }
        when {
            olderGames.size > 20 -> olderGames.minByOrNull { it.finalPosition.score }?.id
            recentGames.size >= myContext.settings.gameIdsRange.last -> recentGames.minByOrNull { it.finalPosition.score }?.id
            else -> null
        }
    } else {
        null
    }

    private fun unusedGameId() = myContext.settings.gameIdsRange.filterNot { it == currentGame.id }
        .find { id -> recentGames.none { it.id == id } }
        ?: recentGames.filterNot { it.id == currentGame.id }
            .minByOrNull { it.finalPosition.startingDateTime }?.id
        ?: throw IllegalStateException("Failed to find unusedGameId")

    fun deleteCurrent() = deleteGame(currentGame.id)

    private fun deleteGame(id: Int) {
        recentGamesRef.value = recentGames.filterNot { it.id == id }
        if (currentGame.id == id) {
            currentGameRef.value = latestOtherGame(id) ?: stubGame
        }
        GameRecord.delete(myContext, id)
    }

    private fun latestOtherGame(notTheId: Int): GameRecord? = recentGames
        .filterNot { it.id == notTheId }
        .maxByOrNull { it.finalPosition.startingDateTime }
        ?.makeGameRecord()

    val plyToRedo: Ply?
        get() = currentGame.gamePlies.getOrNull(redoPlyPointer)

    fun add(position: PlyAndPosition) = currentGame.let { game ->
        currentGameRef.value = when (position.ply.plyEnum) {
            PlyEnum.LOAD -> game.replayedAtPosition(position.position)
            else -> {
                val bookmarksNew = when {
                    redoPlyPointer < 1 -> {
                        game.shortRecord.bookmarks
                    }

                    redoPlyPointer == 1 -> {
                        emptyList()
                    }

                    else -> {
                        game.shortRecord.bookmarks.filterNot { it.plyNumber >= redoPlyPointer }
                    }
                }
                val gamePliesNew = when {
                    redoPlyPointer < 1 -> {
                        game.gamePlies
                    }

                    redoPlyPointer == 1 -> {
                        GamePlies(game.shortRecord, emptySequenceLineReader)
                    }

                    else -> {
                        game.gamePlies.take(redoPlyPointer - 1)
                    }
                } + position.ply
                with(game.shortRecord) {
                    GameRecord(
                        ShortRecord(myContext, board, note, id, start, position.position, bookmarksNew),
                        gamePliesNew
                    )
                }
            }
        }
        redoPlyPointer = 0
    }

    fun createBookmark(gamePosition: GamePosition) = currentGame.let { game ->
        currentGameRef.value = with(game.shortRecord) {
            GameRecord(
                ShortRecord(
                    myContext, board, note, id, start, finalPosition,
                    bookmarks.filter { it.plyNumber != gamePosition.plyNumber } +
                        gamePosition.copy()
                ),
                game.gamePlies
            )
        }
    }

    fun deleteBookmark(gamePosition: GamePosition) = currentGame.let { game ->
        currentGameRef.value = with(game.shortRecord) {
            GameRecord(
                ShortRecord(
                    myContext, board, note, id, start, finalPosition,
                    bookmarks.filterNot { it.plyNumber == gamePosition.plyNumber }
                ),
                game.gamePlies
            )
        }
    }

    fun canUndo(): Boolean = previousPly(currentGame.gamePlies) != null

    fun undo(): Ply? {
        val plies = currentGame.gamePlies
        return previousPly(plies)?.also {
            redoPlyPointer = previousPlyNumber(plies)
        }
    }

    private fun previousPlyNumber(plies: GamePlies): Int =
        if (redoPlyPointer < 1) plies.size else redoPlyPointer - 1

    private fun previousPly(plies: GamePlies): Ply? {
        if (!myContext.settings.allowUndo || redoPlyPointer in 1..2 || plies.size <= 1) return null

        return plies.getOrNull(previousPlyNumber(plies))
            ?.takeIf { redoPlyPointer > 2 || it.player == PlayerEnum.COMPUTER }
    }

    fun canRedo(): Boolean = plyToRedo != null

    fun redo(): Ply? {
        val plies = currentGame.gamePlies
        if (redoPlyPointer !in 0..plies.size) redoPlyPointer = 0
        return plies.getOrNull(redoPlyPointer)?.also {
            redoPlyPointer = if (redoPlyPointer < plies.size) redoPlyPointer + 1 else 0
        }
    }

    fun gotoBookmark(position: GamePosition) = currentGame.let { game ->
        redoPlyPointer = if (position.plyNumber >= game.shortRecord.finalPosition.plyNumber) {
            0
        } else {
            position.plyNumber + 1
        }
    }
}
