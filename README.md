<div align="center">

<img src="docs/vern-banner.png" width="100%" alt="Vern: read it, or let it read to you. The Vern logo filled with the covers of classic books" />

# Vern

### *Your intelligent, private reading workstation, neural audiobook studio, and active-recall study suite for Android.*

[![Source Version](https://img.shields.io/badge/Source-v3.2.0-orange.svg)](release/v3.2.0/RELEASE_NOTES.md)
[![Target Platform](https://img.shields.io/badge/Platform-Android%2016%20(API%2036)-3DDC84.svg?logo=android&logoColor=white)](https://developer.android.com/)
[![Minimum SDK](https://img.shields.io/badge/Min%20SDK-Android%209.0%20(API%2028)-blue.svg)](https://developer.android.com/)
[![Language](https://img.shields.io/badge/Kotlin-2.4.0-7F52FF.svg?logo=kotlin&logoColor=white)](https://kotlinlang.org/)
[![UI Toolkit](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4.svg?logo=jetpackcompose&logoColor=white)](https://developer.android.com/jetpack/compose)
[![Offline First](https://img.shields.io/badge/Offline--first-Core%20reading-success.svg)](#privacy--offline-first)

<br/>

<p align="center">
  <img width="30%" alt="Vern reading a page of Sherlock Holmes aloud, with the spoken sentence lit" src="docs/screenshots/vern-3.2-read-along.jpg" />
  <img width="30%" alt="The Listen page playing Sherlock Holmes" src="docs/screenshots/vern-3.2-listen.jpg" />
  <img width="30%" alt="A Word document shown as its original pages" src="docs/screenshots/vern-3.2-real-pages.jpg" />
</p>

</div>

---

## 🌟 Overview

**Vern** (root word *Vernehmen* — German: to hear/perceive, formerly *Veritas Reader*) transforms any document into an immersive, multi-sensory reading experience. Whether you are studying dense academic papers, reading digital books on your commute, or listening to long-form articles hands-free, Vern combines state-of-the-art on-device neural voice synthesis, active-recall study tools, dyslexia-friendly typography, and reading analytics into a single, cohesive workstation.

Designed with an **offline-first, privacy-respecting philosophy**, your library, reading history, highlights and voice notes are stored locally. Optional sharing, AI and translation send selected content to your chosen provider. No mandatory accounts or ads; see the [privacy policy](PRIVACY_POLICY.md) for online features and ML Kit diagnostics.

---

## 📸 App Preview

<p align="center">
  <img width="30%" alt="A deck of flash cards being swiped" src="docs/screenshots/vern-3.2-flash-cards.jpg" />
  <img width="30%" alt="Home with the current book, the daily goal and recent books" src="docs/screenshots/vern-3.2-home.jpg" />
  <img width="30%" alt="Reading Insights with a calendar of December" src="docs/screenshots/vern-3.2-insights.jpg" />
</p>

<p align="center">
  <img width="30%" alt="Classic books to add in the Library" src="docs/screenshots/vern-3.2-classics.jpg" />
  <img width="30%" alt="Theme packs and colour themes" src="docs/screenshots/vern-3.2-themes.jpg" />
  <img width="30%" alt="The reader settings sheet with papers, text size, font, speed and pitch" src="docs/screenshots/vern-3.2-page-settings.jpg" />
</p>

### 💻 On your PC

Vern for Windows 0.3.0 brings the same library, reader, voices and study tools to a wide window. [Download the installer](https://github.com/fhes-tus/Vern-TTS/releases/download/v3.2.0/Vern-PC-0.3.0-windows-setup.exe) (64-bit Windows).

<p align="center">
  <img width="98%" alt="Two pages of Sherlock Holmes on a PC, with the contents beside them" src="docs/screenshots/vern-pc-reader.jpg" />
</p>

<p align="center">
  <img width="48%" alt="The Listen page on a PC, with the words moving along" src="docs/screenshots/vern-pc-listen.jpg" />
  <img width="48%" alt="The Library on a PC, with a book open beside the shelf" src="docs/screenshots/vern-pc-library.jpg" />
  <img width="48%" alt="A flash card on a PC" src="docs/screenshots/vern-pc-cards.jpg" />
  <img width="48%" alt="Home on a PC" src="docs/screenshots/vern-pc-home.jpg" />
</p>

---

## What’s new in 3.2.0

- Reading insights rebuilt: a clearer Overview, your books with the time you gave each, and a history you can add to and correct.
- Layouts for tablets and for phones on their side, with two pages at once like an open book.
- A new welcome, a short tour of the app, and small tips that point at the buttons they explain.
- Smoother motion, with Liquid Glass that lights up and stretches under your finger.
- Text, Markdown, web page and subtitle files open again after a fault in 3.1.0.

The Android release is **3.2.0, build 58**. [Release notes](release/v3.2.0/RELEASE_NOTES.md) · [Releases](https://github.com/fhes-tus/Vern-TTS/releases) · [Website](https://fhes-tus.github.io/Vern-TTS/). Older versions are summarised in the [changelog](CHANGELOG.md).

## 🚀 Key Features

### 📖 1. Universal Multi-Format Reading
* **Broad Format Support**: Import and read **PDF**, **EPUB**, **DOCX**, **PPTX**, and plain text (**TXT**, **MD**, **LOG**, etc.), or scrape clean distraction-free articles directly from web URLs.
* **Dual Reading Engines**:
  * **Text Flow View**: Clean, continuous, customizable typographic view with sentence-by-sentence reading tracking and instant word lookups.
  * **Original Document View**: High-fidelity page renderer preserving original fonts, layouts, column structures, and embedded illustrations.
* **Optical Character Recognition (OCR)**: Take a photo or choose an image for on-device Google ML Kit text recognition. Optional automatic OCR also handles image-only pages in mixed PDFs; readable pages retain native text extraction.
* **Interactive Table of Contents**: Jump effortlessly between sections, parts, and chapters with the interactive TOC navigation drawer.
* **Dyslexia & Comfort Typography**: Includes *Atkinson Hyperlegible*, *Bitter*, *Outfit* and system typefaces, configurable reader size and spacing, independent Listen size, and PDF paper tones.

### 🎙️ 2. On-Device Neural Audiobook Player
* **Studio-Quality Neural Voices**: Experience lifelike, expressive offline narration powered by **Piper** and **Kokoro** via Sherpa-ONNX runtime—generating natural speech completely offline.
* **System TTS Fallback**: Full compatibility with Android's built-in text-to-speech engines and third-party voice providers.
* **Full Audio Playback Controls**: Real-time slider adjustments for speech rate (0.5x–2.5x), pitch tuning, and voice accents.
* **Uninterrupted Background Playback**: MediaSession-powered background audio with lock-screen notification controls, headset button mapping, and auto-pause on phone calls or headphone disconnection.
* **Smart Sleep Timer**: Set timed audio shutoff with automatic sentence-boundary detection so playback never abruptly cuts off mid-thought.
* **Audio Exporter**: Convert any document chapter or excerpt directly into a WAV or M4A audio file for offline listening on any device.

### 🧠 3. Active-Recall Study Suite & Flashcards
* **Tactile Spaced-Repetition Flashcards**: Automatically generate or manually build flashcard decks with tactile flip animations, rating intervals, and mastery tracking.
* **Rich Markdown Notes**: Create study notes directly anchored to document sentences. Attach photos, document snapshots, and recorded voice memos to your cards.
* **Study Guide PDF Exporter**: Choose a saved book in Study Hub and compile its highlights, notes and study material into a printable PDF study guide.
* **Extracted Sentence Editor**: Fix typographic quirks or customize sentences directly within the app without altering your source document.
* **Phonetic Pronunciation Rules**: Create custom pronunciation dictionaries (e.g., expanding medical acronyms or correcting foreign names) applied across both live TTS and exported audio.

### 🌐 4. In-App Digital Book Catalog
* **Direct Repository Access**: Browse, search, and download thousands of public-domain books directly from 5 major digital libraries:
  * *Project Gutenberg*
  * *Standard Ebooks*
  * *Open Library*
  * *ManyBooks*
  * *Ocean of PDF*
* **Automatic Download Interception**: Downloaded EPUBs, PDFs, and TXT files are automatically sandboxed and imported into your personal library with generated book covers and chapter outlines.

### 📊 5. Reading Insights & Habit Tracker
* **Daily Reading Streaks**: Stay motivated with continuous streak counters and milestones.
* **Annual Habit Heatmap**: Visual GitHub-style contribution heatmap tracking every reading session throughout the year.
* **Visual Analytics**: Interactive spring-animated charts showing reading speed (words per minute), format distribution, and rolling 8-week history.
* **Local Progress Backup**: Export, import, and transfer your full reading library, annotations, flashcard progress, and settings with zero cloud dependency.

### 📱 6. Android 16 Material You Widgets
* **Interactive Flashcards Widget**: Review due cards with interactive tap-to-flip and grading directly from your launcher screen.
* **Study Dashboard Widget**: Quick overview of daily review goals, active streaks, and deck mastery.
* **Mini Audio Player Widget**: Instant play/pause, track seeking, and sentence position counter right on your home screen.

---

## 🔒 Privacy & Offline-First

* **Local Reading**: Text extraction, OCR and downloaded neural voices run on-device. Optional AI and translation can use external providers.
* **No Mandatory Account**: Open the app and start reading immediately. No ads or developer-operated remote reading analytics. Google ML Kit can collect SDK diagnostics; see the privacy policy.
* **Sandboxed Security**: In-app web browsing enforces strict sandbox restrictions, ensuring untrusted web content cannot access local storage or device permissions.

---

## 📥 Installation

Get Vern from [Google Play](https://play.google.com/store/apps/details?id=com.veritas.reader), or use the published APKs from the official repository releases:

👉 **[Download Latest Vern Release](https://github.com/fhes-tus/Vern-TTS/releases/tag/v3.0.0)**

| Recommended For | Architecture |
| :--- | :--- |
| **99% of Modern Android Phones & Tablets** | `arm64-v8a` *(Recommended)* |
| **Universal Package (All Supported Devices)** | `arm64-v8a`, `armeabi-v7a` |
| **Legacy 32-bit Devices** | `armeabi-v7a` |

> **Requirements**: Android 9.0 (Pie / API 28) or higher. Optimized for Android 15 & Android 16.

---

## 🛠️ Architecture & Tech Stack

Vern is built adhering strictly to modern Android development standards and Unidirectional Data Flow (UDF) architecture:

* **UI Layer**: 100% declarative UI built with **Jetpack Compose**, **Material 3**, and Compose Spring Animations.
* **Architecture**: MVVM with `StateFlow` and immutable UI state representations.
* **Background Audio & Media**: **AndroidX Media3** with foreground service lifecycle management and battery optimization guardrails.
* **Home Screen Widgets**: **AndroidX Glance** for responsive, interactive Material You home screen widgets.
* **Neural Speech Synthesis**: C++/JNI bindings to **Sherpa-ONNX**, running quantized **Piper** and **Kokoro** models with low-latency streaming PCM buffers.
* **OCR & Vision**: **Google ML Kit** Latin Text Recognition and Language Identification.
* **Document Parsing**: Hybrid pipeline combining **PdfBox-Android**, Android native `PdfRenderer`, and lightweight XML/EPUB streaming parsers.
* **Data Reliability**: Atomic file writing and automatic JSON serialization backup (`__bak`) to ensure zero document loss during abrupt process death.

---

## 🤝 Contributing & Feedback

Suggestions, bug reports, and pull requests are welcome! Feel free to open an issue on the [Issues page](https://github.com/fhes-tus/Vern-TTS/issues).

---

<div align="center">
  <sub>Crafted with passion for readers, students, and lifelong learners.</sub>
</div>


## Development

See [APK/Play signing compatibility](docs/UPDATE_COMPATIBILITY.md) and [verification progress](progress.md).

### Vern PC

Vern PC is in [desktop/](desktop/README.md): Tauri 2, Rust, SQLite and React. [How it is put together](docs/vern-pc.md) and [what was checked](progress.md). The older `veritas-pc/` Kotlin experiment is kept as a reference. Android setup and builds are unchanged.

