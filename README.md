# OpenNudge

**OpenNudge** is an open-source, privacy-first Android keyboard combining **[HeliBoard v4.2](https://github.com/Helium314/HeliBoard)** (GPL-3.0 AOSP LatinIME + native C++ dictionary engine) with a **One UI 9 Now Nudge** suggestion strip powered by a custom-trained, 100% offline **OpenNudge Nano-Net v1** neural model.

## Highlights
- **Built on HeliBoard v4.2 (`:heliboard`)**: Full open-source typing engine with 80+ languages, native C++ dictionary/autocorrect (`libjni_latinime.so`), glide typing, clipboard history, emoji search, customizable toolbars, floating/split/one-handed layouts, themes, and haptics.
- **Custom-Trained On-Device AI (`OpenNudge Nano-Net v1`)**:
  - Compact bilingual (English + Italian) 2-layer sparse-feature-hashed neural network (`398,458` parameters, **390 KB** INT8 quantized binary in `app/src/main/assets/opennudge_nanonet_v1.bin`).
  - Runs in **< 1 ms** directly on Android CPU with zero external ML runtime dependencies and zero network access.
  - Trained with `ml/train_nudge_model.py` (reproducible trainer + ONNX export `ml/opennudge_nanonet_v1.onnx`) to detect Calendar, Maps, Photo Requests, Autofill Snippets, and Contextual Quick Replies while suppressing OTPs, banking alerts, and prompt injections.
- **Simple, Divided Monochrome One UI 9 Companion App**:
  - Clean divided menu (`Keyboard & HeliBoard`, `On-device AI model`, `Context & privacy`, `Autofill snippets`, `Test & activity`, `App updates`) with monochrome One UI icons and zero colorful icon badges.
  - Adaptive push/pop navigation on phones (`<600dp`) and Samsung Settings list-detail split pane on tablets/foldables/DeX (`>=600dp`), full dark mode, and API 37 resizability.
- **Ecosystem Integration**:
  - Inline photo picker (`commitContent`) querying **System Intelligence** semantic on-device photo search first with local `MediaStore` fallback.
  - One-tap **Jarvis** draft handoff (`com.nessuno6.jarvis`) when installed.
  - Built-in daily **GitHub Releases** auto-updater (`Nessuno6/open-nudge`).

## Retraining the On-Device Model
```bash
python ml/train_nudge_model.py
```
Outputs `app/src/main/assets/opennudge_nanonet_v1.bin`, `ml/opennudge_nanonet_v1.onnx`, and `ml/model_metrics.json`.

## License
- Original OpenNudge code, One UI 9 companion app, neural runtime, and ML training pipeline: **MIT License** — Copyright (c) 2026 IlDea (`github.com/Nessuno6`). See [LICENSE](LICENSE).
- Integrated **HeliBoard v4.2** keyboard engine (`:heliboard`): **GNU General Public License v3.0** (and AOSP **Apache-2.0**). Because the distributed APK incorporates HeliBoard, binary distributions of OpenNudge are governed by **GPL-3.0**. See [THIRD_PARTY_HELIBOARD_GPL3_LICENSE.txt](THIRD_PARTY_HELIBOARD_GPL3_LICENSE.txt) and [THIRD_PARTY_APACHE2_LICENSE.txt](THIRD_PARTY_APACHE2_LICENSE.txt).
- **One UI Icons** (`oui_*.xml`): **MIT License** (`github.com/thatjoshguy67/oneui-icons`). See [THIRD_PARTY_ONEUI_ICONS_LICENSE.txt](THIRD_PARTY_ONEUI_ICONS_LICENSE.txt).
