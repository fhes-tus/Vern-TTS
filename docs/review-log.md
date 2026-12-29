# Requirements review log

## 2026-12-07 · Problem Framing — Import → Listen → Study loop

Document: [problem-framing-listen-study-loop.md](problem-framing-listen-study-loop.md)

### Multi-role review

- **Product:** The problem, segments and two triggers are clear, and scope is set to connecting existing features. Gap: company benefit has no measurable metric because Vern runs no developer analytics. The SRD must choose a proxy.
- **Design:** The triggers say when the loop starts but not what the user sees. Still open: the post-listen surface (dialog, sheet, notification), the empty state when a listen was too short to recap, offline behavior without an AI provider, and how a persona changes the first step after import.
- **Engineering:** Hook points exist (PlaybackService end-of-document, `advanceQueue`, unused `SmartResumeCatchUpDialog`, persona state). Undefined: what "covered" means for a listen, whether cards come from on-device heuristics or a provider, and how generated cards persist under the AI save rules from the 18 Nov audit (A03–A05).

### Retrospective

- **Thinnest section:** company benefit. Asking early which signals the maker actually watches (GitHub downloads, Telegram members, Play reviews) would have filled it.
- **Earlier questions that would have helped:** how many real users the maker hears from and through which channel, and whether the post-listen step must work fully offline.
- **Source check corrected one stale claim:** the 20 Nov Listen queue race is already fixed (queue operations now hold `LIBRARY_WRITE_LOCK`), so it was dropped from the dependency list.
