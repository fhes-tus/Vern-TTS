# Problem Framing — Vern Android: the Import → Listen → Study loop

7 December 2026 · Android 3.0.1 source · Idea path: connect what already exists

## Problem Statement

Students who study their own course material, many of whom also listen to it while commuting, lose momentum at two moments. They import a lecture PDF and are not shown whether to read, listen or study it. Later, a listening session ends without becoming study material. Vern already has the parts: neural listening, notes, flashcards, AI study tools, a recap dialog and reading personas. They do not feed one another, so time spent listening does not count toward exam preparation, and a new document has no obvious first step. Connecting these parts into one loop should give students a clear first step after import and make listening count as study. For Vern, success means people returning across days, more imported documents reaching Listen, Study or Notes, and stronger word of mouth. Vern has no developer analytics, so the way to measure this is still undecided.

---

| Field | Description |
|-------|-------------|
| **WHO** | **Primary:** students studying their own course documents (lecture PDFs, slides, papers) who read, listen, then revise with notes and flashcards. **Overlapping:** listeners and commuters who convert documents to audio and listen hands-free. This group comes first because the two segments are often the same person. A student listens on the bus and revises at a desk, and Vern serves both halves without linking them. |
| **WHAT Problem** | Features work as separate destinations rather than one study path. Users trust their data, so the issue is fragmentation, not reliability. Observed in source: (1) AI Hub refuses with "Open a reading first" when no document is open, even if the library has books. The Study Hub picker already supports choosing a book ([feature gate](../app/src/main/java/com/veritas/reader/VeritasFeatureRegistry.kt), [Study Hub picker](../app/src/main/java/com/veritas/reader/ui/screens/StudyHubOverview.kt)). (2) AI Hub, Study Hub and the reader each choose study sources differently ([20 Nov review, product improvement 1](verification/2026-11-20-vern-android-review/REPORT.md)). (3) When playback or a queue item ends, no recap, cards or "what you covered" step appears. A `SmartResumeCatchUpDialog` exists but is never called ([dialog](../app/src/main/java/com/veritas/reader/ui/screens/SmartResumeCatchUpDialog.kt)). (4) Onboarding records a persona ("Deep Study", "Audio First") that nothing reads after onboarding ([personas](../app/src/main/java/com/veritas/reader/ui/OnboardingState.kt)). The first-run quests (import, pace, bookmark, note) never show listening turning into study ([quests](../app/src/main/java/com/veritas/reader/ui/screens/OnboardingQuestChecklistUi.kt)). **Current workaround:** users manually open the book, open Study or AI tools, pick a scope, and generate cards, or simply don't. |
| **WHEN** | **Trigger 1, first import:** a lecture PDF arrives (Open with, share or file picker) and the import finishes. The user lands without guidance on whether to read, listen or study. **Trigger 2, after listening:** a commute listen ends (playback stops, queue item completes, or the app returns from background). Nothing captures what was covered or offers to review it. |
| **WHAT Job** | "Turn my own course material into exam readiness, using desk time and travel time alike, without managing separate tools." |
| **WHAT benefits for the customer** | A clear next step right after import, with value in the first session. Listening counts as study: a finished listen becomes a short recap and a few cards from that passage, so commute time moves exam prep forward. The user sees both as one loop. |
| **WHAT benefits for the company** | Directional goals: (1) **retention**, more users return on more days (reading-day streaks); (2) **feature adoption**, more imported documents go on to use Listen, Study or Notes; (3) **reputation**, better reviews, Telegram community word of mouth, and a clearer story for the website and Play Store. Secondary effect: one shared source picker in place of three can reduce duplicated flows. > ⚠️ TBD: no measurable metric yet. Vern's [privacy policy](../PRIVACY_POLICY.md) rules out developer-operated analytics. Candidate proxies to settle in the SRD: Play Console or GitHub release download and retention figures, Telegram polls, an opt-in on-device summary the user chooses to share. |

---

## Notes for the next stage (SRD)

- **Project type:** cross-page flow (Import → Listen → Study) with two overlapping segments. The SRD and PRD should include a User Flow and a User Segments section.
- **Direction agreed:** connect existing features; this is neither a new flagship feature nor a removal pass.
- **Building blocks already in source:** the Study Hub book picker, the unused `SmartResumeCatchUpDialog`, onboarding personas, the onboarding quest checklist, AI study tools (cards and quizzes), the end-of-document branch in `PlaybackService` and `advanceQueue` in `DocumentRepositoryListsAndQueue.kt` (natural hook points for a post-listen step; queue mutations now hold `LIBRARY_WRITE_LOCK`), and the reading-day streak model.
- **Related audit findings the loop depends on:**
  - AI payload and scope binding (18 Nov A03–A05)
  - AI results saved as new notes with persisted card IDs
  - the streak reminder measuring a different quantity (20 Nov #1)
  - the widget not showing completion (20 Nov #8)
- **Open questions:**
  - Should the post-listen step use on-device generation, AI providers, or both? Commuters may be offline.
  - What does "covered" mean for a listen: chunks spoken, time, or pages?
  - Which proxy metric does the maker trust?
