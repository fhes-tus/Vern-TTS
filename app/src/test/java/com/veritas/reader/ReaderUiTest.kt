package com.veritas.reader

import androidx.compose.runtime.snapshots.Snapshot
import com.veritas.reader.ui.ReaderUi
import com.veritas.reader.ui.ReaderUiState
import com.veritas.reader.ui.ReaderUiViews
import org.junit.Assert.*
import org.junit.Test

class ReaderUiTest {
    private fun getters(type: Class<*>) = type.methods.filter { it.parameterCount == 0 && it.declaringClass == type && it.name != "hashCode" &&
        (it.name.startsWith("get") || it.name.startsWith("is") || it.name.startsWith("has")) }.associateBy { it.name }

    @Test fun everyValueOfTheAppStateReachesTheScreens() {
        val state = getters(ReaderUiState::class.java); val screens = getters(ReaderUi::class.java)
        assertTrue("${state.size}", state.size > 150)
        assertEquals("Add the new value to ReaderUi too", emptySet<String>(), state.keys - screens.keys)
        val filled = ReaderUiState(draftText = "a", searchCursor = 3, readerPosition = 9, showSettingsHub = true, userName = "Ama")
        val ui = ReaderUi(); ui.show(filled)
        for ((name, read) in state) assertEquals(name, read.invoke(filled), screens.getValue(name).invoke(ui))
    }

    @Test fun onlyTheValueThatChangedIsWritten() {
        val ui = ReaderUi(ReaderUiState(documents = emptyList(), draftText = "a"))
        val written = mutableListOf<Any>()
        Snapshot.sendApplyNotifications()
        val watch = Snapshot.registerApplyObserver { changed, _ -> written.addAll(changed) }
        try {
            ui.show(ReaderUiState(documents = ArrayList(), draftText = "b")) // an equal list is not a change
            Snapshot.sendApplyNotifications()
            assertEquals(1, written.size)
            assertEquals("b", ui.draftText)
        } finally { watch.dispose() }
    }

    @Test fun theLibraryWaitsWhileABookIsOpen() {
        val views = ReaderUiViews(ReaderUiState(userName = "Ama"))
        val book = ReaderDocument("1", "Book", "TXT", "One.", listOf("One."), 1)
        views.show(ReaderUiState(userName = "Esi", activeDocument = book))
        assertEquals("Esi", views.app.userName); assertEquals("Ama", views.library.userName)
        views.show(ReaderUiState(userName = "Kojo"))
        assertEquals("Kojo", views.library.userName); assertNull(views.app.activeDocument)
    }
}
