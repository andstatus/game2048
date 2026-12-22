package org.andstatus.game2048.ai

import korlibs.platform.Platform
import korlibs.time.Stopwatch
import korlibs.time.millisecondsInt
import korlibs.time.seconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import org.andstatus.game2048.MyContext
import org.andstatus.game2048.meanBy
import org.andstatus.game2048.model.GamePosition
import org.andstatus.game2048.model.PlyAndPosition.Companion.allowedRandomPly
import org.andstatus.game2048.model.PlyEnum
import org.andstatus.game2048.model.PlyEnum.Companion.UserPlies
import org.andstatus.game2048.myLog
import kotlin.random.Random

private const val POSITIONS_PER_MOVE = 256

/** @author yvolk@yurivolkov.com */
class AiPlayer(val myContext: MyContext) {
    private val activeSearch = Mutex()

    private class SearchResults(val plyEnum: PlyEnum) {
        val positions = ArrayList<GamePosition>()
        private var count = 0
        private var totalScore = 0L
        private var bestPosition: GamePosition? = null

        val meanScore get() = (totalScore / count).toInt()
        val medianPosition get() = positions.sortedBy { it.score }[positions.size / 2]

        fun add(position: GamePosition) {
            count++
            totalScore += position.score
            val previousBest = bestPosition
            if (previousBest == null || position.score > previousBest.score) bestPosition = position

            // Give every candidate the same chance of remaining in the sample.
            if (positions.size < POSITIONS_PER_MOVE) {
                positions.add(position)
            } else {
                val index = Random.nextInt(count)
                if (index < POSITIONS_PER_MOVE) positions[index] = position
            }
        }

        fun toResult(position: GamePosition, note: String) =
            AiResult(plyEnum, medianPosition, checkNotNull(bestPosition), note, position)
    }

    suspend fun calcNextPly(position: GamePosition): AiResult = activeSearch.withLock {
        val algorithm = myContext.settings.aiAlgorithm
        withContext(Dispatchers.Default) {
            val stopWatch = Stopwatch().start()
            val maxSeconds = if (algorithm == AiAlgorithm.LONGEST_RANDOM_PLAY) 10 else 5
            var checksUntilYield = 32
            suspend fun timeIsUp(): Boolean {
                ensureActive()
                if (Platform.isJs && --checksUntilYield == 0) {
                    checksUntilYield = 32
                    yield()
                }
                return stopWatch.elapsed.seconds >= maxSeconds
            }

            val result = when (algorithm) {
                AiAlgorithm.RANDOM -> AiResult(allowedRandomPly(position))
                AiAlgorithm.MAX_SCORE_OF_ONE_MOVE -> moveWithMaxScore(position)
                AiAlgorithm.MAX_EMPTY_BLOCKS_OF_N_MOVES ->
                    searchNMoves(position, 12, ::timeIsUp) { it.positions.meanBy(GamePosition::freeCount) }
                AiAlgorithm.MAX_SCORE_OF_N_MOVES ->
                    searchNMoves(position, 12, ::timeIsUp) { it.medianPosition.score }
                AiAlgorithm.LONGEST_RANDOM_PLAY -> longestRandomPlayAdaptive(position, 3, ::timeIsUp)
            }
            ensureActive()
            result.withContext(position, stopWatch.elapsed.millisecondsInt).also { myLog(it) }
        }
    }

    private fun moveWithMaxScore(position: GamePosition): AiResult = UserPlies
        .map(position::userPly)
        .filter { it.ply.isNotEmpty() }
        .maxByOrNull { it.ply.points() }
        ?.let(::AiResult)
        ?: AiResult.empty(position)

    private suspend fun searchNMoves(
        position: GamePosition,
        maxDepth: Int,
        timeIsUp: suspend () -> Boolean,
        evaluate: (SearchResults) -> Int
    ): AiResult {
        var frontier = UserPlies.mapNotNull { direction ->
            val move = position.userPly(direction)
            if (move.ply.isEmpty()) {
                null
            } else {
                SearchResults(direction).apply {
                    add(move.position.afterRandomTile())
                }
            }
        }
        var depth = 1
        search@ while (depth < maxDepth && frontier.isNotEmpty()) {
            val nextFrontier = ArrayList<SearchResults>(frontier.size)
            for (move in frontier) {
                val children = SearchResults(move.plyEnum)
                for (parent in move.positions) {
                    if (timeIsUp()) break@search
                    for (direction in UserPlies) {
                        val next = parent.userPly(direction)
                        if (next.ply.isNotEmpty()) children.add(next.position.afterRandomTile())
                    }
                }
                if (children.positions.isNotEmpty()) nextFrontier.add(children)
            }

            // Compare candidates from the deepest completed layer that has any moves.
            if (nextFrontier.isEmpty()) break
            frontier = nextFrontier
            depth++
        }
        return frontier.maxByOrNull(evaluate)?.toResult(position, "N$depth") ?: AiResult.empty(position)
    }

    private suspend fun longestRandomPlayAdaptive(
        position: GamePosition, powerInitial: Int, timeIsUp: suspend () -> Boolean
    ): AiResult {
        var attemptsPowerOf2: Int = powerInitial + when (position.freeCount()) {
            in 0..1 -> 4
            in 2..5 -> 3
            in 6..8 -> 2
            in 9..11 -> 1
            else -> 0
        }
        val firstMoves = UserPlies.map(position::userPly).filter { it.ply.isNotEmpty() }
        if (firstMoves.isEmpty()) return AiResult.empty(position)

        val results = firstMoves.map { SearchResults(it.ply.plyEnum) }
        var additionalAttempts = 0
        do {
            attempts@ for (i in 1..(1 shl attemptsPowerOf2) * 10) {
                for (index in firstMoves.indices) {
                    if (timeIsUp()) break@attempts
                    val start = firstMoves[index].position.afterRandomTile()
                    results[index].add(playRandomTillEnd(start, timeIsUp))
                }
            }

            val best = results.filter { it.positions.isNotEmpty() }.maxByOrNull { it.meanScore }
            val result = best?.toResult(position, "N$attemptsPowerOf2")
            if ((result?.moreMovesMax ?: 0) > 50 || additionalAttempts > 13 || timeIsUp()) {
                return result ?: moveWithMaxScore(position)
            }
            attemptsPowerOf2++
            additionalAttempts++
        } while (true)
    }

    private suspend fun playRandomTillEnd(
        start: GamePosition, timeIsUp: suspend () -> Boolean
    ): GamePosition {
        var position = start
        while (!timeIsUp()) {
            val player = allowedRandomPly(position)
            if (player.ply.isEmpty()) break
            val computer = player.position.randomComputerPly()
            if (computer.ply.isEmpty()) break
            position = computer.position
        }
        return position
    }

    private fun GamePosition.afterRandomTile(): GamePosition {
        val move = randomComputerPly()
        return if (move.ply.isEmpty()) this else move.position
    }
}
