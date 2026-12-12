package org.andstatus.game2048

import org.andstatus.game2048.ai.AiAlgorithm
import org.andstatus.game2048.model.Board
import org.andstatus.game2048.view.AnimationSpeed
import org.andstatus.game2048.view.BoardSizeEnum
import org.andstatus.game2048.view.BoardSizeEnum.Companion.BOARD_SIZE_DEFAULT
import org.andstatus.game2048.view.ColorThemeEnum

const val keyFullscreen = "fullscreen"
const val keyCurrentGameId = "current"
const val stubGameId = 61
private const val keyAllowResultingTileToMerge = "allowResultingTileToMerge"
private const val keyAllowUsersMoveWithoutBlockMoves = "allowUsersMoveWithoutBlockMoves"
private const val keyAllowUndo = "allowUndo"
private const val keyBoardSize = "boardSize"
private const val keyColorTheme = "colorTheme"
private const val keyAiAlgorithm = "aiAlgorithm"
private const val keyAnimationSpeed = "animationSpeed"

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
    val gameIdsRange = 1 until stubGameId
    val maxOlderGames = 30

    fun save(storage: MyStorage) {
        storage[keyAllowResultingTileToMerge] = allowResultingTileToMerge
        storage[keyAllowUsersMoveWithoutBlockMoves] = allowUsersMoveWithoutBlockMoves
        storage[keyAllowUndo] = allowUndo
        storage[keyBoardSize] = boardSize.width
        storage[keyAnimationSpeed] = animationSpeed.save()
        storage[keyColorTheme] = colorThemeEnum.labelKey
        storage[keyAiAlgorithm] = aiAlgorithm.id
    }

    companion object {
        fun load(storage: MyStorage): Settings {
            return Settings(
                allowResultingTileToMerge = storage.getBoolean(keyAllowResultingTileToMerge, false),
                allowUsersMoveWithoutBlockMoves = storage.getBoolean(keyAllowUsersMoveWithoutBlockMoves, false),
                allowUndo = storage.getBoolean(keyAllowUndo, true),
                boardSize = BoardSizeEnum.fromIntWidth(storage.getInt(keyBoardSize, BOARD_SIZE_DEFAULT.width)),
                colorThemeEnum = ColorThemeEnum.load(storage.getOrNull(keyColorTheme)),
                aiAlgorithm = AiAlgorithm.load(storage.getOrNull(keyAiAlgorithm)),
                animationSpeed = AnimationSpeed.load(storage.getIntOrNull(keyAnimationSpeed)),
            )
        }
    }
}
