package org.andstatus.game2048.view

import korlibs.image.font.VectorFont

internal actual suspend fun platformGameFont(language: String): VectorFont = loadBundledGameFont()
