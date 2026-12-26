package ir.brouzb.bzip.ui.common

import ir.brouzb.bzip.engine.ArchiveEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ArchiveTreeHelperTest {

    @Test
    fun synthesizesImplicitFoldersAndNavigatesCorrectly() {
        val entries = listOf(
            ArchiveEntry(0, "Season1/Ep01.mkv", false, 500_000, 480_000, 0, true),
            ArchiveEntry(1, "Season1/Subs/Ep01.srt", false, 12_000, 4_000, 0, true),
            ArchiveEntry(2, "readme.txt", false, 512, 200, 0, false)
        )

        val rootRows = ArchiveTreeHelper.buildRows(entries, "")
        assertEquals(2, rootRows.size)
        val folder = rootRows[0] as ViewerRow.FolderRow
        assertEquals("Season1", folder.displayName)
        assertEquals(2, folder.directChildCount)
        assertEquals("readme.txt", (rootRows[1] as ViewerRow.FileRow).displayName)

        val seasonRows = ArchiveTreeHelper.buildRows(entries, "Season1")
        assertEquals(2, seasonRows.size)
        assertEquals("Subs", (seasonRows[0] as ViewerRow.FolderRow).displayName)
        assertEquals("Ep01.mkv", (seasonRows[1] as ViewerRow.FileRow).displayName)

        assertEquals("Season1", ArchiveTreeHelper.parentFolderOf("Season1/Subs"))
        assertEquals("", ArchiveTreeHelper.parentFolderOf("Season1"))
        assertNull(ArchiveTreeHelper.parentFolderOf(""))
    }
}