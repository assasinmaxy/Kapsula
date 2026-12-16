package app.kapsula.export

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.InputStream
import java.io.OutputStream

class StreamingSafWriterTest {

    @Test
    fun streamsBytesInChunksAndReportsProgress() = runBlocking {
        val payload = ByteArray(300_000) { (it % 251).toByte() }
        val sink = java.io.ByteArrayOutputStream()
        val progress = mutableListOf<Long>()
        val result = StreamingSafWriter.copyTo(
            source = payload.inputStream(),
            openOutput = { sink },
            cleanup = {},
            onProgress = { progress.add(it) }
        )
        assertTrue(result.isSuccess)
        assertEquals(payload.size.toLong(), result.getOrThrow())
        assertEquals(payload.size, sink.size())
        assertTrue(progress.size > 1)
        assertEquals(payload.size.toLong(), progress.last())
    }

    @Test
    fun failedWriteDeletesPartialDestination() = runBlocking {
        val target = File.createTempFile("kapsula_partial", ".md")
        target.delete()
        val failingInputStream = object : InputStream() {
            private var served = 0
            override fun read(): Int {
                if (served++ < 1024) return 65
                throw java.io.IOException("simulated read error")
            }
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                throw java.io.IOException("simulated read error")
            }
        }
        val result = StreamingSafWriter.copyTo(
            source = failingInputStream,
            openOutput = { target.outputStream() },
            cleanup = { target.delete() }
        )
        assertTrue(result.isFailure)
        assertFalse("Partial plaintext file must be removed", target.exists())
    }

    @Test
    fun targetUriFailureTriggersDelete() = runBlocking {
        var deleted = false
        val result = StreamingSafWriter.copyTo(
            source = "data".toByteArray().inputStream(),
            openOutput = {
                object : OutputStream() {
                    override fun write(b: Int) {
                        throw java.io.IOException("disk full")
                    }
                }
            },
            cleanup = { deleted = true }
        )
        assertTrue(result.isFailure)
        assertTrue("Cleanup must run after a write error", deleted)
    }

    @Test
    fun writeToFileRemovesFileOnFailure() = runBlocking {
        val target = File.createTempFile("kapsula_direct", ".bin")
        val failing = object : InputStream() {
            override fun read(): Int = throw java.io.IOException("boom")
        }
        val result = StreamingSafWriter.copyTo(
            source = failing,
            openOutput = { target.outputStream() },
            cleanup = { target.delete() }
        )
        assertTrue(result.isFailure)
        assertFalse(target.exists())
    }
}
