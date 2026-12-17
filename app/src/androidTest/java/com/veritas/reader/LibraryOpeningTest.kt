package com.veritas.reader

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** Screens open the library on the main thread, so doing so must not wait for work going on in the background. */
@RunWith(androidx.test.ext.junit.runners.AndroidJUnit4::class)
class LibraryOpeningTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun opensWhileTheLibraryIsBusy(): Boolean {
        DocumentRepository(context)
        val busy = CountDownLatch(1); val release = CountDownLatch(1); val opened = CountDownLatch(1)
        val holder = thread { synchronized(DocumentRepository.LIBRARY_WRITE_LOCK) { busy.countDown(); release.await(10, TimeUnit.SECONDS) } }
        busy.await()
        val opener = thread { DocumentRepository(context); opened.countDown() }
        val done = opened.await(2, TimeUnit.SECONDS)
        release.countDown(); holder.join(); opener.join()
        return done
    }

    @Test fun openingTheLibraryDoesNotWaitForBackgroundWork() = assertTrue(opensWhileTheLibraryIsBusy())

    @Test fun openingTheLibraryStillWaitsWhileARestoreIsUnfinished() {
        val restore = File(context.filesDir, "restore_transactions/check").apply { mkdirs() }
        try {
            val busy = CountDownLatch(1); val release = CountDownLatch(1); val opened = CountDownLatch(1)
            val holder = thread { synchronized(DocumentRepository.LIBRARY_WRITE_LOCK) { busy.countDown(); release.await(10, TimeUnit.SECONDS); restore.parentFile!!.deleteRecursively() } }
            busy.await()
            val opener = thread { DocumentRepository(context); opened.countDown() }
            assertTrue(!opened.await(1, TimeUnit.SECONDS))
            release.countDown(); holder.join(); opener.join()
        } finally { restore.parentFile!!.deleteRecursively() }
    }
}
