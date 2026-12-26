# OpenNudge

**OpenNudge** is an open-source, **local-first** Android keyboard combining **[HeliBoard v4.2](https://github.com/Helium314/HeliBoard)** (GPL-3.0 AOSP LatinIME + native C++ dictionary) with everything **Pixel Magic Cue**, **Samsung Now Nudge**, and **Proactive Assistance** do — powered by a custom-trained offline **OpenNudge Nano-Net v2** neural model and local Android providers, escalating to an optional API key **only when strictly necessary**.

## Local-First Capabilities (Tier 1 — Zero Network, <2 ms)
- **Live Calendar Free/Busy Conflict Checks**: Detects availability questions (*"Are you free Thursday at 18:00?"*, *"Sei libero domani alle 20?"*), queries Android `CalendarContract` locally, and suggests either `Free at 18:00` or `Busy: Dentist` with an instant reply.
- **Instant Contacts Lookup**: Recognizes questions about someone else's contact (*"Giulia's number?"*, *"Hai la mail di Luca?"*) and queries local `ContactsContract` for 1-tap insertion.
- **Travel, Flight, Hotel & Booking Recall**: Remembers flight/booking/tracking codes from incoming notifications strictly in **RAM** (24h TTL, zero disk writes), searches **System Intelligence**'s local semantic index (emails, PDFs, notes, receipts), and checks upcoming 30-day Calendar reservations.
- **Inline Photo / Screenshot / Receipt Picker**: Queries **System Intelligence** semantic NPU photo search + local `MediaStore` and attaches images directly via `commitContent`.
- **Proactive Timers, Bill Splits, Math & Currency**: Starts local timers (`AlarmClock.ACTION_SET_TIMER`) from *"remind me in 15 minutes"* and solves bill splits (*"96 divided by 4"* → `= 24.00 each`) and currency estimates offline.
- **Local-Only Autofill Vault**: Email, phone, address, and optional IBAN suggested only when asked; never leaves the device.
- **Trained On-Device AI (`OpenNudge Nano-Net v2`)**: 16-class bilingual (EN + IT) INT8 neural network (`466,104` params, **456.5 KB** in `app/src/main/assets/opennudge_nanonet_v2.bin`, trained via `ml/train_nudge_model.py`, ONNX exported to `ml/opennudge_nanonet_v2.onnx`) with built-in OTP, banking, and prompt-injection suppression.

## Optional Strictly-Necessary Fallbacks
- **Tier 2 (Better Ecosystem Services · Intelligence Sync Plugin)**: Automatically offloads ambiguous cues end-to-end encrypted (`intel_run_llm`) to your paired charging Galaxy Tab / Windows PC GPU or local System Intelligence LLM (Gemini Nano / Qwen) — zero manual IP/LAN setup.
- **Tier 3 (Google Gemini API Key)**: Off by default. Key encrypted at rest with **Android Keystore AES-256-GCM**; calls the Gemini Interactions API v1 (`gemini-helium` / `gemini-3.5-flash-lite`) with `store=false` (zero retention), local PII redaction, and a strict daily cap — **never called** when local engines or Intelligence Sync resolve the message or detect noise/OTP/injections.

## Built on HeliBoard v4.2 + Monochrome One UI 9
- Full **HeliBoard v4.2** (`:heliboard`): 80+ languages, native C++ dictionary (`libjni_latinime.so`), glide typing, clipboard history, emoji search, floating/split/one-handed modes, customizable toolbar, and themes.
- Simple, divided 6-section monochrome **One UI 9** companion app (zero colorful icon badges, compact push/pop + `>=600dp` Samsung Settings split pane) + daily **GitHub Releases** auto-updater.

## License
- Original OpenNudge code, One UI 9 app, neural runtime, and ML trainer: **MIT License** — Copyright (c) 2026 IlDea (`github.com/Nessuno6`). See [LICENSE](LICENSE).
- Integrated **HeliBoard v4.2** (`:heliboard`): **GNU General Public License v3.0** + AOSP **Apache-2.0**. Binary distributions incorporating HeliBoard are governed by **GPL-3.0**. See [THIRD_PARTY_HELIBOARD_GPL3_LICENSE.txt](THIRD_PARTY_HELIBOARD_GPL3_LICENSE.txt) and [THIRD_PARTY_APACHE2_LICENSE.txt](THIRD_PARTY_APACHE2_LICENSE.txt).
- **One UI Icons** (`oui_*.xml`): **MIT License** ([THIRD_PARTY_ONEUI_ICONS_LICENSE.txt](THIRD_PARTY_ONEUI_ICONS_LICENSE.txt)).
