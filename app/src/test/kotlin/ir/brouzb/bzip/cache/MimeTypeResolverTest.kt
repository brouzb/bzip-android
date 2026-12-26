package ir.brouzb.bzip.cache

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class MimeTypeResolverTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun resolvesVideoExtensionsAndBroadFallbacks() {
        val mkv = tempFolder.newFile("Episode01.MKV")
        val mp4 = tempFolder.newFile("clip.mp4")
        assertEquals("video/x-matroska", MimeTypeResolver.resolve(mkv))
        assertEquals("video/mp4", MimeTypeResolver.resolve(mp4))
        assertEquals("video/*", MimeTypeResolver.broadFallbackMime("video/x-matroska"))
    }

    @Test
    fun sniffsMagicBytesWhenExtensionMissing() {
        val noExtVideo = tempFolder.newFile("stream_blob")
        noExtVideo.writeBytes(byteArrayOf(0x1A, 0x45, 0xDF.toByte(), 0xA3.toByte(), 0x01, 0x02))
        assertEquals("video/x-matroska", MimeTypeResolver.resolve(noExtVideo))

        val noExtPdf = tempFolder.newFile("doc_blob")
        noExtPdf.writeBytes("%PDF-1.7\n".toByteArray())
        assertEquals("application/pdf", MimeTypeResolver.resolve(noExtPdf))
    }
}