package org.andstatus.game2048

import korlibs.korge.view.Stage
import korlibs.logger.Console
import korlibs.math.geom.SizeInt
import kotlinx.atomicfu.AtomicRef
import kotlinx.atomicfu.atomic
import kotlinx.browser.window
import org.andstatus.game2048.presenter.Presenter
import kotlin.coroutines.CoroutineContext

private const val PLATFORM_SOURCE_FOLDER = "jsMain"

actual val CoroutineContext.gameWindowSize: SizeInt get() = defaultDesktopGameWindowSize

actual val CoroutineContext.isDarkThemeOn: Boolean get() = false

actual val defaultLanguage: String get() = window.navigator.language

internal actual fun orderGameLabel(text: String): String = text

actual fun Presenter.shareText(actionTitle: String, fileName: String, value: Sequence<String>) =
    shareTextCommon(actionTitle, fileName, value)

actual fun Stage.loadJsonGameRecord(myContext: MyContext, sharedJsonHandler: (Sequence<String>) -> Unit) {
    Console.log("$PLATFORM_SOURCE_FOLDER, loadJsonGameRecord")
    sharedJsonHandler(emptySequence())
}

actual fun Stage.exitApp() {}

actual fun <T> initAtomicReference(initial: T): AtomicRef<T> = atomic(initial)

actual fun <T> AtomicRef<T>.compareAndSetFixed(expect: T, update: T): Boolean = compareAndSet(expect, update)
