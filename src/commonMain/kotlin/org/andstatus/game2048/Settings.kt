package org.andstatus.game2048

import org.andstatus.game2048.ai.AiAlgorithm
import org.andstatus.game2048.model.Board
import org.andstatus.game2048.view.AnimationSpeed
import org.andstatus.game2048.view.BoardSizeEnum
import org.andstatus.game2048.view.BoardSizeEnum.Companion.BOARD_SIZE_DEFAULT
import org.andstatus.game2048.view.ColorThemeEnum

const val KEY_FULLSCREEN = "fullscreen"
const val KEY_CURRENT_GAME_ID = "current"
const val STUB_GAME_ID = 61
private const val KEY_ALLOW_RESULTING_TILE_TO_MERGE = "allowResultingTileToMerge"
private const val KEY_ALLOW_USERS_MOVE_WITHOUT_BLOCK_MOVES = "allowUsersMoveWithoutBlockMoves"
private const val KEY_ALLOW_UNDO = "allowUndo"
private const val KEY_BOARD_SIZE = "boardSize"
private const val KEY_COLOR_THEME = "colorTheme"
private const val KEY_AI_ALGORITHM = "aiAlgorithm"
private const val KEY_ANIMATION_SPEED = "animationSpeed"

/** Game options / tweaks. Default values are for the original game,
see https://en.wikipedia.org/wiki/2048_(video_game)
and for the game in browser: https://play2048.co/
For now you can modify settings in the "game.storage" file. */
data class Settings(
    // false: The resulting tile cannot merge with another tile again in the same move
    val allowResultingTileToMerge: Boolean,
    val allowUsersMoveWithoutBlockMoves: Boolean,
    val allowUndo: Boolean,
    val boardSize: BoardSizeEnum,
    val colorThemeEnum: ColorThemeEnum,
    val aiAlgorithm: AiAlgorithm,
    val pliesPageSize: Int = 1000,
    val animationSpeed: AnimationSpeed,
) {
    val defaultBoard get() = Board(this, this.boardSize)
    val gameIdsRange = 1 until STUB_GAME_ID
    val maxOlderGames = 30

    fun save(storage: MyStorage) {
        storage[KEY_ALLOW_RESULTING_TILE_TO_MERGE] = allowResultingTileToMerge
        storage[KEY_ALLOW_USERS_MOVE_WITHOUT_BLOCK_MOVES] = allowUsersMoveWithoutBlockMoves
        storage[KEY_ALLOW_UNDO] = allowUndo
        storage[KEY_BOARD_SIZE] = boardSize.width
        storage[KEY_ANIMATION_SPEED] = animationSpeed.save()
        storage[KEY_COLOR_THEME] = colorThemeEnum.labelKey
        storage[KEY_AI_ALGORITHM] = aiAlgorithm.id
    }

    companion object {
        fun load(storage: MyStorage): Settings {
            return Settings(
                allowResultingTileToMerge = storage.getBoolean(KEY_ALLOW_RESULTING_TILE_TO_MERGE, false),
                allowUsersMoveWithoutBlockMoves = storage.getBoolean(KEY_ALLOW_USERS_MOVE_WITHOUT_BLOCK_MOVES, false),
                allowUndo = storage.getBoolean(KEY_ALLOW_UNDO, true),
                boardSize = BoardSizeEnum.fromIntWidth(storage.getInt(KEY_BOARD_SIZE, BOARD_SIZE_DEFAULT.width)),
                colorThemeEnum = ColorThemeEnum.load(storage.getOrNull(KEY_COLOR_THEME)),
                aiAlgorithm = AiAlgorithm.load(storage.getOrNull(KEY_AI_ALGORITHM)),
                animationSpeed = AnimationSpeed.load(storage.getIntOrNull(KEY_ANIMATION_SPEED)),
            )
        }
    }
}
