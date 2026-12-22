package org.andstatus.game2048.model

import korlibs.math.isOdd
import korlibs.time.DateFormat
import korlibs.time.DateTime
import korlibs.time.DateTimeTz
import korlibs.time.parse
import org.andstatus.game2048.MyContext
import org.andstatus.game2048.model.PlyEnum.Companion.UserPlies
import org.andstatus.game2048.view.BoardSizeEnum
import org.andstatus.game2048.view.BoardSizeEnum.Companion.fromIntSizeOrNull
import kotlin.random.Random

private const val KEY_PLY_NUMBER = "plyNumber"
private const val KEY_PLY_NUMBER_V1 = "moveNumber"
private const val KEY_PIECES = "pieces"
private const val KEY_SCORE = "score"
private const val KEY_DATE_TIME = "time"
private const val KEY_PLAYED_SECONDS = "playedSeconds"
private const val KEY_RETRIES = "retries"

private val SUMMARY_FORMAT = DateFormat("yyyy-MM-dd HH:mm")

/** @author yvolk@yurivolkov.com */
class GamePosition(
    val board: Board,
    val pieces: Array<Piece?> = Array(board.size) { null },
    var score: Int = 0,
    val startingDateTime: DateTimeTz = DateTimeTz.nowLocal(),
    val gameClock: GameClock = GameClock(),
    var retries: Int = 0,
    var plyNumber: Int = 0
) {

    val startingDateTimeString get() = startingDateTime.format(SUMMARY_FORMAT)

    val moveNumber: Int
        get() {
            if (plyNumber < 2) return 1
            return (if (plyNumber.isOdd) (plyNumber + 1) else (plyNumber + 2)) / 2
        }

    fun copy(): GamePosition = GamePosition(
        board, pieces.copyOf(), score, startingDateTime, gameClock.copy(), retries, plyNumber
    )

    fun newEmpty() = GamePosition(board)

    private fun forAutoPlaying(seconds: Int, isForward: Boolean) = GamePosition(
        board,
        pieces.copyOf(),
        score,
        startingDateTime,
        if (seconds == 0) gameClock.copy() else GameClock(seconds),
        retries,
        plyNumber + (if (isForward) 1 else -1)
    )

    private fun forNextPly() = GamePosition(
        board, pieces.copyOf(), score, DateTimeTz.nowLocal(), gameClock, retries, plyNumber + 1
    )

    fun composerPly(position: GamePosition, isRedo: Boolean = false): PlyAndPosition {
        val ply = Ply.composerPly(position)
        return play(ply, isRedo)
    }

    fun randomComputerPly(piece: Piece = randomComputerPiece()): PlyAndPosition {
        return getRandomFreeSquare()?.let { square ->
            PlacedPiece(piece, square)
        }?.let { computerPly(it) } ?: board.emptyPosition
    }

    private fun randomComputerPiece() = if (Random.nextDouble() < 0.9) Piece.N2 else Piece.N4

    fun computerPly(placedPiece: PlacedPiece): PlyAndPosition {
        return placedPiece.let {
            val ply = Ply.computerPly(it, gameClock.playedSeconds)
            play(ply, false)
        }
    }

    fun userPly(plyEnum: PlyEnum, prevAttempt: Ply? = null): PlyAndPosition = if (!UserPlies.contains(plyEnum)) {
        board.emptyPosition
    } else {
        with(forNextPly()) {
            val pieceMoves = mutableListOf<PieceMove>()
            val direction = plyEnum.reverseDirection()
            var square: Square? = board.firstSquareToIterate(direction)
            while (square != null) {
                val found = nextPlacedPieceInThe(square, direction)
                if (found == null) {
                    square = square.nextToIterate(direction)
                } else {
                    set(found.square, null)
                    val next = nextPlacedPieceInThe(found.square, direction)
                    if (next != null && found.piece == next.piece) { // merge equal blocks
                        val merged = found.piece.next()
                        set(square, merged)
                        set(next.square, null)
                        pieceMoves += PieceMoveMerge(found, next, PlacedPiece(merged, square)).also {
                            score += it.points()
                        }
                        if (!board.allowResultingTileToMerge) {
                            square = square.nextToIterate(direction)
                        }
                    } else {
                        if (found.square != square) {
                            pieceMoves += PieceMoveOne(found, square).also {
                                score += it.points()
                            }
                        }
                        set(square, found.piece)
                        square = square.nextToIterate(direction)
                    }
                }
            }
            val plyRetries = if (prevAttempt == null) 0 else prevAttempt.retries + 1
            val ply = Ply.userPly(plyEnum, gameClock.playedSeconds, plyRetries, pieceMoves)
            retries += ply.retries
            if (ply.isValid(board)) {
                PlyAndPosition(ply, this)
            } else {
                board.emptyPosition
            }
        }
    }

    /** Starting from the square, search for a block in the direction */
    private fun nextPlacedPieceInThe(square: Square, direction: Direction): PlacedPiece? {
        var square1: Square? = square
        while (square1 != null) {
            val square2: Square = square1
            get(square2)?.let {
                return PlacedPiece(it, square2)
            }
            square1 = square2.nextInThe(direction)
        }
        return null
    }

    fun play(ply: Ply, isRedo: Boolean = false): PlyAndPosition =
        (if (isRedo) forAutoPlaying(ply.seconds, true) else forNextPly()).apply {
            ply.pieceMoves.forEach { move ->
                score += move.points()
                when (move) {
                    is PieceMovePlace -> {
                        set(move.first.square, move.first.piece)
                    }

                    is PieceMoveLoad -> {
                        return PlyAndPosition(ply, move.position.copy())
                    }

                    is PieceMoveOne -> {
                        set(move.first.square, null)
                        set(move.destination, move.first.piece)
                    }

                    is PieceMoveMerge -> {
                        set(move.first.square, null)
                        set(move.second.square, null)
                        set(move.merged.square, move.merged.piece)
                    }

                    is PieceMoveDelay -> Unit
                }
            }
            retries += ply.retries
        }.let {
            PlyAndPosition(ply, it)
        }

    fun playReversed(ply: Ply): PlyAndPosition {
        val newPosition = forAutoPlaying(ply.seconds, false)

        newPosition.retries -= ply.retries
        ply.pieceMoves.asReversed().forEach { move ->
            newPosition.score -= move.points()
            when (move) {
                is PieceMovePlace -> {
                    newPosition[move.first.square] = null
                }

                is PieceMoveLoad -> {
                    return PlyAndPosition(ply, move.position.copy())
                }

                is PieceMoveOne -> {
                    newPosition[move.destination] = null
                    newPosition[move.first.square] = move.first.piece
                }

                is PieceMoveMerge -> {
                    newPosition[move.merged.square] = null
                    newPosition[move.second.square] = move.second.piece
                    newPosition[move.first.square] = move.first.piece
                }

                is PieceMoveDelay -> Unit
            }
        }
        return PlyAndPosition(
            ply,
            with(newPosition) {
                GamePosition(board, pieces, score, startingDateTime, gameClock, retries, plyNumber)
            }
        )
    }

    private fun getRandomFreeSquare(): Square? = freeCount().let {
        if (it == 0) null else findFreeSquare(Random.nextInt(it))
    }

    private fun findFreeSquare(freeIndToFind: Int): Square? {
        var freeInd = -1
        board.array.forEach { square ->
            if (pieces[square.ind] == null) {
                freeInd++
                if (freeInd == freeIndToFind) return square
            }
        }
        return null
    }

    fun placedPieces(): List<PlacedPiece> = board.array.mapNotNull { square ->
        pieces[square.ind]?.let { piece -> PlacedPiece(piece, square) }
    }

    fun freeCount(): Int = pieces.count { it == null }

    fun noMoreMoves(): Boolean {
        board.array.forEach { square ->
            pieces[square.ind]?.let { piece ->
                if (square.hasMove(piece)) return false
            } ?: return false
        }
        return true
    }

    private fun Square.hasMove(piece: Piece): Boolean {
        return hasMoveInThe(piece, Direction.LEFT) ||
            hasMoveInThe(piece, Direction.RIGHT) ||
            hasMoveInThe(piece, Direction.UP) ||
            hasMoveInThe(piece, Direction.DOWN)
    }

    private fun Square.hasMoveInThe(piece: Piece, direction: Direction): Boolean = nextInThe(direction)
        ?.let { square -> get(square)?.let { it == piece } ?: true }
        ?: false

    operator fun get(square: Square): Piece? = pieces[square.ind]

    operator fun set(square: Square, value: Piece?) {
        pieces[square.ind] = value
    }

    fun toMap(): Map<String, Any> = mapOf(
        KEY_PLY_NUMBER to plyNumber,
        KEY_PIECES to pieces.map { it?.id ?: 0 },
        KEY_SCORE to score,
        KEY_DATE_TIME to startingDateTime.format(DateFormat.FORMAT1),
        KEY_PLAYED_SECONDS to gameClock.playedSeconds
    ).let {
        if (retries == 0) it else it + (KEY_RETRIES to retries)
    }

    override fun toString(): String = "$plyNumber. pieces:" + pieces.mapIndexed { ind, piece ->
        ind.toString() + ":" + (piece ?: "-")
    } + ", score:$score, time:${startingDateTime.format(DateFormat.FORMAT1)}, retries:$retries"

    companion object {

        fun fromJson(boardIn: Board? = null, json: Any, myContext: MyContext? = null): GamePosition? {
            val aMap: Map<String, Any> = json.parseJsonMap()
            val pieces: Array<Piece?> = aMap[KEY_PIECES]?.parseJsonArray()
                ?.map { Piece.fromId(it as Int) }?.toTypedArray()
                ?: return null
            val boardSize: BoardSizeEnum = fromIntSizeOrNull(pieces.size) ?: return null
            val board = boardIn?.also { if (it.boardSize != boardSize) return null }
                ?: myContext?.let { Board(myContext.settings, boardSize) }
                ?: throw IllegalArgumentException("No Board or Settings provided")
            val score: Int = aMap[KEY_SCORE] as Int? ?: return null
            val dateTime: DateTimeTz = aMap[KEY_DATE_TIME]?.let { DateTime.parse(it as String) } ?: return null
            val playedSeconds: Int = aMap[KEY_PLAYED_SECONDS] as Int? ?: 0
            val retries: Int = aMap[KEY_RETRIES] as Int? ?: 0
            val plyNumber: Int = aMap[KEY_PLY_NUMBER] as Int? ?: aMap[KEY_PLY_NUMBER_V1] as Int? ?: 0
            return GamePosition(
                board,
                pieces,
                score,
                dateTime,
                GameClock(playedSeconds),
                retries,
                plyNumber
            )
        }
    }
}
