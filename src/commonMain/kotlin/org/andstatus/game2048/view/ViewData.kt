package org.andstatus.game2048.view

import korlibs.event.DestroyEvent
import korlibs.event.PauseEvent
import korlibs.image.font.Font
import korlibs.korge.animate.Animator
import korlibs.korge.animate.moveTo
import korlibs.korge.input.singleTouch
import korlibs.korge.view.Container
import korlibs.korge.view.Stage
import korlibs.korge.view.View
import korlibs.korge.view.addTo
import korlibs.korge.view.position
import korlibs.korge.view.solidRect
import korlibs.math.interpolation.Easing
import korlibs.platform.Platform
import korlibs.time.Stopwatch
import korlibs.time.milliseconds
import korlibs.time.minutes
import kotlinx.atomicfu.atomic
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.andstatus.game2048.MyContext
import org.andstatus.game2048.defaultLanguage
import org.andstatus.game2048.gameIsLoading
import org.andstatus.game2048.model.History
import org.andstatus.game2048.model.Square
import org.andstatus.game2048.myLog
import org.andstatus.game2048.myMeasured
import org.andstatus.game2048.presenter.Presenter
import org.andstatus.game2048.view.MainView.Companion.setupMainView
import kotlin.math.absoluteValue
import kotlin.math.max
import kotlin.properties.Delegates
import kotlin.time.Duration

/** @author yvolk@yurivolkov.com */
suspend fun viewData(stage: Stage): ViewData = coroutineScope {
    stage.removeChildren()
    val quick = ViewDataQuick(stage)
    val splashDefault = stage.splashScreen(quick, ColorThemeEnum.deviceDefault(stage))
    waitForGameLoading()
    val strings = async { StringResources.load(gameTextLanguage(defaultLanguage)) }
    val font = async {
        val localized = strings.await()
        loadGameFont(if (localized.hasNonDefaultStrings) localized.lang else "")
    }
    val myContext = myMeasured("Loading settings") { MyContext.load(stage) }
    val history: Deferred<History> = async {
        History.load(myContext).also {
            it.loadRecentGames()
        }
    }
    val gameColors = async { ColorTheme.load(stage, myContext) }

    val splashThemed = if (myContext.settings.colorThemeEnum == ColorThemeEnum.deviceDefault(stage)) {
        splashDefault
    } else {
        stage.splashScreen(quick, myContext.settings.colorThemeEnum)
    }
    stage.solidRect(
        stage.views.virtualWidth, stage.views.virtualHeight,
        color = gameColors.await().stageBackground
    )

    splashThemed.addTo(stage)
    if (splashThemed != splashDefault) {
        splashDefault.removeFromParent()
    }

    if (!Platform.isAndroid) {
        launch {
            // We set window title in Android via AndroidManifest.xml
            stage.gameWindow.title = strings.await().text("app_name")
        }
    }
    val historyLoaded: History = history.await().also { history1 ->
        if (history1.currentGame.shortRecord.board.boardSize != myContext.settings.boardSize) {
            myContext.update {
                it.copy(boardSize = history1.currentGame.shortRecord.board.boardSize)
            }
        }
    }

    val view = ViewData(quick, myContext, font.await(), strings.await(), gameColors.await())
    try {
        view.presenter = myMeasured("Presenter${view.id} created") { Presenter(view, historyLoaded) }
        view.mainView = myMeasured("MainView${view.id} created") { view.setupMainView(this) }

        splashThemed.removeFromParent()
        view.closeables.add(stage.gameWindow.onEvent(PauseEvent) { view.presenter.onPauseEvent() })
        view.closeables.add(
            stage.views.onEvent(DestroyEvent) {
                try {
                    view.presenter.onWindowDestroy()
                } finally {
                    view.close()
                }
            }
        )
        view.presenter.onAppEntry()
        myLog("GameView${view.id} initialized")
        view
    } catch (failure: Throwable) {
        view.close()
        throw failure
    }
}

suspend fun waitForGameLoading() {
    if (!gameIsLoading.value) return

    myLog("Waiting for game loading to finish...")
    val stopWatch = Stopwatch().start()
    while (gameIsLoading.value && stopWatch.elapsed.minutes < 5) {
        delay(100.milliseconds)
    }
    if (gameIsLoading.value) {
        myLog("Timeout waiting for game loading")
    } else {
        myLog("Game loading finished")
    }
}

class ViewData(
    viewDataQuick: ViewDataQuick,
    val myContext: MyContext,
    val font: Font,
    val stringResources: StringResources,
    val gameColors: ColorTheme
) : ViewDataBase by viewDataQuick, AutoCloseable {
    private val windowScope: CoroutineScope get() = gameStage.views
    private val viewJob = SupervisorJob(windowScope.coroutineContext[Job])
    val korgeCoroutineScope = CoroutineScope(windowScope.coroutineContext + viewJob)

    val boardSize: BoardSizeEnum get() = myContext.settings.boardSize
    val cellSize: Float = (
        (if (isPortrait) gameViewWidth else gameViewWidth / 2) -
            cellMargin * (boardSize.width + 1) - 2 * buttonMargin
    ) / boardSize.width
    val boardWidth: Float = cellSize * boardSize.width + cellMargin * (boardSize.width + 1)

    var presenter: Presenter by Delegates.notNull()
    var mainView: MainView by Delegates.notNull()

    val closeables = mutableListOf<AutoCloseable>()
    private val closedRef = atomic(false)
    val closed get() = closedRef.value

    fun reInitialize(handler: suspend ViewData.() -> Unit = {}) {
        if (!closeView()) return
        windowScope.launch {
            viewJob.join()
            myContext.storage.flush()
            viewData(gameStage).handler()
        }
    }

    fun Container.customOnClick(handler: () -> Unit) = singleTouch {
        tap {
            handler()
        }
    }

    fun Container.position(square: Square) {
        position(square.positionX(), square.positionY())
    }

    private val halfOfCellSize: Float = cellSize / 2
    private val distancePerMoveDuration: Double = (cellSize - 1) * boardSize.width.toDouble()

    private fun Square.positionX() = cellMargin + (cellSize + cellMargin) * x
    private fun Square.positionY() = cellMargin + (cellSize + cellMargin) * y

    override fun close() {
        closeView()
    }

    private fun closeView(): Boolean {
        if (!closedRef.compareAndSet(false, true)) return false
        viewJob.cancel()
        closeables.forEach { it.close() }
        closeables.clear()
        return true
    }

    companion object {
        fun Animator.moveTo(data: ViewData, view: View, square: Square, rawTime: Duration, easing: Easing) {
            with(data) {
                val distance: Double = (view.x - square.positionX()).absoluteValue.takeIf { it > halfOfCellSize }
                    ?: (view.y - square.positionY()).absoluteValue.takeIf { it > halfOfCellSize }
                    ?: cellSize.toDouble()
                val milliseconds = rawTime.inWholeMilliseconds * distance /
                    myContext.settings.animationSpeed.scale / distancePerMoveDuration
                val moveTime: Duration = max(milliseconds, 1.toDouble()).milliseconds
                this@moveTo.moveTo(view, square.positionX(), square.positionY(), moveTime, easing)
            }
        }
    }
}
