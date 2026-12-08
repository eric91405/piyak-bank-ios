package com.minseo.piyakbank.platform

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream

class PhotoKeeperTest {
    private class Document : ByteArrayOutputStream() {
        var closed = 0
        override fun close() { closed++; super.close() }
    }
    private val writer = PhotoWriter(Dispatchers.Unconfined)

    @Test fun aPickedDocumentGetsThePrintAndIsClosed() = runBlocking {
        val document = Document()
        val result = writer.write({ document }) { it.write(byteArrayOf(1, 2, 3)); true }
        assertEquals(PhotoResult.SAVED, result)
        assertArrayEquals(byteArrayOf(1, 2, 3), document.toByteArray())
        assertEquals(1, document.closed)
    }

    @Test fun closingThePickerWritesNothing() = runBlocking {
        var encoded = false
        assertEquals(PhotoResult.CANCELLED, writer.write(null) { encoded = true; true })
        assertFalse(encoded)
    }

    @Test fun aProviderThatGivesNoStreamOrFailsIsAFailedSave() = runBlocking {
        assertEquals(PhotoResult.FAILED, writer.write({ null }) { true })
        assertEquals(PhotoResult.FAILED, writer.write({ throw SecurityException("revoked") }) { true })
        val refused = Document()
        assertEquals(PhotoResult.FAILED, writer.write({ refused }) { false })
        assertEquals(1, refused.closed)
        val broken = Document()
        assertEquals(PhotoResult.FAILED, writer.write({ broken }) { throw IOException("disk full") })
        assertEquals(1, broken.closed)
        val unclosable = object : OutputStream() {
            override fun write(b: Int) = Unit
            override fun close() = throw IOException("close failed")
        }
        assertEquals(PhotoResult.FAILED, writer.write({ unclosable }) { true })
    }

    @Test fun cancellationIsNotReportedAsAFailedSave() {
        try {
            runBlocking { writer.write({ Document() }) { throw CancellationException("view model cleared") } }
            fail("Cancellation must propagate")
        } catch (_: CancellationException) { /* expected */ }
    }

    @Test fun theprintKeepsTheMiddleOfAWidePicture() {
        // 1000 × 770, the phone's panel: full height, the middle 616 columns.
        assertEquals(PhotoCrop(192, 0, 616, 770), PhotoCrop.of(1000, 770))
        // Already 4:5.
        assertEquals(PhotoCrop(0, 0, 960, 1200), PhotoCrop.of(960, 1200))
        // Taller than 4:5 loses top and bottom alike.
        assertEquals(PhotoCrop(0, 250, 800, 1000), PhotoCrop.of(800, 1500))
    }

    @Test fun aCropAlwaysStaysInsideThePicture() {
        for ((width, height) in listOf(1 to 1, 1 to 5000, 5000 to 1, 3 to 2, 0 to 0, 1080 to 2400, 2560 to 1600)) {
            val crop = PhotoCrop.of(width, height)
            assertTrue("$width×$height", crop.width >= 1 && crop.height >= 1 && crop.left >= 0 && crop.top >= 0)
            assertTrue("$width×$height", crop.left + crop.width <= maxOf(1, width) && crop.top + crop.height <= maxOf(1, height))
        }
    }
}
