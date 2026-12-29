# Parts to check by hand

Dependabot (`.github/dependabot.yml`) watches the Gradle and npm libraries once a month. It cannot see the parts below.
Look at each before a release and change the date.

| Part | Where to look | Ours | Last looked at |
|---|---|---|---|
| Sherpa-ONNX, which runs Vern's voices | https://github.com/k2-fsa/sherpa-onnx/releases | 1.13.8 (newest) | 24 December 2026 |
| Voice files, listed with size and SHA-256 in `VoiceArchiveCatalog` | https://github.com/k2-fsa/sherpa-onnx/releases/tag/tts-models | 14 archives | Not looked at for this list |
| Offline dictionary, `EnglishDictionaryPack.CURRENT` | https://github.com/globalwordnet/english-wordnet/releases | 2026 (newest) | 24 December 2026 |
| Reading fonts (Literata, Bitter, Outfit, Atkinson Hyperlegible, JetBrains Mono) | https://fonts.google.com | No version recorded | Not looked at for this list |
| Page fonts of Original View (Arimo, Carlito, Caladea, Tinos), copied by `tools/original-view/build.mjs` | https://fonts.google.com | No version recorded | Not looked at for this list |
| PDFBox-Android, which reads every PDF | https://github.com/TomRoush/PdfBox-Android/releases | 2.0.27.0 (newest, January 2023) | 24 December 2026 |

PDFBox-Android has had no release for almost four years. Look for faults reported there, not only for a new version.

A new dictionary edition needs its address, size and SHA-256 in `EnglishDictionaryPack`, today's `CURRENT` becomes `PREVIOUS`,
and `WordNetJson` must still read its files.
