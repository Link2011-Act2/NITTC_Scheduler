package jp.linkserver.nittcsc.logic

import org.junit.Assert.*
import org.junit.Test

class PdfScrollGeometryTest {
    @Test fun zoomPreservesPageCoordinatesAndFixedGaps() {
        val aspects = floatArrayOf(2f, 1f, 0.5f)
        val small = PdfScrollGeometry(aspects, 100, 6)
        val large = PdfScrollGeometry(aspects, 250, 6)
        assertEquals(128.5, small.mapTo(large, 53.5), 0.0001)
        assertEquals(131.0, small.mapTo(large, 56.0), 0.0001)
        assertEquals(412.0, small.mapTo(large, 172.0), 0.0001)
        for (i in 0..361) {
            val y = i + 0.25
            assertEquals(y, large.mapTo(small, small.mapTo(large, y)), 0.0001)
        }
    }

    @Test fun zoomOnLongDocumentsRetainsSubpixelPrecision() {
        val aspects = FloatArray(100000) { 0.5f }
        val normal = PdfScrollGeometry(aspects, 4000, 6)
        val zoomed = PdfScrollGeometry(aspects, 16000, 6)
        val y = normal.pixel(99999, 100) + 0.5
        assertEquals(99999 to 402, zoomed.positionAt(normal.mapTo(zoomed, y).toLong()))
    }

    @Test fun mixedPagesAndGapsMapContinuouslyInBothDirections() {
        val geometry = PdfScrollGeometry(floatArrayOf(2f, 1f, 0.5f), 100, 6)
        assertEquals(232L, geometry.distance(130))
        for (offset in 0..55) assertEquals(0 to offset, geometry.position(geometry.fraction(0, offset, 130), 130))
        assertEquals(1 to 0, geometry.position(56.0 / 232, 130))
        assertEquals(2 to 70, geometry.position(1.0, 130))
        assertEquals(1.0, geometry.fraction(2, 70, 130), 0.0)
    }
    @Test fun onePageAndLongZoomedDocumentIncludeBothEnds() {
        val page = PdfScrollGeometry(floatArrayOf(0.5f), 500, 6)
        assertEquals(0.0, page.fraction(0, 0, 1000), 0.0)
        assertEquals(0 to 500, page.position(1.0, 500))
        val many = PdfScrollGeometry(FloatArray(109) { if (it % 2 == 0) 0.5f else 2f }, 2200, 12)
        assertEquals(0 to 0, many.position(0.0, 650))
        val (last, offset) = many.position(1.0, 650)
        assertEquals(108, last)
        assertEquals(1.0, many.fraction(last, offset, 650), 0.0)
    }
}
