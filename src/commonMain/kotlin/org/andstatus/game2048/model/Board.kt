package org.andstatus.game2048.model

import org.andstatus.game2048.Settings
import org.andstatus.game2048.view.BoardSizeEnum

class Board(settings: Settings, val boardSize: BoardSizeEnum) {
    val allowUsersMoveWithoutBlockMoves = settings.allowUsersMoveWithoutBlockMoves
    val allowResultingTileToMerge = settings.allowResultingTileToMerge
    val width get() = boardSize.width
    val height get() = boardSize.height
    val size get() = boardSize.size
    val array: Array<Square> = Array(size) { ind ->
        Square(ind % width, (ind - ind % width) / width)
    }
    val emptyPosition = PlyAndPosition(Ply.emptyPly, GamePosition(this))

    init {
        for (ind in (0..size - 1)) {
            val square = array[ind]
            square.ind = ind

            square.nextToIterate[0] = square.nextSquareToIterate(Direction.LEFT)
            square.nextToIterate[1] = square.nextSquareToIterate(Direction.RIGHT)
            square.nextToIterate[2] = square.nextSquareToIterate(Direction.UP)
            square.nextToIterate[3] = square.nextSquareToIterate(Direction.DOWN)

            square.nextInDirections[0] = square.nextSquareInDirection(Direction.LEFT)
            square.nextInDirections[1] = square.nextSquareInDirection(Direction.RIGHT)
            square.nextInDirections[2] = square.nextSquareInDirection(Direction.UP)
            square.nextInDirections[3] = square.nextSquareInDirection(Direction.DOWN)
        }
    }

    fun firstSquareToIterate(direction: Direction) = when (direction) {
        Direction.LEFT, Direction.UP -> toSquare(width - 1, height - 1)
        Direction.RIGHT, Direction.DOWN -> toSquare(0, 0)
    }

    private fun Square.nextSquareToIterate(direction: Direction): Square? =
        when (direction) {
            Direction.LEFT -> when {
                x > 0 -> toSquare(x - 1, y)
                y > 0 -> toSquare(width - 1, y - 1)
                else -> null
            }

            Direction.RIGHT -> when {
                x < width - 1 -> toSquare(x + 1, y)
                y < height - 1 -> toSquare(0, y + 1)
                else -> null
            }

            Direction.UP -> when {
                y > 0 -> toSquare(x, y - 1)
                x > 0 -> toSquare(x - 1, height - 1)
                else -> null
            }

            Direction.DOWN -> when {
                y < height - 1 -> toSquare(x, y + 1)
                x < width - 1 -> toSquare(x + 1, 0)
                else -> null
            }
        }

    private fun Square.nextSquareInDirection(direction: Direction): Square? =
        when (direction) {
            Direction.LEFT -> if (x > 0) toSquare(x - 1, y) else null
            Direction.RIGHT -> if (x < width - 1) toSquare(x + 1, y) else null
            Direction.UP -> if (y > 0) toSquare(x, y - 1) else null
            Direction.DOWN -> if (y < height - 1) toSquare(x, y + 1) else null
        }

    fun toSquare(x: Int, y: Int): Square = array[x + y * width]
}
