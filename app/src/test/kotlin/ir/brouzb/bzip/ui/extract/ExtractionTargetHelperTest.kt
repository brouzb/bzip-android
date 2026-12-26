package ir.brouzb.bzip.ui.extract

import ir.brouzb.bzip.engine.ArchiveEntry
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class ExtractionTargetHelperTest {

    @Test
    fun cleansMultiPartAndCompoundArchiveNames() {
        assertEquals("Course", ExtractionTargetHelper.cleanFolderName(File("/Download/Course.part01.rar")))
        assertEquals("Logs", ExtractionTargetHelper.cleanFolderName(File("/Download/Logs.tar.gz")))
        assertEquals("Backup", ExtractionTargetHelper.cleanFolderName(File("/Download/Backup.7z.001")))
    }

    @Test
    fun expandsSelectedFoldersAndFilesToUniqueSortedIndices() {
        val entries = listOf(
            ArchiveEntry(0, "Docs", true, 0, 0, 0, false),
            ArchiveEntry(1, "Docs/a.pdf", false, 100, 80, 0, false),
            ArchiveEntry(2, "Docs/Sub/b.txt", false, 50, 40, 0, false),
            ArchiveEntry(3, "DocsExtra/c.txt", false, 50, 40, 0, false),
            ArchiveEntry(4, "movie.mkv", false, 900, 880, 0, false)
        )

        val indices = ExtractionTargetHelper.indicesForSelection(
            entries = entries,
            selectedFileIndices = setOf(4),
            selectedFolderPaths = setOf("Docs")
        )
        assertArrayEquals(intArrayOf(0, 1, 2, 4), indices)
    }
}