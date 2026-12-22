package org.andstatus.game2048.model

private const val KEY_PIECE_MOVE_ENUM = "move"
private const val KEY_PIECE_MOVE_ENUM_V1 = "moveName"
private const val KEY_FIRST = "first"
private const val KEY_SECOND = "second"
private const val KEY_MERGED = "merged"
private const val KEY_DESTINATION = "destination"
private const val KEY_POSITION = "board"

sealed class PieceMove(val pieceMoveEnum: PieceMoveEnum) {
    open fun points() = 0

    fun toMap(): Map<String, Any> = when (this) {
        is PieceMoveOne -> mapOf(
            KEY_PIECE_MOVE_ENUM to pieceMoveEnum.id,
            KEY_FIRST to first.toMap(),
            KEY_DESTINATION to destination.toMap()
        )

        is PieceMoveMerge -> mapOf(
            KEY_PIECE_MOVE_ENUM to pieceMoveEnum.id,
            KEY_FIRST to first.toMap(),
            KEY_SECOND to second.toMap(),
            KEY_MERGED to merged.toMap()
        )

        is PieceMovePlace -> mapOf(
            KEY_PIECE_MOVE_ENUM to pieceMoveEnum.id,
            KEY_FIRST to first.toMap()
        )

        is PieceMoveLoad -> mapOf(
            KEY_PIECE_MOVE_ENUM to pieceMoveEnum.id,
            KEY_POSITION to position.toMap()
        )

        is PieceMoveDelay -> emptyMap()
    }

    companion object {
        fun fromJson(board: Board, json: Any): PieceMove? {
            val aMap: Map<String, Any> = json.parseJsonMap()
            val moveEnum =
                (aMap[KEY_PIECE_MOVE_ENUM] ?: aMap[KEY_PIECE_MOVE_ENUM_V1])?.let { PieceMoveEnum.fromId(it as String) }
            return when (moveEnum) {
                PieceMoveEnum.ONE -> {
                    val first = aMap[KEY_FIRST]?.let { PlacedPiece.fromJson(board, it) }
                    val destination = aMap[KEY_DESTINATION]?.let { Square.fromJson(board, it) }
                    return if (first != null && destination != null) {
                        PieceMoveOne(first, destination)
                    } else {
                        null
                    }
                }

                PieceMoveEnum.MERGE -> {
                    val first = aMap[KEY_FIRST]?.let { PlacedPiece.fromJson(board, it) }
                    val second = aMap[KEY_SECOND]?.let { PlacedPiece.fromJson(board, it) }
                    val merged = aMap[KEY_MERGED]?.let { PlacedPiece.fromJson(board, it) }
                    return if (first != null && second != null && merged != null) {
                        PieceMoveMerge(first, second, merged)
                    } else {
                        null
                    }
                }

                PieceMoveEnum.PLACE -> {
                    val first = aMap[KEY_FIRST]?.let { PlacedPiece.fromJson(board, it) }
                    return if (first != null) {
                        PieceMovePlace(first)
                    } else {
                        null
                    }
                }

                PieceMoveEnum.LOAD -> {
                    val position = aMap[KEY_POSITION]?.let { GamePosition.fromJson(board, it) }
                    return if (position != null) {
                        PieceMoveLoad(position)
                    } else {
                        null
                    }
                }

                PieceMoveEnum.DELAY -> null
                null -> null
            }
        }
    }
}

data class PieceMoveOne(val first: PlacedPiece, val destination: Square) : PieceMove(PieceMoveEnum.ONE)
data class PieceMoveMerge(val first: PlacedPiece, val second: PlacedPiece, val merged: PlacedPiece) :
    PieceMove(PieceMoveEnum.MERGE) {
    override fun points() = first.piece.value + second.piece.value
}

data class PieceMovePlace(val first: PlacedPiece) : PieceMove(PieceMoveEnum.PLACE)
data class PieceMoveLoad(val position: GamePosition) : PieceMove(PieceMoveEnum.LOAD) {
    override fun points() = position.score
}

data class PieceMoveDelay(val delayMs: Int) : PieceMove(PieceMoveEnum.DELAY)
