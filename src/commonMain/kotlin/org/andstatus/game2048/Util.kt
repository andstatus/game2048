package org.andstatus.game2048

import korlibs.io.lang.substr
import korlibs.logger.Console
import korlibs.time.Stopwatch
import korlibs.time.seconds
import kotlinx.atomicfu.AtomicRef
import org.andstatus.game2048.presenter.Presenter

private const val PLATFORM_SOURCE_FOLDER = "jvmMain"

inline fun <T> Iterable<T>.meanBy(selector: (T) -> Int): Int {
    var sum = 0L
    var count = 0
    for (element in this) {
        count++
        sum += selector(element)
    }
    return (if (count == 0) sum else sum / count).toInt()
}

fun timeIsUp(seconds: Int): () -> Boolean {
    val stopwatch: Stopwatch = Stopwatch().start()
    return { stopwatch.elapsed.seconds >= seconds }
}

fun <T> AtomicRef<T>.update(updater: (T) -> T): T {
    var newValue: T
    do {
        val oldValue = value
        newValue = updater(oldValue)
    } while (!this.compareAndSetFixed(oldValue, newValue))
    return newValue
}

fun Presenter.shareTextCommon(actionTitle: String, fileName: String, value: Sequence<String>) {
    Console.log("---- $PLATFORM_SOURCE_FOLDER, shareText '$fileName' start")
    Console.log("Title: $actionTitle")
    value.forEach { line ->
        Console.log(line)
    }
    Console.log("---- $PLATFORM_SOURCE_FOLDER, shareText '$fileName' end")
    asyncShowMainView()
}

fun String.appendToFileName(suffix: String): String {
    val dot = lastIndexOf('.')
    return if (dot < 0) {
        this + suffix
    } else {
        this.substr(0, dot) + suffix + this.substr(dot)
    }
}
