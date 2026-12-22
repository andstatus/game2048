package org.andstatus.game2048.model

private const val KEY_X = "x"
private const val KEY_Y = "y"

data class Square(val x: Int, val y: Int) {
    var ind: Int = 0
    var nextToIterate: Array<Square?> = Array(4) { null }
    var nextInDirections: Array<Square?> = Array(4) { null }

    fun nextToIterate(direction: Direction): Square? =
        when (direction) {
            Direction.LEFT -> nextToIterate[0]
            Direction.RIGHT -> nextToIterate[1]
            Direction.UP -> nextToIterate[2]
            Direction.DOWN -> nextToIterate[3]
        }

    fun nextInThe(direction: Direction): Square? =
        when (direction) {
            Direction.LEFT -> nextInDirections[0]
            Direction.RIGHT -> nextInDirections[1]
            Direction.UP -> nextInDirections[2]
            Direction.DOWN -> nextInDirections[3]
        }

    fun toMap(): Map<String, Int> = mapOf(
        KEY_X to x,
        KEY_Y to y
    )

    companion object {
        fun fromJson(board: Board, json: Any): Square? {
            val aMap: Map<String, Any> = json.parseJsonMap()
            val x = aMap[KEY_X] as Int?
            val y = aMap[KEY_Y] as Int?
            return if (x != null && x >= 0 && y != null && y >= 0) {
                board.toSquare(x, y)
            } else {
                null
            }
        }
    }
}
