# Vern Telegram community kit

The channel is `@myreader_veritas`; the bot is `@VernTTS_bot`.

## Current release

[Vern 3.1.0 release notes](release/v3.1.0/RELEASE_NOTES.md). [Shared content](scripts/telegram_content.json) supplies both bot implementations, profile text, the channel bio and channel announcements.

## Channel bio

```text
Vern for Android — read, listen and study. Updates, reading ideas and help.
Get Vern: https://play.google.com/store/apps/details?id=com.veritas.reader
Bot: @VernTTS_bot
Website: https://fhes-tus.github.io/Vern-TTS/
```

## Pinned welcome message

```text
Welcome to the Vern community.

Read supported books and documents, listen with on-device or supported Android voices, and keep your notes and study materials together.

Get Vern:
https://play.google.com/store/apps/details?id=com.veritas.reader

Published APKs and release notes:
https://github.com/fhes-tus/Vern-TTS/releases

Website:
https://fhes-tus.github.io/Vern-TTS/

For installation and current changes, ask @VernTTS_bot with /download or /changelog. Version 2.8.0 / build 47 adds on-device translation, 4 new languages (de, ko, pt, ru), pronunciation guide, and desktop companion.

Your reading data stays on the device by default. Optional AI, translation, sharing and online catalog features use their relevant services; the privacy policy explains these and ML Kit diagnostics.

Share reading recommendations and feedback. For a bug report, include your Android version, document format, the steps that caused it and a screenshot if useful. Keep conversations respectful.
```

## Publication

The existing GitHub release workflow can announce a published release. Do not dispatch it merely to preview this draft. Bot deployment and authenticated webhook configuration are described in [cloudflare_worker/README.md](cloudflare_worker/README.md); running the polling bot changes webhook ownership, so it is not a copy-preview command.
