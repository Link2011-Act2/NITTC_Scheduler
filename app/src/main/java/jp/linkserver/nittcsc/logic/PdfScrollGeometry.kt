package jp.linkserver.nittcsc.logic

import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** Pixel positions in the LazyColumn, including its spacing but no trailing gap. */
internal class PdfScrollGeometry(aspects: FloatArray, val width: Int, private val gap: Int) {
    private val starts = LongArray(aspects.size)
    private val heights = IntArray(aspects.size)
    private val contentHeight: Long

    init {
        require(aspects.isNotEmpty() && width > 0 && gap >= 0)
        var top = 0L
        for (page in aspects.indices) {
            require(aspects[page].isFinite() && aspects[page] > 0)
            starts[page] = top
            // Stay within Compose's representable layout constraints for unusually narrow pages.
            heights[page] = (width / aspects[page]).roundToInt().coerceIn(1, 32760)
            top += heights[page].toLong() + gap
        }
        contentHeight = top - gap
    }

    val count get() = heights.size
    fun height(page: Int) = heights[page]
    fun pixel(page: Int, offset: Int) = starts[page] + offset

    // ページ内は高さに比例させ、ページ間の固定余白はそのまま保つ。
    fun mapTo(target: PdfScrollGeometry, y: Double): Double {
        if (this === target) return y
        val page = pageAt(y.toLong())
        val local = y - starts[page]
        val height = heights[page]
        return target.starts[page] + if (local < height) {
            local / height * target.height(page)
        } else {
            target.height(page) + (local - height)
        }
    }

    fun distance(viewport: Int) = (contentHeight - viewport).coerceAtLeast(0)
    fun fraction(page: Int, offset: Int, viewport: Int): Double {
        val distance = distance(viewport)
        if (distance == 0L) return 0.0
        return ((starts[page.coerceIn(starts.indices)] + offset).toDouble() / distance).coerceIn(0.0, 1.0)
    }

    fun position(fraction: Double, viewport: Int): Pair<Int, Int> {
        val pixel = (distance(viewport) * fraction.coerceIn(0.0, 1.0)).roundToLong()
        return positionAt(pixel)
    }

    private fun pageAt(pixel: Long): Int {
        val index = starts.binarySearch(pixel)
        return if (index >= 0) index else (-index - 2).coerceAtLeast(0)
    }

    fun positionAt(pixel: Long): Pair<Int, Int> {
        val page = pageAt(pixel)
        return page to (pixel - starts[page]).toInt()
    }
}
