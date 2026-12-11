package jp.linkserver.nittcsc.logic

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlin.random.Random

class LargeQrFramesTest {
    @Test fun fastLoopUsesPackedSizeAndExactChunkBoundaries() {
        assertEquals(142L, LargeQrFrames.fastLoopSeconds(1025 * 1024L))
        assertEquals(1L, LargeQrFrames.fastLoopSeconds(1))
        assertEquals(34953, LargeQrFrames.count(LargeQrFrames.MAX_BYTES))
        assertEquals(2272L, LargeQrFrames.fastLoopSeconds(LargeQrFrames.MAX_BYTES))
    }

    @get:Rule val temp = TemporaryFolder()

    @Test fun oneMiBShuffledWithDuplicatesRestoresExactHash() {
        val data = temp.newFile().apply { writeBytes(Random(26).nextBytes(1024 * 1024)) }
        val expected = LargeQrFrames.sha256(data)
        LargeQrFrames.Sender(data).use { sender ->
            assertEquals(2185, sender.total)
            LargeQrFrames.Receiver(temp.root).use { receive ->
                val indices = (0 until sender.total).shuffled(Random(32))
                indices.forEachIndexed { i, index ->
                    val part = LargeQrFrames.parse(sender.frame(index))
                    val ready = receive.add(part)
                    if (i + 1 < sender.total) {
                        assertNull(ready)
                        if (i % 5 == 0) assertNull(receive.add(part))
                    } else assertEquals(expected, LargeQrFrames.sha256(ready!!))
                }
            }
        }
    }

    @Test fun rejectsMixedDuplicateCorruptAndOutOfRangeParts() {
        val file = temp.newFile().apply { writeBytes(Random(1).nextBytes(800)) }
        LargeQrFrames.Sender(file).use { sender ->
            val first = LargeQrFrames.parse(sender.frame(0))
            LargeQrFrames.Receiver(temp.root).use { r ->
                r.add(first)
                assertThrows(QrShareException::class.java) { r.add(first.copy(header = first.header.copy(id = "1".repeat(32)))) }
                assertThrows(QrShareException::class.java) { r.add(first.copy(bytes = first.bytes.reversedArray())) }
                val last = LargeQrFrames.parse(sender.frame(1))
                assertThrows(QrShareException::class.java) { r.add(last.copy(bytes = last.bytes.reversedArray())) }
            }
            assertThrows(IllegalArgumentException::class.java) { LargeQrFrames.parse(sender.frame(0).replace(":2:0:", ":2:99:")) }
            assertThrows(IllegalArgumentException::class.java) { LargeQrFrames.count(LargeQrFrames.MAX_BYTES + 1) }
        }
        assertTrue(temp.root.list().orEmpty().isEmpty())
    }
}
