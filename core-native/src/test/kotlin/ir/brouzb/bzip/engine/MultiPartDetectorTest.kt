package ir.brouzb.bzip.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class MultiPartDetectorTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun detectsPartRarVolumesAndCleansBaseName() {
        val p1 = tempFolder.newFile("Course.part1.rar")
        tempFolder.newFile("Course.part2.rar")
        tempFolder.newFile("Course.part03.rar")
        tempFolder.newFile("Other.part1.rar")

        val parts = MultiPartDetector.findArchiveParts(p1)
        assertEquals(3, parts.size)
        assertEquals("Course", MultiPartDetector.cleanArchiveBaseName(p1.name))
    }

    @Test
    fun detectsNumericSplitAndLegacyRarVolumes() {
        val s1 = tempFolder.newFile("Backup.7z.001")
        tempFolder.newFile("Backup.7z.002")
        assertEquals(2, MultiPartDetector.findArchiveParts(s1).size)
        assertEquals("Backup", MultiPartDetector.cleanArchiveBaseName(s1.name))

        val r0 = tempFolder.newFile("OldSet.rar")
        tempFolder.newFile("OldSet.r00")
        tempFolder.newFile("OldSet.r01")
        assertEquals(3, MultiPartDetector.findArchiveParts(r0).size)
        assertTrue(MultiPartDetector.isKnownArchiveExtension("archive.zst"))
    }
}