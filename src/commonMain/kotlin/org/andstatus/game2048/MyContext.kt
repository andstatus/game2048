package org.andstatus.game2048

import korlibs.korge.view.Stage
import kotlinx.atomicfu.AtomicRef
import org.andstatus.game2048.model.PliesPageData

class MyContext(stage: Stage) {
    val storage: MyStorage = MyStorage.load(stage)
    private val settingsRef: AtomicRef<Settings> = initAtomicReference(
        Settings.load(storage)
    )
    val settings: Settings get() = settingsRef.value

    val pliesPageData = PliesPageData(this)

    fun update(updater: (Settings) -> Settings): Unit {
        settingsRef.update(updater).also {
            it.save(storage)
        }
    }

    companion object {
        fun load(stage: Stage): MyContext = myMeasured("Settings loaded") { MyContext(stage) }
    }

    fun save() {
        settings.save(storage)
    }

    val currentGameId: Int?
        get() = storage.getIntOrNull(keyCurrentGameId)
}
