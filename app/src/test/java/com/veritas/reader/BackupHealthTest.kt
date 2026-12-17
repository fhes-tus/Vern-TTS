package com.veritas.reader

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class BackupHealthTest {
    private val today = LocalDate.of(2026, 12, 14)
    private fun health(daysAgo: Long?, status: AutomaticBackupStatus? = AutomaticBackupStatus.SAVED, working: Boolean = false) =
        backupHealth(daysAgo?.let(today::minusDays), status, working, today)

    @Test fun thePanelNeverCallsALibrarySafeWhenItIsNot() {
        assertEquals(BackupHealth.SAVED, health(0))
        assertEquals(BackupHealth.SAVED, health(14))
        assertEquals(BackupHealth.OLD, health(15))
        assertEquals(BackupHealth.NONE, health(null, null))
        assertEquals(BackupHealth.FAILED, health(0, AutomaticBackupStatus.FAILED))
        assertEquals(BackupHealth.FAILED, health(null, AutomaticBackupStatus.RETRYING))
        assertEquals(BackupHealth.SAVED, health(1, AutomaticBackupStatus.LOCAL_ONLY))
        assertEquals(BackupHealth.WORKING, health(30, AutomaticBackupStatus.FAILED, working = true))
    }
}
