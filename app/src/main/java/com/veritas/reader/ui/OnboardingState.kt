package com.veritas.reader.ui

import com.veritas.reader.R

import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import com.veritas.reader.ui.screens.VeritasHomeTab

data class ReadingInterestOption(
    val id: String,
    /** Saved as it is, so it stays in English. */
    val label: String,
    @StringRes val shown: Int
)

val ReadingInterestOptions = listOf(
    ReadingInterestOption(
        id = "pdf",
        label = "PDF & Research",
        shown = R.string.vern_setup_kind_pdf
    ),
    ReadingInterestOption(
        id = "books",
        label = "Books & Novels",
        shown = R.string.vern_setup_kind_books
    ),
    ReadingInterestOption(
        id = "web",
        label = "Web & Articles",
        shown = R.string.vern_setup_kind_web
    ),
    ReadingInterestOption(
        id = "study",
        label = "Study & Learning",
        shown = R.string.vern_setup_kind_study
    ),
    ReadingInterestOption(
        id = "faith",
        label = "Faith & Reflection",
        shown = R.string.vern_setup_kind_faith
    ),
    ReadingInterestOption(
        id = "mix",
        label = "A Bit of Everything",
        shown = R.string.vern_setup_kind_mix
    )
)

/** The app tour, in order: each step lights a real button. The reader's own buttons are taught by tips when a book opens. */
enum class OnboardingStep(val targetKey: String, internal val tab: VeritasHomeTab, @StringRes val titleRes: Int, @StringRes val bodyRes: Int) {
    ADD("add_fab", VeritasHomeTab.LIBRARY, R.string.tour_add_title, R.string.tour_add_body),
    LIBRARY("library_tab", VeritasHomeTab.LIBRARY, R.string.ui_library, R.string.tour_library_body),
    STUDY("study_tab", VeritasHomeTab.STUDY, R.string.ui_study, R.string.tour_study_body),
    NOTES("notes_tab", VeritasHomeTab.NOTES, R.string.ui_notes, R.string.tour_notes_body),
    MENU("insights_trigger", VeritasHomeTab.HOME, R.string.ui_menu, R.string.tour_menu_body),
    SETTINGS("settings_trigger", VeritasHomeTab.HOME, R.string.ui_settings, R.string.tour_settings_body)
}

object OnboardingController {
    var activeStep by mutableStateOf<OnboardingStep?>(null)
    val componentBounds = mutableStateMapOf<String, Rect>()

    fun updateBounds(key: String, coordinates: LayoutCoordinates) {
        if (coordinates.isAttached) {
            componentBounds[key] = coordinates.boundsInRoot()
        } else {
            componentBounds.remove(key)
        }
    }
}
