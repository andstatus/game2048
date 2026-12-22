package org.andstatus.game2048.presenter

import korlibs.korge.animate.Animator
import korlibs.korge.animate.animate
import korlibs.korge.animate.block
import korlibs.korge.animate.tween
import korlibs.korge.input.SwipeDirection
import korlibs.korge.tween.get
import korlibs.korge.view.Text
import korlibs.korge.view.onNextFrame
import korlibs.math.interpolation.Easing
import korlibs.time.milliseconds
import korlibs.time.seconds
import kotlinx.atomicfu.atomic
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import org.andstatus.game2048.ai.AiAlgorithm
import org.andstatus.game2048.ai.AiPlayer
import org.andstatus.game2048.exitApp
import org.andstatus.game2048.gameIsLoading
import org.andstatus.game2048.gameStopWatch
import org.andstatus.game2048.isTestRun
import org.andstatus.game2048.loadJsonGameRecord
import org.andstatus.game2048.model.GameModeEnum
import org.andstatus.game2048.model.GamePosition
import org.andstatus.game2048.model.GameRecord
import org.andstatus.game2048.model.History
import org.andstatus.game2048.model.Model
import org.andstatus.game2048.model.Piece
import org.andstatus.game2048.model.PieceMoveDelay
import org.andstatus.game2048.model.PieceMoveLoad
import org.andstatus.game2048.model.PieceMoveMerge
import org.andstatus.game2048.model.PieceMoveOne
import org.andstatus.game2048.model.PieceMovePlace
import org.andstatus.game2048.model.PlacedPiece
import org.andstatus.game2048.model.Ply
import org.andstatus.game2048.model.PlyEnum
import org.andstatus.game2048.model.SequenceLineReader
import org.andstatus.game2048.model.Square
import org.andstatus.game2048.myLog
import org.andstatus.game2048.myLogInTest
import org.andstatus.game2048.myMeasured
import org.andstatus.game2048.shareText
import org.andstatus.game2048.view.AppBarButtonsEnum
import org.andstatus.game2048.view.BoardSizeEnum
import org.andstatus.game2048.view.ColorThemeEnum
import org.andstatus.game2048.view.ViewData
import org.andstatus.game2048.view.ViewData.Companion.moveTo
import org.andstatus.game2048.view.showBookmarks
import org.andstatus.game2048.view.showGameMenu
import org.andstatus.game2048.view.showHelp
import org.andstatus.game2048.view.showRecentGames

/** @author yvolk@yurivolkov.com */
class Presenter(val view: ViewData, history: History) {
    val model = Model(history)
    val aiPlayer: AiPlayer = AiPlayer(model.myContext)
    val mainViewShown = atomic(false)
    val isPresenting = atomic(false)
    val presentedCounter = atomic(0L)
    val score get() = model.score
    val bestScore get() = model.bestScore
    val retries get() = model.gamePosition.retries
    var boardViews = BoardViews(view)
    val gameMode get() = model.gameMode
    private val commandCounter = atomic(0)
    private val commands = Mutex()
    private var automationJob: Job? = null
    private var aiTipJob: Job? = null

    private fun CoroutineScope.presentGameClock(model: Model, textSupplier: () -> Text) = launch {
        while (true) {
            textSupplier().text = model.gameClock.playedSecondsString
            delay(1.seconds)
        }
    }

    fun onAppEntry(): Unit = myMeasured("onAppEntry") {
        val game = model.history.currentGame
        view.korgeCoroutineScope.presentGameClock(model) { view.mainView.scoreBar.gameTime }
        if (game.isEmpty) {
            if (model.history.recentGames.isEmpty()) {
                myLog("Showing help...")
                view.showHelp().onNextFrame {
                    if (isTestRun.value) {
                        myLog("Closing help in tests")
                        this.removeFromParent()
                        onCloseHelpClick()
                    }
                }
            } else {
                onTryAgainClick()
            }
        } else {
            present {
                model.composerPly(game.shortRecord.finalPosition, true)
            }
            loadPlies()
        }
    }

    fun onNoMagicClick() {
        logClick("NoMagic")
        gameMode.aiEnabled = true
        asyncShowMainView()
    }

    fun onMagicClick() {
        logClick("Magic")
        gameMode.aiEnabled = false
        aiTipJob?.cancel()
        if (gameMode.modeEnum == GameModeEnum.AI_PLAY) {
            gameMode.modeEnum = GameModeEnum.PLAY
            pauseGame()
        }
        asyncShowMainView()
    }

    fun onAiStartClick() {
        logClick("AiStart")
        gameMode.aiEnabled = true
        startAiPlay()
    }

    fun onAiStopClick() = afterStop {
        logClick("AiStop")
        gameMode.modeEnum = GameModeEnum.PLAY
        pauseGame()
        showMainView()
    }

    fun onMoveButtonClick() {
        when (gameMode.modeEnum) {
            GameModeEnum.PLAY -> onAnimationSpeedChange()
            else -> gameMode.incrementSpeed()
        }
    }

    fun onAiForwardClick() {
        gameMode.incrementSpeed()
    }

    fun onAiAlgorithmSelect(selected: AiAlgorithm) {
        model.myContext.update {
            it.copy(aiAlgorithm = selected)
        }
        asyncShowMainView()
    }

    fun canUndo(): Boolean = model.canUndo()

    fun canRedo(): Boolean = model.canRedo()

    fun onUndoClick() = afterStop {
        logClick("Undo")
        pauseGame()
        undo()
    }

    private fun undo() = presentReversed {
        view.mainView.hideStatusBar()
        boardViews.hideGameOver()
        model.undo() + Ply.delay() + model.undo() + Ply.delay()
    }

    fun onRedoClick() = afterStop {
        logClick("Redo")
        redo()
    }

    private fun redo() = present {
        model.redo() + Ply.delay() + model.redo() + Ply.delay()
    }

    fun onTryAgainClick() = afterStop {
        logClick("TryAgain")
        showMainView()
        model.pauseGame()
        present {
            model.tryAgain()
        }
    }

    fun onSwipe(swipeDirection: SwipeDirection) {
        when (gameMode.modeEnum) {
            GameModeEnum.BACKWARDS, GameModeEnum.FORWARD, GameModeEnum.WATCH -> {
                when (swipeDirection) {
                    SwipeDirection.LEFT -> startAutoReplay(GameModeEnum.BACKWARDS)
                    SwipeDirection.RIGHT -> startAutoReplay(GameModeEnum.FORWARD)
                    SwipeDirection.BOTTOM -> onStopClick()
                    else -> {
                    }
                }
            }

            GameModeEnum.PLAY -> {
                userMove(
                    when (swipeDirection) {
                        SwipeDirection.LEFT -> PlyEnum.LEFT
                        SwipeDirection.RIGHT -> PlyEnum.RIGHT
                        SwipeDirection.TOP -> PlyEnum.UP
                        SwipeDirection.BOTTOM -> PlyEnum.DOWN
                    }
                )
            }

            GameModeEnum.AI_PLAY -> {
                when (swipeDirection) {
                    SwipeDirection.LEFT -> {
                        gameMode.decrementSpeed()
                        if (gameMode.modeEnum == GameModeEnum.PLAY) pauseGame()
                        asyncShowMainView()
                    }

                    SwipeDirection.RIGHT -> {
                        gameMode.incrementSpeed()
                        asyncShowMainView()
                    }

                    else -> {
                        onAiStopClick()
                    }
                }
            }
        }
    }

    fun onBookmarkClick() = afterStop {
        logClick("Bookmark")
        model.createBookmark()
        showMainView()
    }

    fun onBookmarkedClick() = afterStop {
        logClick("Bookmarked")
        model.deleteBookmark()
        showMainView()
    }

    fun onPauseClick() = afterStop {
        logClick("Pause")
        pauseGame()
        showMainView()
    }

    fun onPauseEvent() {
        logClick("onPauseEvent")
        commandCounter.incrementAndGet()
        pauseGame()
        asyncShowMainView()
    }

    internal fun onWindowDestroy() = pauseGame()

    fun onExitAppClick() = afterStop {
        logClick("onExitApp")
        pauseGame()
        hideMainView()
        model.myContext.storage.flush()
        view.gameStage.gameWindow.close()
        view.gameStage.exitApp()
    }

    fun onWatchClick() = afterStop {
        logClick("Watch")
        gameMode.modeEnum = GameModeEnum.PLAY
        showMainView()
    }

    fun onPlayClick() = afterStop {
        logClick("Play")
        gameMode.modeEnum = GameModeEnum.WATCH
        pauseGame()
        showMainView()
    }

    fun onBackwardsClick() {
        logClick("Backwards")
        startAutoReplay(GameModeEnum.BACKWARDS)
    }

    fun onStopClick() = afterStop {
        logClick("Stop")
        gameMode.modeEnum = GameModeEnum.WATCH
        showMainView()
    }

    fun onForwardClick() {
        logClick("Forward")
        startAutoReplay(GameModeEnum.FORWARD)
    }

    fun onToStartClick() = afterStop {
        logClick("ToStart")
        boardViews.hideGameOver()
        present {
            model.undoToStart() + Ply.delay() + model.redo()
        }
    }

    fun onToCurrentClick() = afterStop {
        logClick("ToCurrent")
        present {
            model.redoToCurrent()
        }
    }

    fun onGameMenuClick() = afterStop {
        logClick("GameMenu")
        hideMainView()
        view.showGameMenu(model.gameMode, model.history.recentGames.size)
        pauseGame()
    }

    private fun hideMainView() {
        aiTipJob?.cancel()
        view.mainView.hideStatusBar()
        view.mainView.removeFromParent()
    }

    fun onCloseMyWindowClick() {
        logClick("CloseMyWindow")
        asyncShowMainView()
    }

    fun onCloseHelpClick() {
        logClick("CloseHelp")
        if (model.history.currentGame.isEmpty) {
            present {
                myLog("Trying again...")
                model.tryAgain()
            }
        } else {
            asyncShowMainView()
        }
    }

    fun onDeleteGameClick() = afterStop {
        logClick("DeleteGame")
        model.history.deleteCurrent()
        showMainView()
        if (model.history.currentGame.isEmpty) {
            present {
                model.tryAgain()
            }
        } else {
            openGame(model.history.currentGame.id)
        }
    }

    fun onBookmarksClick() = model.history.currentGame.also { game ->
        logClick("Bookmarks")
        view.showBookmarks(game)
    }

    fun onRecentClick() = afterStop {
        logClick("Recent")
        model.pauseGame()
        view.showRecentGames(model.history.recentGames)
    }

    fun onGoToBookmarkClick(position: GamePosition) = afterStop {
        logClick("GoTo${position.plyNumber}")
        showMainView()
        present {
            model.gotoBookmark(position)
        }
    }

    fun onHistoryItemClick(id: Int) = afterStop {
        logClick("History$id")
        showMainView()
        openGame(id)
    }

    private fun openGame(id: Int) {
        val openGamePlies = model.openGame(id)
        val newBoardSize = model.history.currentGame.boardSize
        if (newBoardSize == view.boardSize) {
            present {
                openGamePlies.also {
                    loadPlies()
                }
            }
        } else {
            model.myContext.update {
                it.copy(boardSize = newBoardSize)
            }
            myLog("Reinitializing: board size changed ${view.boardSize} -> $newBoardSize")
            view.reInitialize()
        }
    }

    private fun loadPlies() = model.history.currentGame.apply {
        if (!isReady) {
            view.korgeCoroutineScope.launch {
                delayWhilePresenting()
                withContext(Dispatchers.Default) { load() }
                if (model.history.currentGame === this@apply) showMainView()
            }
        }
    }

    fun onShareClick() = model.history.currentGame.also { game ->
        afterStop {
            logClick("Share")
            shareText(
                view.stringResources.text("share"), game.shortRecord.jsonFileName,
                game.toSharedJsonSequence()
            )
        }
    }

    fun onLoadClick() = afterStop {
        logClick("Load")
        presentAnd({ model.tryAgain() }) {
            gameIsLoading.value = true
            try {
                view.gameStage.loadJsonGameRecord(model.history.myContext, ::loadSharedJson)
            } catch (failure: Throwable) {
                gameIsLoading.value = false
                throw failure
            }
        }
    }

    fun loadSharedJson(json: Sequence<String>) {
        gameIsLoading.value = true
        try {
            SequenceLineReader(json).use { reader ->
                if (!reader.hasMore) return
                val history = model.history
                val game = GameRecord.fromSharedJson(history.myContext, reader, history.idForNewGame()) ?: return
                game.load().save()
                history.loadRecentGames()
                present { model.openGame(game.id) }
            }
        } finally {
            gameIsLoading.value = false
        }
    }

    fun onHelpClick() = afterStop {
        logClick("Help")
        view.showHelp()
    }

    fun onSelectColorTheme(colorThemeEnum: ColorThemeEnum) {
        logClick("onSelectColorTheme-$colorThemeEnum")
        if (colorThemeEnum == view.myContext.settings.colorThemeEnum) return

        view.myContext.update {
            it.copy(colorThemeEnum = colorThemeEnum)
        }
        pauseGame()
        view.reInitialize()
    }

    fun onSelectBoardSize(boardSize: BoardSizeEnum) {
        logClick("onSelectBoardSize-$boardSize")
        if (boardSize == view.boardSize) return

        view.myContext.update {
            it.copy(boardSize = boardSize)
        }
        model.tryAgain()
        pauseGame()
        view.reInitialize()
    }

    fun onAnimationSpeedChange() {
        onPauseClick()

        val animationSpeed = view.myContext.settings.animationSpeed
        val animationSpeedNext = animationSpeed.change
        logClick("onAnimationSpeedChange-$animationSpeedNext")
        view.myContext.update {
            it.copy(animationSpeed = animationSpeedNext)
        }

        // Let's demonstrate current speed
        view.korgeCoroutineScope.launch {
            val y: Int = view.boardSize.height / 2
            val squareFrom1 = Square(0, y)
            val squareTo1 = Square(view.boardSize.width - 1, y)
            val block1 = Block(Piece.N2048, view)
                .addTo(view.mainView.boardView, squareFrom1)
            val squareFrom2 = Square(1, y + 1)
            val squareTo2 = Square(view.boardSize.width - 1, y + 1)
            val block2 = Block(Piece.N4096, view)
                .addTo(view.mainView.boardView, squareFrom2)
            try {
                delay(200.milliseconds)
                view.gameStage.animate {
                    parallel {
                        moveTo(view, block1, squareTo1, gameMode.moveMs.milliseconds, Easing.LINEAR)
                        moveTo(view, block2, squareTo2, gameMode.moveMs.milliseconds, Easing.LINEAR)
                    }
                }
                ensureActive()
                delay(500.milliseconds)
            } finally {
                block1.removeFromParent()
                block2.removeFromParent()
            }
        }
    }

    private fun pauseGame() {
        automationJob?.cancel()
        aiTipJob?.cancel()
        val wasPlaying = gameMode.isPlaying
        model.pauseGame()
        if (gameMode.autoPlaying) {
            gameMode.modeEnum = if (wasPlaying) GameModeEnum.PLAY else GameModeEnum.WATCH
        }
    }

    private fun startAutoReplay(newMode: GameModeEnum) {
        if (gameMode.modeEnum == newMode && automationJob?.isActive == true) {
            if (newMode == GameModeEnum.BACKWARDS) gameMode.decrementSpeed() else gameMode.incrementSpeed()
            asyncShowMainView()
            return
        }
        afterStop { request ->
            if (request != commandCounter.value) return@afterStop
            val canReplay = if (newMode == GameModeEnum.BACKWARDS) canUndo() else canRedo()
            if (!canReplay) {
                showMainView()
                return@afterStop
            }
            gameMode.modeEnum = newMode
            showMainView()
            automationJob = view.korgeCoroutineScope.launch {
                while (true) {
                    delayWhilePresenting()
                    currentCoroutineContext().ensureActive()
                    when {
                        gameMode.modeEnum == GameModeEnum.BACKWARDS && canUndo() -> undo()
                        gameMode.modeEnum == GameModeEnum.FORWARD && canRedo() -> redo()
                        else -> break
                    }
                }
                gameMode.stop()
                showMainView()
            }
        }
    }

    private fun startAiPlay() = afterStop { request ->
        if (request != commandCounter.value || !gameMode.aiEnabled) return@afterStop
        gameMode.modeEnum = GameModeEnum.AI_PLAY
        showMainView()
        automationJob = view.korgeCoroutineScope.launch {
            aiPlayLoop()
            currentCoroutineContext().ensureActive()
            if (gameMode.modeEnum == GameModeEnum.AI_PLAY) {
                gameMode.modeEnum = GameModeEnum.PLAY
                model.pauseGame()
                showMainView()
            }
        }
    }

    private fun logClick(buttonName: String) {
        myLog("$buttonName-${view.id} clicked:${commandCounter.value}, mode:${gameMode.modeEnum}")
        gameStopWatch.start()
    }

    private fun afterStop(action: suspend (Int) -> Unit) {
        val request = commandCounter.incrementAndGet()
        automationJob?.cancel()
        aiTipJob?.cancel()
        view.korgeCoroutineScope.launch {
            commands.withLock {
                automationJob?.cancelAndJoin()
                delayWhilePresenting()
                if (gameMode.autoPlaying) pauseGame()
                action(request)
            }
        }
    }

    fun composerMove(position: GamePosition) = present {
        model.composerPly(position, false)
    }

    fun computerMove() = present {
        model.randomComputerMove()
    }

    fun computerMove(placedPiece: PlacedPiece) = present {
        model.computerMove(placedPiece)
    }

    fun userMove(plyEnum: PlyEnum) {
        present {
            model.userMove(plyEnum).let {
                if (it.isEmpty()) it else it + model.randomComputerMove()
            }
        }
    }

    private fun presentAnd(block: () -> List<Ply>, next: () -> Unit) = present(next, block)

    private fun present(next: () -> Unit = {}, block: () -> List<Ply>) {
        presentPlies(block, ::presentPly, next) {
            if (gameMode.modeEnum != GameModeEnum.AI_PLAY || gameMode.speed == 0) {
                view.mainView.hideStatusBar()
            }
            showMainView()
            if (model.noMoreMoves()) {
                boardViews = boardViews.hideGameOver().copy()
                view.mainView.boardView.showGameOver()
                pauseGame()
            }
        }
    }

    private fun presentPlies(
        moves: () -> List<Ply>,
        animatePly: suspend (Ply) -> Unit,
        next: () -> Unit = {},
        onPresented: () -> Unit
    ) {
        // Apply model updates immediately, then dispatch animation on the KorGE scope.
        view.korgeCoroutineScope.launch(start = CoroutineStart.UNDISPATCHED) {
            ensureActive()
            if (!isPresenting.compareAndSet(expect = false, update = true)) {
                myLog { "present ${presentedCounter.value} is in progress, skipped" }
                return@launch
            }

            try {
                val count = presentedCounter.incrementAndGet()
                myLogInTest { "present $count started" }
                val plies = moves()
                yield()
                for (ply in plies) {
                    animatePly(ply)
                    // KorGE's Animator.await handles cancellation internally.
                    ensureActive()
                }
                onPresented()
                myLogInTest { "present $count ended" }
            } finally {
                isPresenting.value = false
            }
            ensureActive()
            next()
        }
    }

    fun asyncShowMainView() {
        view.korgeCoroutineScope.launch {
            showMainView()
        }
    }

    private val showMainViewStarted = atomic(false)
    private fun showMainView() {
        if (showMainViewStarted.compareAndSet(false, true)) {
            try {
                myLogInTest { "showMainView started" }
                if (!view.closed) {
                    view.mainView.show(buttonsToShow(), gameMode.speed)
                    aiTipJob?.cancel()
                    if (gameMode.modeEnum == GameModeEnum.PLAY && gameMode.aiEnabled) {
                        aiTipJob = view.korgeCoroutineScope.launch { showAiTip() }
                    }
                }
                mainViewShown.value = true
                myLogInTest { "showMainView ended" }
            } finally {
                showMainViewStarted.value = false
            }
        } else {
            myLogInTest { "showMainView already started" }
        }
    }

    private fun buttonsToShow(): List<AppBarButtonsEnum> {
        val list = ArrayList<AppBarButtonsEnum>()
        when (gameMode.modeEnum) {
            GameModeEnum.PLAY -> {
                list.add(AppBarButtonsEnum.PLAY)
                list.add(
                    if (gameMode.aiEnabled) AppBarButtonsEnum.AI_ON else AppBarButtonsEnum.AI_OFF
                )
                if (model.gameClock.started) {
                    list.add(AppBarButtonsEnum.PAUSE)
                } else {
                    list.add(AppBarButtonsEnum.APP_LOGO)
                    if (!canRedo()) {
                        list.add(AppBarButtonsEnum.TRY_AGAIN)
                    }
                }
                list.add(
                    if (model.isBookmarked) AppBarButtonsEnum.BOOKMARKED else AppBarButtonsEnum.BOOKMARK
                )
                if (gameMode.aiEnabled) {
                    list.add(AppBarButtonsEnum.AI_START)
                }

                if (canUndo()) {
                    list.add(AppBarButtonsEnum.UNDO)
                }
                list.add(if (canRedo()) AppBarButtonsEnum.REDO else AppBarButtonsEnum.REDO_PLACEHOLDER)

                list.add(AppBarButtonsEnum.GAME_MENU)
            }

            GameModeEnum.AI_PLAY -> {
                list.add(AppBarButtonsEnum.PLAY)
                list.add(AppBarButtonsEnum.AI_ON)
                list.add(AppBarButtonsEnum.BOOKMARK_PLACEHOLDER)
                list.add(AppBarButtonsEnum.AI_STOP)
                list.add(AppBarButtonsEnum.AI_FORWARD)
            }

            else -> {
                list.add(AppBarButtonsEnum.WATCH)
                if (model.moveNumber > 1 && model.isBookmarked) {
                    list.add(AppBarButtonsEnum.BOOKMARKED)
                } else {
                    list.add(AppBarButtonsEnum.BOOKMARK_PLACEHOLDER)
                }
                if (canUndo()) {
                    if (gameMode.speed == -gameMode.maxSpeed) {
                        list.add(AppBarButtonsEnum.TO_START)
                    } else {
                        list.add(AppBarButtonsEnum.BACKWARDS)
                    }
                }
                if (gameMode.modeEnum == GameModeEnum.WATCH) {
                    list.add(AppBarButtonsEnum.APP_LOGO)
                    list.add(AppBarButtonsEnum.STOP_PLACEHOLDER)
                } else {
                    list.add(AppBarButtonsEnum.STOP)
                }
                if (canRedo()) {
                    if (gameMode.speed == gameMode.maxSpeed) {
                        list.add(AppBarButtonsEnum.TO_CURRENT)
                    } else {
                        list.add(AppBarButtonsEnum.FORWARD)
                    }
                } else {
                    list.add(AppBarButtonsEnum.FORWARD_PLACEHOLDER)
                }
                if (gameMode.modeEnum == GameModeEnum.WATCH) {
                    list.add(AppBarButtonsEnum.GAME_MENU)
                }
            }
        }
        return list
    }

    private suspend fun presentPly(ply: Ply) = view.gameStage.animate {
        parallel {
            ply.pieceMoves.forEach { move ->
                when (move) {
                    is PieceMovePlace -> boardViews.addBlock(move.first)
                    is PieceMoveLoad -> boardViews.load(move.position)
                    is PieceMoveOne -> boardViews[move.first]?.move(this, move.destination)
                    is PieceMoveMerge -> {
                        val firstBlock = boardViews[move.first]
                        val secondBlock = boardViews[move.second]
                        sequence {
                            parallel {
                                firstBlock?.move(this, move.merged.square)
                                secondBlock?.move(this, move.merged.square)
                            }
                            block {
                                firstBlock?.remove()
                                secondBlock?.remove()
                                boardViews.addBlock(move.merged)
                            }
                            sequenceLazy {
                                boardViews[move.merged]
                                    ?.let { animateBlock(this, it) }
                            }
                        }
                    }

                    is PieceMoveDelay -> boardViews.blocks.lastOrNull()?.also {
                        moveTo(view, it.block, it.square, gameMode.delayMs.milliseconds, Easing.LINEAR)
                    }
                }
            }
        }
    }

    private fun presentReversed(block: () -> List<Ply>) =
        presentPlies(block, ::presentPlyReversed, onPresented = ::showMainView)

    private suspend fun presentPlyReversed(ply: Ply) = view.gameStage.animate {
        parallel {
            ply.pieceMoves.asReversed().forEach { move ->
                when (move) {
                    is PieceMovePlace -> boardViews[move.first]
                        ?.also { block ->
                            sequence {
                                sequenceLazy {
                                    animateBlock(this, block)
                                }
                                block {
                                    block.remove()
                                }
                            }
                        }
                        ?: myLog("No Block at destination during undo: $move")

                    is PieceMoveLoad -> boardViews.load(move.position)
                    is PieceMoveOne -> boardViews[PlacedPiece(move.first.piece, move.destination)]
                        ?.move(this, move.first.square)
                        ?: myLog("No Block at destination during undo: $move")

                    is PieceMoveMerge -> {
                        val destination = move.merged.square
                        val effectiveBlock = boardViews[move.merged]
                        sequence {
                            sequenceLazy {
                                effectiveBlock?.let {
                                    animateBlock(this, it)
                                }
                            }
                            block {
                                effectiveBlock?.remove()
                                    ?: myLog("No Block at destination during undo: $move")
                                parallel {
                                    val secondBlock =
                                        boardViews.addBlock(PlacedPiece(move.second.piece, destination))
                                    val firstBlock = boardViews.addBlock(PlacedPiece(move.first.piece, destination))
                                    secondBlock.move(this, move.second.square)
                                    firstBlock.move(this, move.first.square)
                                }
                            }
                        }
                    }

                    is PieceMoveDelay -> boardViews.blocks.lastOrNull()?.also {
                        moveTo(view, it.block, it.square, gameMode.delayMs.milliseconds, Easing.LINEAR)
                    }
                }
            }
        }
    }

    private fun Block.move(animator: Animator, to: Square) {
        animator.moveTo(view, this@move, to, gameMode.moveMs.milliseconds, Easing.LINEAR)
        boardViews.move(PlacedPiece(piece, to), this)
    }

    private fun Block.remove() {
        boardViews.removeBlock(this)
    }

    private fun animateBlock(animator: Animator, block: Block) {
        val x = block.x
        val y = block.y
        val scale: Double = block.scale
        val scaleChange = 0.1f
        val shift = block.scaledWidth * scaleChange / 2
        animator.tween(
            block::x[x - shift],
            block::y[y - shift],
            block::scale[scale + scaleChange],
            time = gameMode.resultingBlockMs.milliseconds,
            easing = Easing.LINEAR
        )
        animator.tween(
            block::x[x],
            block::y[y],
            block::scale[scale],
            time = gameMode.resultingBlockMs.milliseconds,
            easing = Easing.LINEAR
        )
    }

    suspend fun delayWhilePresenting() {
        while (isPresenting.value) delay(20)
    }
}
