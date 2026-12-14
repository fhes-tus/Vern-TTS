package com.veritas.reader

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(androidx.test.ext.junit.runners.AndroidJUnit4::class)
class FileBrowserRulesTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun back() {
        if (!Build.FINGERPRINT.contains("robolectric")) InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
        else rule.runOnUiThread {
            val top = android.view.inspector.WindowInspector.getGlobalWindowViews().last()
            for (action in listOf(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.ACTION_UP))
                top.dispatchKeyEvent(android.view.KeyEvent(action, android.view.KeyEvent.KEYCODE_BACK))
        }
        rule.waitForIdle()
    }

    @Test fun aFolderTheWalkPassesOverShowsItsFilesOnceOpened() {
        assumeTrue(Build.FINGERPRINT.contains("robolectric") || Build.VERSION.SDK_INT >= 30 && Environment.isExternalStorageManager())
        val stickers = File(Environment.getExternalStorageDirectory(), "Download/vern_check/Stickers").apply { mkdirs() }
        try {
            File(stickers, "page.txt").writeText("A page.")
            val opened = VeritasFileBrowserScanner.scan(context, emptyList(), true, VeritasBrowserLocation("Phone storage", filePath = stickers.absolutePath))
            assertEquals(listOf("page.txt"), opened.files.map { it.name })
            val parent = VeritasFileBrowserScanner.scan(context, emptyList(), true, VeritasBrowserLocation("Phone storage", filePath = stickers.parent))
            assertEquals(listOf("Stickers"), parent.files.map { it.name })
        } finally { stickers.parentFile!!.deleteRecursively() }
    }

    @Test fun severalApprovedFoldersCanAllBeReached() {
        val roots = listOf("Books", "Papers").map { VeritasBrowserRoot(Uri.parse("content://veritas.test.documents/tree/$it"), it) }
        val start = VeritasFileBrowserScanner.scan(context, roots)
        assertEquals(listOf("Books", "Papers"), start.files.map { it.name })
        assertTrue(start.files.all { it.isDirectory && it.targetLocation?.rootUri == it.uri })
        assertEquals("Books", VeritasFileBrowserScanner.initialLocation(context, roots.take(1), false)?.rootLabel)
    }

    @Test fun backLeavesOneFolderAtATime() {
        val steps = mutableListOf<String>()
        val depth = androidx.compose.runtime.mutableIntStateOf(1)
        rule.setContent {
            FileBrowserDialog(
                roots = emptyList(), entries = emptyList(), location = VeritasBrowserLocation("Phone storage", filePath = "/storage"),
                canGoUp = depth.intValue > 0, scanning = false, message = null, allFilesAccessGranted = true, importing = false, importingName = "",
                onDismiss = { steps += "close" }, onPickFolder = {}, onRequestAllFilesAccess = {}, onOpenFilePicker = {}, onRefresh = {},
                onGoUp = { steps += "up"; depth.intValue-- }, onEnterDirectory = {}, onRemoveAllAccess = {}, onImportFile = {}, onImportMultipleFiles = { _, _ -> })
        }
        rule.waitForIdle()
        back()
        assertEquals(listOf("up"), steps)
        back()
        assertEquals(listOf("up", "close"), steps)
    }
}
