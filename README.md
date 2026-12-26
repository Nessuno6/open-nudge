# OpenNudge

A privacy-first, open-source **Now Nudge** keyboard for Android built directly on top of **[Simple Keyboard](https://github.com/rkkr/simple-keyboard)** (Apache-2.0 AOSP LatinIME) with a **Samsung One UI 9** companion app and live **Now Nudge** suggestion bar.

## Features

- **Production Open-Source Keyboard Base ([Simple Keyboard](https://github.com/rkkr/simple-keyboard))**:
  - Full AOSP LatinIME typing engine with 40+ languages, QWERTY/QWERTZ/AZERTY/Dvorak/Colemak layouts, key preview popups, long-press accents, optional number row, spacebar cursor trackpad, backspace word swipe-delete, themes, custom height, and haptics.
- **Live One UI 9 Now Nudge Bar Above the Keys**:
  - Surfaces instant zero-tool, prompt-injection-safe pills right above the keyboard: **Add to Calendar**, **Open Maps**, **Pick Photos**, **Autofill Email/Phone/Address**, **Contextual Quick Replies**, and one-tap **Ask Jarvis**.
- **Inline Keyboard Photo Picker (`commitContent` + System Intelligence)**:
  - Searches your on-device **System Intelligence** NPU semantic index (`ACCESS_INDEXED_FILES`) and local `MediaStore` photos, attaching images directly into WhatsApp, Telegram, Signal, or Messages without leaving the keyboard.
- **Strict On-Device Privacy**:
  - Tier 1 runs deterministic structured extraction (<5ms, 100% offline, zero tools).
  - Hard-blocks banking and password-manager apps from screen/notification context reading.
  - Optional Tier 2 Hybrid Private Server (Ollama / vLLM over WireGuard) with local PII redaction.
- **In-App GitHub Auto-Updates**:
  - Checks `Nessuno6/open-nudge` GitHub Releases daily via `WorkManager` (plus manual check & install in-app via `FileProvider`).

## Build

```powershell
.\gradlew.bat testDebugUnitTest assembleRelease
```

## License

This project is licensed under the **MIT License** — Copyright (c) 2026 IlDea (github.com/Nessuno6). See [LICENSE](LICENSE) for details.

### Third-Party Licenses
- **Simple Keyboard** (`github.com/rkkr/simple-keyboard`, AOSP LatinIME) — Apache License 2.0. See [THIRD_PARTY_SIMPLE_KEYBOARD_LICENSE.txt](THIRD_PARTY_SIMPLE_KEYBOARD_LICENSE.txt).
- **oneui-icons** (`github.com/thatjoshguy67/oneui-icons`) — MIT License.
- **Haze** (`dev.chrisbanes.haze`) — Apache License 2.0.
