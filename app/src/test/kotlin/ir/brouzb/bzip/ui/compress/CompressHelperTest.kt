package ir.brouzb.bzip.ui.compress

import ir.brouzb.bzip.engine.OutputArchiveFormat
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class CompressHelperTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun buildsCleanArchiveNamesAndCollectsNestedItems() {
        val dir = tempFolder.newFolder("Project")
        val sub = File(dir, "docs").apply { mkdirs() }
        File(sub, "notes.txt").writeText("hello")
        val top = tempFolder.newFile("photo.jpg")

        assertEquals("photo", CompressHelper.suggestBaseName(listOf(top), tempFolder.root))
        assertEquals(
            File(tempFolder.root, "bundle.zip"),
            CompressHelper.resolveOutputFile(tempFolder.root, "bundle.zip", OutputArchiveFormat.ZIP)
        )
        assertEquals(
            File(tempFolder.root, "bundle.7z"),
            CompressHelper.resolveOutputFile(tempFolder.root, "bundle", OutputArchiveFormat.SEVEN_Z)
        )

        val items = CompressHelper.collectSourceItems(listOf(dir, top))
        assertEquals(
            listOf("photo.jpg", "Project", "Project/docs", "Project/docs/notes.txt"),
            items.map { it.archivePath }
        )
    }
}