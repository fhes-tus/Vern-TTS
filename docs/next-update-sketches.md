# Next update: approved sketches

Approved and built on 2026-12-22 (what was checked is in `progress.md`). Three parts: first-visit tips, what is left in landscape, and tablets.

## 1. First-visit tips

One small card, shown once per screen, the first time that screen is opened.

```
┌──────────────────────────────────────┐
│ 💡  Your library                      │
│ Press and hold a book to choose it.   │
│ Swipe sideways for the other tabs.    │
│                              Got it   │
└──────────────────────────────────────┘
```

**Rules**

- It sits at the bottom of the screen, above the player and tab bar. It never covers the whole page and never blocks a tap elsewhere.
- **Got it** closes it for good. So does using the thing it describes, or leaving the screen.
- One tip at a time, never while Vern is reading aloud, and none until the welcome tour is finished.
- It replaces today's three cards (reader, original document, PDF), which ask "Got it" or "Don't show again". One button is enough.

**Where and what**

| Screen | Title | Words | Shown when |
| --- | --- | --- | --- |
| Library | Your library | Press and hold a book to choose it. Swipe sideways for the other tabs. | First visit with at least one book |
| Reader | Reading | Pinch to change the text size. Tap a sentence twice to hear it from there. Press and hold to select. | First book opened |
| Original / PDF | The original pages | Tap once to hide the bars. Pinch to zoom. | First time in either |
| Page curl | Page curl | Pull a page by its edge and it bends like paper. | First page after choosing Page curl |
| Back-to-page pill | Lost your place? | This button takes you back to the page you were reading. It goes away once you settle on a new page. | First time the pill appears |
| Listen | Listening | Tap the cover to see the words. Tap a sentence twice to play from it. | First visit |
| Notes | Your notes | Press and hold a note to pin, colour or share it. | First visit with at least one note |
| Study | Study | Make flashcards from a book, then come back each day for the ones that are due. | First visit |
| Backup | Keep your books safe | A backup on this phone goes if you remove Vern. Save a copy somewhere else too. | First visit |

**Where "seen" is kept:** on the phone, in the existing store `vern_action_page_hints`, one yes/no per tip. It is not part of backups, so a new phone shows the tips again. Anyone who already pressed "Don't show again" on an old card will not see its replacement.

**Setting:** Settings → Help → **Show tips again**. It clears every "seen" mark and says "Tips are back on".

**Languages:** all nine, about 20 short strings each.

**Tests:** a tip shows once, Got it keeps it away after a restart, only one shows at a time, none while reading aloud, and Show tips again brings them back.

## 2. Landscape: what is left

Built already, so no approval needed: content is centred with a maximum width, and the large titles no longer take half the height. The rail was already there.

**Player and Add button.** Today the wide player covers the list and Add covers the sort row. They would share one line at the bottom:

```
┌───────────────────────────────────────────────┬────┐
│  Library                                      │ 🏠 │
│  [book] [book] [book] [book] [book]           │ 📚 │
│  [book] [book] [book] [book] [book]           │ 🎓 │
│     ( ▣ Title · 12 of 80   ⏮ ▶ ⏭ )   ( + Add )│ 📝 │
└───────────────────────────────────────────────┴────┘
```

**Book details.** The cover stays still on the left and the words scroll on the right:

```
┌─────────────────────────────────────────────────────┐
│ ←                                             share │
│ ┌──────────┐   PDF · 223 pages · 5 h 20 min         │
│ │          │   A Guide to the Good Life        ⤓    │
│ │  cover   │   By William B. Irvine            📖   │
│ │          │   One of the great fears many…    ♡    │
│ └──────────┘                                        │
└─────────────────────────────────────────────────────┘
```

## 3. Tablets

Used when the window is at least 840 dp wide and 480 dp tall, so a phone on its side is not a tablet. Between 600 and 840 dp (a tablet held upright) it gets the rail and the pushing menu, but one pane.

**Rail and menu.** The rail moves to the left, with ☰ at its top. Tapping ☰ widens the same column to a full menu, and the page slides right and narrows. Nothing is covered or dimmed. The choice is remembered.

```
closed                              open
┌───┬─────────────────────────┐     ┌────────────┬────────────────┐
│ ☰ │  Home                   │     │ ☰ Vern     │  Home          │
│🏠 │  ┌─────────┐ ┌────────┐ │     │ 🏠 Home    │  ┌───────────┐ │
│📚 │  │Continue │ │ Today  │ │ →   │ 📚 Library │  │ Continue  │ │
│🎓 │  └─────────┘ └────────┘ │     │ 🎓 Study   │  └───────────┘ │
│📝 │  [book][book][book]     │     │ 📝 Notes   │  [book][book]  │
│   │                         │     │ History …  │                │
└───┴─────────────────────────┘     └────────────┴────────────────┘
```

**Library and book details** (list on the left, chosen book on the right):

```
┌───┬──────────────────────┬──────────────────────┐
│ ☰ │ [book] [book] [book] │  ┌──────┐ A Guide to │
│🏠 │ [book] [BOOK] [book] │  │cover │ the Good   │
│📚 │ [book] [book] [book] │  └──────┘ Life       │
│   │                      │  Read   Listen   ♡   │
│   │                      │  One of the great…   │
└───┴──────────────────────┴──────────────────────┘
```

**Notes** (list on the left, the open note on the right, edited in place):

```
┌───┬─────────────────┬───────────────────────────┐
│ ☰ │ ● Shopping      │  Shopping                 │
│   │   Lecture 4     │  ☐ Milk                   │
│   │   Ideas         │  ☐ Bread                  │
└───┴─────────────────┴───────────────────────────┘
```

**Reader:** two pages side by side, like an open book, turned together. Only when the tablet is on its side, and there is a switch for one page in Tt.

**Listen:** cover and controls on the left, the words following along on the right.

**Everything else** (Settings, Study, Backup): one centred column.

**Order:** rail and menu, then Library, Notes, Listen, and the reader last. Two-page reading is the largest and riskiest piece, because highlights, search and the page curl all assume one page on screen.
