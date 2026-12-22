package org.andstatus.game2048

import korlibs.datastructure.Extra
import korlibs.io.async.runBlockingNoJs
import korlibs.io.lang.KeyNotFoundException
import korlibs.io.lang.parseInt
import korlibs.korge.service.storage.NativeStorage
import korlibs.korge.view.Stage
import korlibs.korge.view.Views
import korlibs.platform.Platform
import korlibs.time.DateTime
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.selects.select

private val keyOpened = "opened"
private val Views.gameStorage by Extra.PropertyThis<Views, MyStorage> { MyStorage(this) }

class MyStorage(views: Views) {
    private val native = NativeStorage(views)

    // Desktop NativeStorage rewrites its properties file on each change.
    private val desktopWrites = if (Platform.isJvm && !Platform.isAndroid) DesktopWrites(views, native) else null

    operator fun get(key: String) = getOrNull(key) ?: throw KeyNotFoundException(key)

    operator fun set(key: String, value: String) {
        if (desktopWrites != null) desktopWrites.set(key, value) else native.set(key, value)
    }

    fun getOrNull(key: String): String? =
        if (desktopWrites != null) desktopWrites.getOrNull(key) else native.getOrNull(key)

    fun getBoolean(key: String, default: Boolean): Boolean = getOrNull(key)?.toBoolean() ?: default
    operator fun set(key: String, value: Boolean) = set(key, value.toString())

    fun getInt(key: String, default: Int): Int = getIntOrNull(key) ?: default

    fun getIntOrNull(key: String): Int? = try {
        getOrNull(key)?.parseInt()
    } catch (e: Exception) {
        null
    }

    operator fun set(key: String, value: Int) = set(key, value.toString())

    fun remove(key: String): Boolean = desktopWrites?.remove(key) ?: native.keys().contains(key)
        .also { native.remove(key) }

    suspend fun flush() {
        desktopWrites?.flush()
    }

    internal suspend fun finishWrites() {
        desktopWrites?.finish()
    }

    override fun toString(): String =
        "Storage " + (getOrNull(keyOpened)?.let { "last opened: $it" } ?: "is new") +
            "; Storage keys: ${(desktopWrites?.keys() ?: native.keys()).sorted()}; Platform:${Platform.rawPlatformName}"

    companion object {
        fun load(stage: Stage): MyStorage = myMeasuredIt("NativeStorage") {
            stage.views.gameStorage.also { it[keyOpened] = DateTime.now().toString() }
        }
    }

    private class DesktopWrites(views: Views, private val native: NativeStorage) {
        private val lock = SynchronizedObject()
        private val values = native.keys().mapNotNull { key -> native.getOrNull(key)?.let { key to it } }.toMap()
            .toMutableMap()
        private val pending = Channel<() -> Unit>(Channel.UNLIMITED)
        private val writer = CoroutineScope(views.coroutineContext).async(Dispatchers.Default) {
            for (write in pending) write()
        }

        init {
            writer.invokeOnCompletion { pending.close(it) }
            views.onClose {
                // A native window can stop pumping the render dispatcher as soon as it closes.
                runBlockingNoJs {
                    try {
                        finish()
                    } catch (failure: Exception) {
                        myLog("Failed to finish saving game storage: $failure")
                    }
                }
            }
        }

        fun getOrNull(key: String) = synchronized(lock) { values[key] }

        fun keys() = synchronized(lock) { values.keys.toList() }

        fun set(key: String, value: String) = synchronized(lock) {
            if (values[key] != value) {
                pending.trySend { native.set(key, value) }.getOrThrow()
                values[key] = value
            }
        }

        fun remove(key: String): Boolean = synchronized(lock) {
            if (key in values) {
                pending.trySend { native.remove(key) }.getOrThrow()
                values.remove(key)
                true
            } else {
                false
            }
        }

        suspend fun flush() {
            val barrier = CompletableDeferred<Unit>()
            if (pending.trySend { barrier.complete(Unit) }.isSuccess) {
                select<Unit> {
                    barrier.onAwait { }
                    writer.onAwait { }
                }
            } else {
                writer.await()
            }
        }

        suspend fun finish() {
            pending.close()
            writer.await()
        }
    }
}
