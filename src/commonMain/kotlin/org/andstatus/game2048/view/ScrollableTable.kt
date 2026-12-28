package org.andstatus.game2048.view

import korlibs.image.font.getTextBounds
import korlibs.image.text.TextAlignment
import korlibs.korge.input.onMouseDrag
import korlibs.korge.input.onScroll
import korlibs.korge.view.Container
import korlibs.korge.view.container
import korlibs.korge.view.fastRoundRect
import korlibs.korge.view.fixedSizeContainer
import korlibs.korge.view.position
import korlibs.korge.view.solidRect
import korlibs.korge.view.text
import korlibs.math.geom.Point
import korlibs.math.geom.RectCorners
import korlibs.math.geom.Size
import kotlin.math.abs

internal fun <T> MyWindow.scrollableTable(
    columns: List<Pair<String, Double>>,
    rows: List<Pair<T, List<String>>>,
    onSelect: (T) -> Unit
) = with(viewData) {
    val listTop = winTop + cellMargin + buttonSize + buttonMargin
    val listWidth = winWidth - cellMargin * 2
    val listHeight = winTop + winHeight - listTop - cellMargin
    val rowHeight = buttonSize.toDouble()
    val textSize = defaultTextSize
    val headers = columns.map { (key, _) -> stringResources.label(key) }

    fun textWidth(value: String): Double = font.getTextBounds(textSize.toDouble(), value).width

    val columnWidths = columns.mapIndexed { column, (_, minimumWidth) ->
        val headerWidth = textWidth(headers[column])
        val valueWidth = rows.maxOfOrNull { (_, values) -> textWidth(values[column]) } ?: 0.0
        maxOf(textSize * minimumWidth, maxOf(headerWidth, valueWidth) + cellMargin)
    }
    val columnEdges = columnWidths.runningFold(cellMargin.toDouble()) { left, width -> left + width }
    val rowWidth = maxOf(listWidth, columnEdges.last())
    val maxScrollX = rowWidth - listWidth
    val rowStep = rowHeight + cellMargin
    val bodyHeight = (listHeight - rowStep).coerceAtLeast(0.0)
    val maxScrollY = (rows.size * rowStep - cellMargin - bodyHeight).coerceAtLeast(0.0)
    val rowCorners = RectCorners(2 * buttonRadius / minOf(rowWidth, rowHeight))

    fun Container.oneRow(index: Int, values: List<String>, action: (() -> Unit)? = null) {
        container {
            // The batch-rendered background follows the viewport's scissor, including at the top edge.
            fastRoundRect(Size(rowWidth, rowHeight), rowCorners, gameColors.buttonBackground)
            values.forEachIndexed { column, value ->
                if (value.isNotBlank()) {
                    text(value, textSize, gameColors.buttonText, font, TextAlignment.MIDDLE_LEFT) {
                        position(columnEdges[column], rowHeight / 2)
                    }
                }
            }
            position(0.0, index * rowStep)
            if (action != null) customOnClick { action() }
        }
    }

    fixedSizeContainer(Size(listWidth, listHeight), clip = true) {
        position(winLeft + cellMargin, listTop)
        solidRect(Size(listWidth, listHeight), gameColors.stageBackground)
        val header = container { oneRow(0, headers) }
        val body = fixedSizeContainer(Size(listWidth, bodyHeight), clip = true) {
            position(0.0, rowStep)
        }
        val content = body.container {
            rows.forEachIndexed { index, (item, values) ->
                oneRow(index, values) {
                    window.removeFromParent()
                    onSelect(item)
                }
            }
        }

        fun scrollHorizontally(x: Double) {
            content.x = x.coerceIn(-maxScrollX, 0.0)
            header.x = content.x
        }

        var dragStart = Point()
        var horizontalDrag: Boolean? = null
        onMouseDrag { drag ->
            if (drag.start) {
                dragStart = Point(content.x, content.y)
                horizontalDrag = null
            }
            val (dx, dy) = drag.localDXY
            if (horizontalDrag == null && maxOf(abs(dx), abs(dy)) >= cellMargin / 2) {
                horizontalDrag = abs(dx) > abs(dy) && maxScrollX > 0.0
            }
            when (horizontalDrag) {
                true -> scrollHorizontally(dragStart.x + dx)
                false -> content.y = (dragStart.y + dy).coerceIn(-maxScrollY, 0.0)
                null -> Unit
            }
        }

        onScroll { event ->
            val dx = event.scrollDeltaXPixels
            val dy = event.scrollDeltaYPixels
            if (event.isShiftDown || dy == 0f) {
                val delta = if (dx != 0f) dx else dy
                scrollHorizontally(content.x - delta)
            } else {
                content.y = (content.y - dy).coerceIn(-maxScrollY, 0.0)
            }
            event.stopPropagation()
        }
    }
}
