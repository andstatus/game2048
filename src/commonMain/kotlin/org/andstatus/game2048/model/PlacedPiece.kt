package org.andstatus.game2048.model

private const val KEY_PIECE = "piece"
private const val KEY_SQUARE = "square"

data class PlacedPiece(val piece: Piece, val square: Square) {
    fun toMap(): Map<String, Any> = mapOf(
        KEY_PIECE to piece.id,
        KEY_SQUARE to square.toMap()
    )

    companion object {
        fun fromJson(board: Board, json: Any): PlacedPiece? {
            val aMap: Map<String, Any> = json.parseJsonMap()
            val piece = aMap[KEY_PIECE]?.let { Piece.fromId(it as Int) }
            val square = aMap[KEY_SQUARE]?.let { Square.fromJson(board, it) }
            return if (piece != null && square != null) {
                PlacedPiece(piece, square)
            } else {
                null
            }
        }
    }
}
