# Vern 3.1.0

Changes since 3.0.1 (Android).

## Design
- The whole app is built from one set of cards, buttons and sheets, so each theme pack (Neumorphic, Liquid Glass, Material You, One UI) restyles every screen at once. Neumorphic, the default, is redrawn as soft, pressed clay.
- Liquid Glass sheets and bars, with tinted glass top bars that follow the page colour so titles stay readable on any page tone.
- New icons, filled cards in place of outlines, One UI and Material You navigation bars in theme colours.
- In landscape the navigation and the reader, original and PDF docks move to the right edge.

## Reading
- New reader dock (Play, Read | Listen, Original, Tt) with orientation in the top bar.
- Page curl that follows the finger: the page lifts from the corner or edge you take it by, bends with the angle you pull, and shows its back with the print through it. It also turns PDF and original pages.
- Aged paper as a real paper surface, by day and by night. Page tones are picked from a row of swatches in the Tt sheet.
- Justified text, separate reading and listening fonts, downloadable fonts, heading hierarchy and paragraph spacing.
- A "Back to page N" pill appears when you leave your place or the page being read aloud; one tap returns.
- Pinch to resize text works with the page curl on.

## Books and originals
- Books added from the phone's own storage are read where they are instead of being copied. Files from messaging apps' folders are still copied so they cannot vanish. If a book's file is moved, Vern asks you to find it.
- PDFs highlight the whole sentence being read, line by line, across line breaks, hyphens and page ends.
- Long EPUB chapters open at once instead of freezing the app.
- PDFs and originals use the reader's bars, page effects, scrolling, bookmarks and book notes. Text, Markdown, web page and subtitle files open as originals.
- Classics download as Gutenberg's illustrated EPUB, with chapters and pictures; plain text remains the fallback.
- EPUB chapters no longer repeat their headings.

## Library and notes
- Hold a book to select it, or hold and move it to rearrange the library; it lifts, follows the finger and settles into place.
- Selection in Notes, the Library and the file browser shows All, the count and Cancel, with a floating action bar.
- Notes: a Trash view with bulk restore, bulk delete and Empty trash.
- Shared full-screen book details for the library and the catalog.

## Voices and listening
- Kitten is the most natural voice and is listed first; the Neural filter shows Vern's own voices whatever language is selected.
- Choosing a Vern engine also chooses one of its installed voices, which fixes "Voice not installed" when switching engines while reading.
- Kitten and Vern Lite split long sentences where a reader would breathe and pause between the parts.
- A sentence that runs over a page edge is voiced as one sentence: Kitten and Vern Lite no longer drop their tone and pause as if at a full stop where the page turns.
- New Listen page looks: seek bar styles, play button shapes and cover-colour backgrounds.
- Vern Studio was removed: on mid-range phones it took three to four times as long as the speech it produced. Readers who used it move to Kitten, and its download is deleted.

## Study and dictionary
- A Study hub with a page for each book, Study with AI, pasted cards and quizzes, and a study guide PDF.
- Translate a passage or a whole book, on the phone, with Google Translate or with your AI provider.
- The dictionary shows a word card with sound and save, meanings grouped by kind, examples and synonyms, and Search Google when no meaning is found.
- AI provider and key setup is a full-screen sheet with key paste, a link to get a key and a key test.

## Backup and storage
- Back up now offers a quick backup on the phone or a full backup with original files and pictures.
- Manage backups lists the backups kept on the phone and deletes one or all.
- A storage page shows what Vern uses and what can be cleaned.

## Insights
- Reading insights by week, month or year, with records, hours, goals, and a monthly or yearly review card you can share.
- One rest day a week keeps a streak, and a broken streak can be restored twice a month.

## Performance and reliability
- Faster start-up, a baseline profile, the library kept loaded between tabs, and sessions stored in the database.
- Card shadows are drawn once instead of on every frame; the page curl bends a picture of the page instead of redrawing it.
- Network requests prefer IPv4 with secure DNS fallback.
- Background downloads and imports stop cleanly at Android's time limit instead of closing the app.
- Fixed a crash when selecting notes in Liquid Glass.
- Vern speaks every language it offers, with translated interface text in nine languages.
