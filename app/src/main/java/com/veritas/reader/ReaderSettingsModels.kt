package com.veritas.reader

import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID

data class ReaderSettings(
    val fontSizeSp: Int = 18,
    val sectionSpacingDp: Int = 10,
    val showSectionNumbers: Boolean = true,
    val autoPlayQueue: Boolean = true,
    val themeId: String = VeritasThemeCatalog.DEFAULT_ID,
    val previousThemeId: String? = null,
    val themePackId: String = VeritasThemePackCatalog.DEFAULT_ID,
    val customAccentColor: String = "",
    val wallpaperColors: Boolean = false,
    val adaptiveCover: Boolean = false,
    // false = subtle container-tone hero card (theme-matched); true = the original
    // vivid accent-gradient "poster" style. User-selectable — neither is imposed.
    val vibrantHero: Boolean = false,
    // Weekly data-only backup written to app storage (last 4 kept), so there is
    // always a recent backup even if the user never exports manually.
    val autoBackupWeekly: Boolean = true,
    // Opt-in daily reading target in minutes. 0 = no goal set — the hero goal bar
    // and the reminder only appear once the user chooses to set one.
    val dailyGoalMinutes: Int = 0,
    val streakReminderEnabled: Boolean = false,
    // Accessibility: collapse decorative motion (entrances, pulses) to instants.
    val reduceMotion: Boolean = false,
    val reduceTransparency: Boolean = false,
    val glassFloatingControls: Boolean = false,
    // Typeface for the whole app, chrome and reading text alike. "system" keeps the
    // platform default; see VeritasUiFont.
    val uiFontId: String = DEFAULT_UI_FONT_ID,
    // Font for the reading text only. Blank = same as uiFontId. A built-in font id
    // or "dl:<id>" for a font downloaded in the reader (see ReaderFonts.kt).
    val readerFontId: String = "",
    // Font for the Listen page's text, independent of the reader. Blank = app font.
    val listenFontId: String = "",
    // Accessibility / Focus: bold initial word letters to guide eye fixation
    val bionicReading: Boolean = false,
    // Shake phone in final 60s of sleep timer to extend by 10 minutes
    val shakeToExtendSleepTimer: Boolean = true,
    // Accessibility / Reader: toggle whether tapping canvas collapses top & bottom bars
    val collapsibleReaderBars: Boolean = true,
    // Accessibility / Navigation: show or hide text labels beneath navigation bar icons
    val showNavLabels: Boolean = true,
    // Paper tone: "active_theme", "dark", "natural_white", "warm_sepia"
    val paperToneMode: String = "active_theme",
    // AMOLED pure black background mode for dark themes
    val amoledMode: Boolean = false,
    // Contextual gestures: show helpful tips from time to time (pinch, double tap, long press)
    val showGestureTips: Boolean = true,
    /** Two pages side by side, on a tablet held sideways. */
    val twoPages: Boolean = true,
    val launcherPalette: String = "indigo",
    val splashAnimation: String = "bloom",
    val scatteredCards: Boolean = false,
    val pageTurnStyle: String = "slide",
    val readingLayout: String = "pages",
    val pdfNavigationMode: String = "scroll",
    val listenFontSizeSp: Int = 18
) {
    fun toJson(): JSONObject = JSONObject()
        .put("fontSizeSp", fontSizeSp)
        .put("listenFontSizeSp", listenFontSizeSp)
        .put("sectionSpacingDp", sectionSpacingDp)
        .put("showSectionNumbers", showSectionNumbers)
        .put("autoPlayQueue", autoPlayQueue)
        .put("themeId", themeId)
        .put("previousThemeId", previousThemeId)
        .put("themePackId", themePackId)
        .put("customAccentColor", normalizeCustomAccent(customAccentColor))
        .put("wallpaperColors", wallpaperColors)
        .put("adaptiveCover", adaptiveCover)
        .put("vibrantHero", vibrantHero)
        .put("autoBackupWeekly", autoBackupWeekly)
        .put("dailyGoalMinutes", dailyGoalMinutes)
        .put("streakReminderEnabled", streakReminderEnabled)
        .put("reduceMotion", reduceMotion)
        .put("reduceTransparency", reduceTransparency)
        .put("glassFloatingControls", glassFloatingControls)
        .put("uiFontId", uiFontId)
        .put("readerFontId", readerFontId)
        .put("listenFontId", listenFontId)
        .put("bionicReading", bionicReading)
        .put("shakeToExtendSleepTimer", shakeToExtendSleepTimer)
        .put("collapsibleReaderBars", collapsibleReaderBars)
        .put("showNavLabels", showNavLabels)
        .put("paperToneMode", paperToneMode)
        .put("amoledMode", amoledMode)
        .put("showGestureTips", showGestureTips)
        .put("twoPages", twoPages)
        .put("launcherPalette", launcherPalette)
        .put("splashAnimation", splashAnimation)
        .put("scatteredCards", scatteredCards)
        .put("pageTurnStyle", pageTurnStyle)
        .put("readingLayout", readingLayout)
        .put("pdfNavigationMode", pdfNavigationMode)

    companion object {
        /** New installs use Crisp (Outfit); see docs/ui-review-2026-12-07.md, "Decision: identity default". */
        const val DEFAULT_UI_FONT_ID = "crisp"
        /** Saved settings that predate a key keep the look they had: Midnight and the system font. */
        private const val LEGACY_THEME_ID = "midnight_system"
        private const val LEGACY_UI_FONT_ID = "system"

        fun fromJson(obj: JSONObject): ReaderSettings {
            val rawThemeId = obj.optString("themeId", LEGACY_THEME_ID)
            val migratedPack = if (rawThemeId == "material_you") "material_you" else obj.optString("themePackId", VeritasThemePackCatalog.DEFAULT_ID)
            val migratedTheme = if (rawThemeId == "material_you") "default_dark_2026" else rawThemeId
            return ReaderSettings(
                fontSizeSp = obj.optInt("fontSizeSp", 18).coerceIn(10, 28),
                // Preserve the previous Listen size once, then save the two sizes independently.
                listenFontSizeSp = obj.optInt("listenFontSizeSp", obj.optInt("fontSizeSp", 18)).coerceIn(10, 28),
                sectionSpacingDp = obj.optInt("sectionSpacingDp", 10).coerceIn(6, 24),
                showSectionNumbers = obj.optBoolean("showSectionNumbers", true),
                autoPlayQueue = obj.optBoolean("autoPlayQueue", true),
                themeId = VeritasThemeCatalog.normalizeThemeId(migratedTheme),
                previousThemeId = obj.optString("previousThemeId").takeIf { it.isNotBlank() },
                themePackId = VeritasThemePackCatalog.normalizePackId(migratedPack),
                customAccentColor = normalizeCustomAccent(obj.optString("customAccentColor", "")),
                wallpaperColors = obj.optBoolean("wallpaperColors", false),
                adaptiveCover = obj.optBoolean("adaptiveCover", false),
                vibrantHero = obj.optBoolean("vibrantHero", false),
                autoBackupWeekly = obj.optBoolean("autoBackupWeekly", true),
                dailyGoalMinutes = obj.optInt("dailyGoalMinutes", 0).coerceIn(0, 180),
                streakReminderEnabled = obj.optBoolean("streakReminderEnabled", false),
                reduceMotion = obj.optBoolean("reduceMotion", false),
                reduceTransparency = obj.optBoolean("reduceTransparency", false),
                glassFloatingControls = obj.optBoolean("glassFloatingControls", false),
                uiFontId = obj.optString("uiFontId", LEGACY_UI_FONT_ID),
                readerFontId = obj.optString("readerFontId", ""),
                listenFontId = obj.optString("listenFontId", ""),
                bionicReading = obj.optBoolean("bionicReading", false),
                shakeToExtendSleepTimer = obj.optBoolean("shakeToExtendSleepTimer", true),
                collapsibleReaderBars = obj.optBoolean("collapsibleReaderBars", true),
                showNavLabels = obj.optBoolean("showNavLabels", true),
                paperToneMode = obj.optString("paperToneMode", "active_theme"),
                amoledMode = obj.optBoolean("amoledMode", false),
                showGestureTips = obj.optBoolean("showGestureTips", true),
                twoPages = obj.optBoolean("twoPages", true),
                launcherPalette = obj.optString("launcherPalette", "indigo").takeIf { it in VernCustomization.paletteIds } ?: "indigo",
                splashAnimation = obj.optString("splashAnimation", "bloom").takeIf { it in listOf("bloom", "fade", "rise", "none") } ?: "bloom",
                scatteredCards = obj.optBoolean("scatteredCards", false),
                pageTurnStyle = obj.optString("pageTurnStyle", "slide").takeIf { it in listOf("slide", "flip", "hinge", "none") } ?: "slide",
                readingLayout = obj.optString("readingLayout", "pages").takeIf { it in listOf("pages", "scroll") } ?: "pages",
                pdfNavigationMode = obj.optString("pdfNavigationMode", "scroll").takeIf { it in listOf("swipe", "scroll") } ?: "scroll"
            )
        }
    }
}


data class VoiceSettings(
    val enginePackage: String = "",
    val engineLabel: String = "System default",
    val voiceName: String = "",
    val voiceLabel: String = "System default voice",
    val localeTag: String = "",
    val profileName: String = "Balanced",
    val preferredRate: Float = 1.0f,
    val preferredPitch: Float = 1.0f,
    val showNetworkVoices: Boolean = false,
    val voiceShaping: Boolean = true
) {
    val displayName: String
        get() = if (voiceName.isBlank()) voiceLabel.ifBlank { "System default voice" } else voiceLabel.ifBlank { voiceName }

    fun toJson(): JSONObject = JSONObject()
        .put("enginePackage", enginePackage)
        .put("engineLabel", engineLabel)
        .put("voiceName", voiceName)
        .put("voiceLabel", voiceLabel)
        .put("localeTag", localeTag)
        .put("profileName", profileName)
        .put("preferredRate", SpeechDelivery.userRate(preferredRate).toDouble())
        .put("preferredPitch", SpeechDelivery.userPitch(preferredPitch).toDouble())
        .put("showNetworkVoices", showNetworkVoices)
        .put("voiceShaping", voiceShaping)

    companion object {
        fun fromJson(obj: JSONObject): VoiceSettings = VoiceSettings(
            enginePackage = obj.optString("enginePackage"),
            engineLabel = obj.optString("engineLabel", "System default"),
            voiceName = obj.optString("voiceName"),
            voiceLabel = obj.optString("voiceLabel", "System default voice"),
            localeTag = obj.optString("localeTag"),
            profileName = obj.optString("profileName", "Balanced"),
            preferredRate = SpeechDelivery.userRate(obj.optDouble("preferredRate", 1.0).toFloat()),
            preferredPitch = SpeechDelivery.userPitch(obj.optDouble("preferredPitch", 1.0).toFloat()),
            showNetworkVoices = obj.optBoolean("showNetworkVoices", false),
            voiceShaping = obj.optBoolean("voiceShaping", true)
        )
    }
}




data class BookCharacter(
    val id: String,
    val name: String,
    val genderLabel: String = "Neutral",
    val voiceName: String? = null,
    val pitchMultiplier: Float = 1.0f,
    val rateMultiplier: Float = 1.0f,
    val enginePackage: String? = null,
    val localeTag: String = "",
    /** The book this person belongs to; blank means every book. */
    val bookId: String = ""
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("bookId", bookId)
        .put("name", name)
        .put("genderLabel", genderLabel)
        .put("voiceName", voiceName ?: "")
        .put("enginePackage", enginePackage ?: JSONObject.NULL)
        .put("localeTag", localeTag)
        .put("pitchMultiplier", SpeechDelivery.userPitch(pitchMultiplier).toDouble())
        .put("rateMultiplier", SpeechDelivery.userRate(rateMultiplier).toDouble())

    companion object {
        fun fromJson(obj: JSONObject): BookCharacter = BookCharacter(
            id = obj.optString("id").ifBlank { UUID.randomUUID().toString() },
            name = obj.optString("name", "Character"),
            genderLabel = obj.optString("genderLabel", "Neutral"),
            voiceName = obj.optString("voiceName").takeIf { it.isNotBlank() },
            enginePackage = if (obj.isNull("enginePackage")) null else obj.optString("enginePackage"),
            localeTag = obj.optString("localeTag"),
            bookId = obj.optString("bookId"),
            pitchMultiplier = SpeechDelivery.userPitch(obj.optDouble("pitchMultiplier", 1.0).toFloat()),
            rateMultiplier = SpeechDelivery.userRate(obj.optDouble("rateMultiplier", 1.0).toFloat())
        )
    }
}

data class NarrationSettings(
    val enabled: Boolean = false,
    val dialogueDetection: Boolean = true,
    val narratorRateMultiplier: Float = 1.0f,
    val narratorPitchMultiplier: Float = 1.0f,
    val dialogueRateMultiplier: Float = 1.02f,
    val dialoguePitchMultiplier: Float = 1.03f,
    val showDialogueBadges: Boolean = true,
    val fullCastEnabled: Boolean = true,
    val characterProfiles: List<BookCharacter> = listOf(
        BookCharacter(id = "narrator", name = "Narrator", genderLabel = "Neutral", pitchMultiplier = 1.0f, rateMultiplier = 1.0f),
        BookCharacter(id = "dialogue", name = "Dialogue (Default)", genderLabel = "Female", pitchMultiplier = 1.03f, rateMultiplier = 1.02f)
    ),
    val punctuationExpressionEnabled: Boolean = true,
    val punctuationExpressionStrength: Float = 0.5f
) {
    /** The cast for one book: its own characters, plus any that were saved for every book. */
    internal fun forBook(documentId: String?): NarrationSettings =
        copy(characterProfiles = characterProfiles.filter { it.bookId.isBlank() || it.bookId == documentId }.sortedBy { it.bookId.isBlank() })

    /** Characters whose voice cannot be used right now speak in the reading voice instead of stopping the book. */
    internal fun withoutVoices(unavailable: Set<String>): NarrationSettings = if (unavailable.isEmpty()) this else
        copy(characterProfiles = characterProfiles.map { if (it.voiceName in unavailable) it.copy(voiceName = null, enginePackage = null, localeTag = "") else it })

    internal fun normalizedDelivery(): NarrationSettings = copy(
        narratorRateMultiplier = SpeechDelivery.legacyRate(narratorRateMultiplier),
        narratorPitchMultiplier = SpeechDelivery.legacyPitch(narratorPitchMultiplier),
        dialogueRateMultiplier = SpeechDelivery.legacyRate(dialogueRateMultiplier, 1.02f),
        dialoguePitchMultiplier = SpeechDelivery.legacyPitch(dialoguePitchMultiplier, 1.03f),
        punctuationExpressionStrength = SpeechDelivery.strength(punctuationExpressionStrength),
        characterProfiles = characterProfiles.map { it.copy(rateMultiplier = SpeechDelivery.userRate(it.rateMultiplier),
            pitchMultiplier = SpeechDelivery.userPitch(it.pitchMultiplier)) }
    )

    fun toJson(): JSONObject {
        val delivery = normalizedDelivery()
        val array = JSONArray()
        delivery.characterProfiles.forEach { array.put(it.toJson()) }
        return JSONObject()
            .put("castVersion", 2)
            .put("enabled", enabled)
            .put("dialogueDetection", dialogueDetection)
            .put("narratorRateMultiplier", delivery.narratorRateMultiplier.toDouble())
            .put("narratorPitchMultiplier", delivery.narratorPitchMultiplier.toDouble())
            .put("dialogueRateMultiplier", delivery.dialogueRateMultiplier.toDouble())
            .put("dialoguePitchMultiplier", delivery.dialoguePitchMultiplier.toDouble())
            .put("showDialogueBadges", showDialogueBadges)
            .put("fullCastEnabled", fullCastEnabled)
            .put("punctuationExpressionEnabled", punctuationExpressionEnabled)
            .put("punctuationExpressionStrength", delivery.punctuationExpressionStrength.toDouble())
            .put("characterProfiles", array)
    }

    companion object {
        fun fromJson(obj: JSONObject): NarrationSettings {
            val list = mutableListOf<BookCharacter>()
            val array = obj.optJSONArray("characterProfiles")
            if (array != null) {
                for (i in 0 until array.length()) {
                    array.optJSONObject(i)?.let { list.add(BookCharacter.fromJson(it)) }
                }
            }
            if (list.isEmpty()) {
                list.add(BookCharacter(id = "narrator", name = "Narrator", genderLabel = "Neutral", pitchMultiplier = 1.0f, rateMultiplier = 1.0f))
                list.add(BookCharacter(id = "dialogue", name = "Dialogue (Default)", genderLabel = "Female", pitchMultiplier = 1.03f, rateMultiplier = 1.02f))
            }
            return NarrationSettings(
                enabled = obj.optBoolean("enabled", false),
                dialogueDetection = obj.optBoolean("dialogueDetection", true),
                narratorRateMultiplier = SpeechDelivery.legacyRate(obj.optDouble("narratorRateMultiplier", 1.0).toFloat()),
                narratorPitchMultiplier = SpeechDelivery.legacyPitch(obj.optDouble("narratorPitchMultiplier", 1.0).toFloat()),
                dialogueRateMultiplier = SpeechDelivery.legacyRate(obj.optDouble("dialogueRateMultiplier", 1.02).toFloat(), 1.02f),
                dialoguePitchMultiplier = SpeechDelivery.legacyPitch(obj.optDouble("dialoguePitchMultiplier", 1.03).toFloat(), 1.03f),
                showDialogueBadges = obj.optBoolean("showDialogueBadges", true),
                fullCastEnabled = obj.optBoolean("fullCastEnabled", true),
                characterProfiles = list,
                punctuationExpressionEnabled = obj.optBoolean("punctuationExpressionEnabled", true),
                punctuationExpressionStrength = SpeechDelivery.strength(obj.optDouble("punctuationExpressionStrength", 0.5).toFloat())
            )
        }
    }
}

data class AskAiSettings(
    val assistantId: String = "chooser",
    val assistantLabel: String = "Choose each time",
    val packageName: String = "",
    val promptTemplate: String = "Answer clearly using this selected Vern text:\n\n{selection}"
) {
    fun toJson(): JSONObject = JSONObject()
        .put("assistantId", assistantId)
        .put("assistantLabel", assistantLabel)
        .put("packageName", packageName)
        .put("promptTemplate", promptTemplate)

    companion object {
        fun fromJson(obj: JSONObject): AskAiSettings = AskAiSettings(
            assistantId = obj.optString("assistantId", "chooser"),
            assistantLabel = obj.optString("assistantLabel", "Choose each time"),
            packageName = obj.optString("packageName"),
            promptTemplate = obj.optString(
                "promptTemplate",
                "Answer clearly using this selected Vern text:\n\n{selection}"
            )
        )
    }
}

object NarrationAnalyzer {
    fun isDialogue(text: String): Boolean = LiteraryDialogue.cues(listOf(ReaderSentence(0, text, 1))).firstOrNull()?.dialogue == true
    fun extractSpeakerName(text: String): String? = LiteraryDialogue.speakerName(text)

    fun getActiveCharacter(text: String, settings: NarrationSettings, cue: NarrationCue? = null): BookCharacter {
        val resolved = cue ?: LiteraryDialogue.cues(listOf(ReaderSentence(0, text, 1))).first()
        if (!settings.enabled || !settings.dialogueDetection || !resolved.dialogue) {
            return settings.characterProfiles.firstOrNull { it.id == "narrator" }
                ?: BookCharacter("narrator", "Narrator", pitchMultiplier = settings.narratorPitchMultiplier, rateMultiplier = settings.narratorRateMultiplier)
        }
        if (settings.fullCastEnabled && resolved.speaker != null) {
            // "Holmes" can identify "Sherlock Holmes" only when that surname is unambiguous in the cast.
            CastNames.find(resolved.speaker, settings.characterProfiles.filter { it.id != "narrator" && it.id != "dialogue" }) { it.name }
                ?.let { return it }
        }
        return settings.characterProfiles.firstOrNull { it.id == "dialogue" }
            ?: BookCharacter("dialogue", "Dialogue (Default)", pitchMultiplier = settings.dialoguePitchMultiplier, rateMultiplier = settings.dialogueRateMultiplier)
    }

    fun effectiveRate(baseRate: Float, settings: NarrationSettings, text: String, allowPunctuationExpression: Boolean = true, cue: NarrationCue? = null): Float {
        val characterRate = if (settings.enabled) SpeechDelivery.userRate(getActiveCharacter(text, settings, cue).rateMultiplier) else 1f
        val punctuationRate = if (allowPunctuationExpression && settings.punctuationExpressionEnabled)
            SpeechPunctuation.rateMultiplier(text, settings.punctuationExpressionStrength) else 1f
        return SpeechDelivery.rate(SpeechDelivery.rate(baseRate) * characterRate * punctuationRate)
    }

    fun effectivePitch(basePitch: Float, settings: NarrationSettings, text: String, allowPunctuationExpression: Boolean = true, cue: NarrationCue? = null): Float {
        val characterPitch = if (settings.enabled) SpeechDelivery.userPitch(getActiveCharacter(text, settings, cue).pitchMultiplier) else 1f
        val punctuationPitch = if (allowPunctuationExpression && settings.punctuationExpressionEnabled)
            SpeechPunctuation.pitchMultiplier(text, settings.punctuationExpressionStrength) else 1f
        return SpeechDelivery.pitch(SpeechDelivery.pitch(basePitch) * characterPitch * punctuationPitch)
    }
}

data class ExtractedImport(
    val title: String,
    val text: String,
    val sourceLabel: String,
    val note: String? = null,
    val pageCount: Int = 0,
    val partial: Boolean = false,
    val skippedPictures: Int = 0,
    val picturePages: Int = 0,
    val emptyPicturePages: List<Int> = emptyList(),
    val tableLayouts: String = ""
)

data class DocumentCreateResult(
    val document: SavedDocument,
    val originalCopyError: String? = null
)


data class StorageBreakdown(
    val textBytes: Long,
    val originalsBytes: Long,
    val coversBytes: Long,
    val cacheBytes: Long = 0L,
    val databaseBytes: Long = 0L,
    val documentCount: Int,
    val voiceBytes: Long = 0L,
    val dictionaryBytes: Long = 0L,
    val noteMediaBytes: Long = 0L,
    val backupBytes: Long = 0L,
    val otherBytes: Long = 0L
) {
    val totalBytes: Long get() = textBytes + originalsBytes + coversBytes + cacheBytes + databaseBytes +
        voiceBytes + dictionaryBytes + noteMediaBytes + backupBytes + otherBytes
}

data class OriginalCleanupResult(val freedBytes: Long, val removedFiles: Int)

data class LibrarySearchHit(
    val document: SavedDocument,
    val sentenceIndex: Int,
    val snippet: String
)

data class BackupRestoreResult(
    val documentCount: Int,
    val annotationCount: Int,
    val queueCount: Int,
    val readingListCount: Int,
    val pronunciationRuleCount: Int,
    val restoredReaderSettings: Boolean,
    val restoredVoiceSettings: Boolean,
    val generalNoteCount: Int = 0,
    val trackerDayCount: Int = 0,
    val flashcardCount: Int = 0,
    val documentConflictCount: Int = 0
)

data class AiPromptTemplate(
    val id: String,
    val title: String,
    val instruction: String,
    val createdAt: Long = System.currentTimeMillis()
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("title", title)
        .put("instruction", instruction)
        .put("createdAt", createdAt)

    companion object {
        fun fromJson(obj: JSONObject): AiPromptTemplate? {
            val instruction = obj.optString("instruction").trim()
            if (instruction.isBlank()) return null
            return AiPromptTemplate(
                id = obj.optString("id").ifBlank { UUID.randomUUID().toString() },
                title = obj.optString("title", "Custom prompt").ifBlank { "Custom prompt" },
                instruction = instruction,
                createdAt = obj.optLong("createdAt", System.currentTimeMillis())
            )
        }
    }
}

data class AiPromptHistoryEntry(
    val id: String,
    val documentTitle: String,
    val promptType: String,
    val scope: String,
    val promptPreview: String,
    val createdAt: Long = System.currentTimeMillis()
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("documentTitle", documentTitle)
        .put("promptType", promptType)
        .put("scope", scope)
        .put("promptPreview", promptPreview)
        .put("createdAt", createdAt)

    companion object {
        fun fromJson(obj: JSONObject): AiPromptHistoryEntry? {
            val preview = obj.optString("promptPreview").trim()
            if (preview.isBlank()) return null
            return AiPromptHistoryEntry(
                id = obj.optString("id").ifBlank { UUID.randomUUID().toString() },
                documentTitle = obj.optString("documentTitle", "Untitled document"),
                promptType = obj.optString("promptType", "AI prompt"),
                scope = obj.optString("scope", "whole document"),
                promptPreview = preview,
                createdAt = obj.optLong("createdAt", System.currentTimeMillis())
            )
        }
    }
}

data class VeritasDocumentOutlineEntry(
    val title: String,
    val targetIndex: Int,
    val pageNumber: Int? = null,
    val level: Int = 0,
    val source: String = "Smart outline"
)

data class ReaderTrackerDay(
    val dateKey: String,
    val appOpenCount: Int = 0,
    val usageMillis: Long = 0L,
    val readDocumentIds: Set<String> = emptySet(),
    val readingMillis: Long = 0L
) {
    fun toJson(): JSONObject = JSONObject()
        .put("dateKey", dateKey)
        .put("appOpenCount", appOpenCount)
        .put("usageMillis", usageMillis)
        .put("readingMillis", readingMillis)
        .put("readDocumentIds", JSONArray().also { array -> readDocumentIds.sorted().forEach(array::put) })

    companion object {
        fun fromJson(obj: JSONObject): ReaderTrackerDay {
            val ids = mutableSetOf<String>()
            val array = obj.optJSONArray("readDocumentIds") ?: JSONArray()
            for (i in 0 until array.length()) {
                array.optString(i).trim().takeIf { it.isNotBlank() }?.let(ids::add)
            }
            return ReaderTrackerDay(
                dateKey = obj.optString("dateKey"),
                appOpenCount = obj.optInt("appOpenCount", 0).coerceAtLeast(0),
                usageMillis = obj.optLong("usageMillis", 0L).coerceAtLeast(0L),
                readDocumentIds = ids,
                readingMillis = obj.optLong("readingMillis", 0L).coerceAtLeast(0L)
            )
        }
    }
}

data class ReaderTrackerCompletion(
    val documentId: String,
    val title: String,
    val completedAt: Long
) {
    fun toJson(): JSONObject = JSONObject()
        .put("documentId", documentId)
        .put("title", title)
        .put("completedAt", completedAt)

    companion object {
        fun fromJson(obj: JSONObject): ReaderTrackerCompletion? {
            val documentId = obj.optString("documentId").trim()
            if (documentId.isBlank()) return null
            return ReaderTrackerCompletion(
                documentId = documentId,
                title = obj.optString("title", "Untitled reading").ifBlank { "Untitled reading" },
                completedAt = obj.optLong("completedAt", 0L)
            )
        }
    }
}

/** One week of Monday-first daily reading totals, for the swipeable weekly bar chart. */
data class WeekBars(
    val label: String,
    val values: List<Long>,
    val totalMillis: Long,
    val isCurrentWeek: Boolean
)

data class ReaderTrackerSnapshot(
    val currentStreak: Int = 0,
    val longestStreak: Int = 0,
    val weeklyUsageMillis: Long = 0L,
    val weeklyAverageMillis: Long = 0L,
    val documentsReadThisWeek: Int = 0,
    val documentsCompletedThisMonth: Int = 0,
    val weeklyUsageByDay: List<Long> = List(7) { 0L },
    val weeklyHistory: List<WeekBars> = emptyList(),
    val recentCompletions: List<ReaderTrackerCompletion> = emptyList(),
    val activeDateKeys: Set<String> = emptySet(),
    val openedDateKeys: Set<String> = emptySet(),
    val readingMillisByDate: Map<String, Long> = emptyMap(),
    val weeklyReadingMillis: Long = 0L,
    val sessions: List<ReadingSession> = emptyList(),
    val measuredReadingMillisByDate: Map<String, Long> = emptyMap(),
    val listeningMillisByDate: Map<String, Long> = emptyMap(),
    val legacyReadingMillisByDate: Map<String, Long> = emptyMap(),
    val completionDates: Map<String, Long> = emptyMap(),
    /** Reading and listening per day for the last 8 weeks, oldest first, unlike [weeklyHistory], which is time in the app. */
    val readingWeeks: List<WeekBars> = emptyList(),
    /** Missed days the reader restored; they count for streaks only, not for time or the calendar. */
    val restoredDateKeys: Set<String> = emptySet(),
    /** The days a restore would fill now, empty when nothing can be restored. */
    val restoreGap: List<String> = emptyList(),
    val restoresLeftThisMonth: Int = 0,
    val readingWordsPerMinute: Int? = null,
    /** Hour of the day (0-23) with the most reading and listening over the last 30 days. */
    val peakHour: Int? = null,
    val lastWeekReadingMillis: Long = 0L,
    val daysReadThisWeek: Int = 0,
    val goal: ReadingGoalProgress? = null
) {
    val canRestoreStreak: Boolean get() = restoreGap.isNotEmpty() && restoresLeftThisMonth > 0
    companion object {
        fun empty(): ReaderTrackerSnapshot = ReaderTrackerSnapshot()
    }
}

object ReaderTrackerMath {
    const val COMPLETION_THRESHOLD = 0.90f

    /*
     * Streak rules (owner, 15 December 2026). A streak counts days with reading or listening. One missed day in each
     * Monday-to-Sunday week is a free rest day, as long as reading resumes the next day; it keeps the run alive but
     * adds nothing to it. Restored days (see [restorableGap]) count as reading days here, and only here.
     */

    /**
     * The streak still alive today: it ends today once today has reading, otherwise it ends yesterday, so a run is
     * not shown as 0 before the day's first reading. Yesterday may be the week's rest day.
     */
    fun currentStreak(openDateKeys: Set<String>, todayKey: String): Int {
        val today = parse(todayKey) ?: return 0
        val days = parsed(openDateKeys)
        return walkBack(days, if (today in days) today else today.minusDays(1))
    }

    /** The run that ends exactly on [endingKey], which must be a reading day; 0 if it is not. */
    fun streakEndingOn(openDateKeys: Set<String>, endingKey: String): Int {
        val end = parse(endingKey) ?: return 0
        val days = parsed(openDateKeys)
        return if (end in days) walkBack(days, end) else 0
    }

    /** One pass from the first reading day to the last; walking back from every day took seconds with years of reading. */
    fun longestStreak(openDateKeys: Set<String>): Int = runs(openDateKeys).first

    /** The free rest days that kept a run alive. */
    fun restDays(openDateKeys: Set<String>): Set<String> = runs(openDateKeys).second

    private fun runs(openDateKeys: Set<String>): Pair<Int, Set<String>> {
        val days = parsed(openDateKeys)
        val rests = HashSet<String>()
        val first = days.minOrNull() ?: return 0 to rests
        val last = days.max()
        var longest = 0
        var run = 0
        val restedWeeks = HashSet<java.time.LocalDate>()
        var day = first
        while (!day.isAfter(last)) {
            when {
                day in days -> { run += 1; longest = maxOf(longest, run) }
                run > 0 && day.plusDays(1) in days && restedWeeks.add(weekOf(day)) -> rests += day.toString()
                else -> { run = 0; restedWeeks.clear() }
            }
            day = day.plusDays(1)
        }
        return longest to rests
    }

    /**
     * The missed days a restore would fill, or empty when there is nothing to restore: today is not read yet, the
     * rest day does not already keep the streak alive, the gap since the last reading day is 1 to 3 days, and the run
     * before it was at least 2 days.
     */
    fun restorableGap(openDateKeys: Set<String>, todayKey: String): List<String> {
        val today = parse(todayKey) ?: return emptyList()
        val days = parsed(openDateKeys)
        if (today in days) return emptyList()
        val lastRead = days.filter { it.isBefore(today) }.maxOrNull() ?: return emptyList()
        val missed = generateSequence(lastRead.plusDays(1)) { it.plusDays(1) }.takeWhile { it.isBefore(today) }.toList()
        if (missed.isEmpty() || missed.size > 3) return emptyList()
        if (currentStreak(openDateKeys, todayKey) > 0) return emptyList()
        if (walkBack(days, lastRead) < 2) return emptyList()
        return missed.map { it.toString() }
    }

    private fun walkBack(days: Set<java.time.LocalDate>, end: java.time.LocalDate): Int {
        var streak = 0
        var day = end
        val restedWeeks = HashSet<java.time.LocalDate>()
        while (true) {
            when {
                day in days -> streak += 1
                day.minusDays(1) in days && restedWeeks.add(weekOf(day)) -> Unit
                else -> return streak
            }
            day = day.minusDays(1)
        }
    }

    private fun weekOf(day: java.time.LocalDate) = day.minusDays((day.dayOfWeek.value - 1).toLong())
    private fun parse(key: String) = runCatching { java.time.LocalDate.parse(key) }.getOrNull()
    private fun parsed(keys: Set<String>): Set<java.time.LocalDate> = keys.mapNotNullTo(HashSet()) { parse(it) }

    /** A book is finished once its last sentence is reached, read or heard. */
    fun reachesEnd(index: Int, count: Int): Boolean = count > 0 && index >= count - 1

    /**
     * Whether [spentMillis] is enough to have read a book of [charCount] characters, at the fastest skim that counts as
     * reading ([ReadingPace], 900 words a minute).
     */
    fun readRatherThanSkipped(spentMillis: Long, charCount: Int): Boolean = spentMillis >= charCount / 5 / 900.0 * 60_000

    /** The date of a finish recorded after the fact, which nobody knows. */
    const val UNKNOWN_FINISH = 0L

    /**
     * The first version of [missingCompletions] (15 December 2026, morning) dated each finish by the book's last
     * change, which put old finishes in this month. Those are recognised by that exact time and made undated.
     */
    fun undateGuessedFinishes(completions: List<ReaderTrackerCompletion>, documents: List<SavedDocument>): List<ReaderTrackerCompletion> {
        val byId = documents.associateBy { it.id }
        return completions.map { c ->
            val book = byId[c.documentId]
            if (book != null && c.completedAt != UNKNOWN_FINISH && c.completedAt == book.updatedAt) c.copy(completedAt = UNKNOWN_FINISH) else c
        }
    }

    /**
     * Books read to the end that Insights does not count yet. Until 15 December 2026 only Listen reaching the end, or
     * marking a book by hand, recorded a finish. When that happened is unknown, so they are dated 0: they count as
     * finished, but not in any month, year or goal.
     */
    fun missingCompletions(documents: List<SavedDocument>, known: List<ReaderTrackerCompletion>): List<ReaderTrackerCompletion> {
        val counted = known.mapTo(HashSet()) { it.documentId }
        return documents.filter { reachesEnd(it.currentIndex, it.chunkCount) && it.id !in counted }
            .map { ReaderTrackerCompletion(it.id, it.title, UNKNOWN_FINISH) }
    }

    /** Reading plus listening for each day in [keys]. */
    fun dayTotals(keys: List<String>, reading: Map<String, Long>, listening: Map<String, Long>): List<Long> =
        keys.map { (reading[it] ?: 0L) + (listening[it] ?: 0L) }

    fun weeklyUsage(days: List<ReaderTrackerDay>, weekKeys: List<String>): Pair<Long, Long> {
        val byDate = days.associateBy { it.dateKey }
        val usage = weekKeys.map { key -> byDate[key]?.usageMillis ?: 0L }
        val total = usage.sum()
        return total to if (usage.isEmpty()) 0L else total / usage.size
    }

    fun monthCompletionCount(completions: List<ReaderTrackerCompletion>, monthPrefix: String, dateKeyFor: (Long) -> String): Int {
        return completions
            .filter { completion -> dateKeyFor(completion.completedAt).startsWith(monthPrefix) }
            .distinctBy { it.documentId }
            .size
    }

    fun dateKey(timestamp: Long): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(timestamp))

}

data class QuestProgress(
    val tourDone: Boolean,
    val importDone: Boolean,
    val speedDone: Boolean,
    val bookmarkDone: Boolean,
    val noteDone: Boolean = false
)

internal enum class FirstChapterMilestone { IMPORT, PACE, BOOKMARK, NOTE, TOUR }

data class PersistedResumePoint(
    val documentId: String,
    val chunkIndex: Int,
    val charOffset: Int,
    val wordCount: Int
)
