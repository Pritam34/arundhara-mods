<p align="center">
  <img src="assets/logo.png" width="108" alt="Arundhara Mods Logo" />
</p>

# Arundhara Mods

An adaptive Android root, app-hiding, kernel-modification, and bootloader integrity detector UI prototype built with **Golden Ratio (`φ = 1.618`)** proportions, **HyperOS × Material You** theming, **Clover Project-inspired dot-matrix device renders**, and working **iOS-style rubber-band overscroll physics**.

## Screenshots

| Phase 1 · Passed (Happy) | Phase 2 · Suspicious (SuSFS) | Phase 1 · Flagged (Angry) |
| :---: | :---: | :---: |
| ![Phase 1 Passed Happy](screenshots/06-phase1-passed-happy.png) | ![Phase 2 Deep Suspicious](screenshots/03-phase2-deep-susfs.png) | ![Phase 1 Flagged Angry](screenshots/07-phase1-flagged-angry.png) |

| Phase 1 · Dot-Matrix Auto-Reveal | Tablet Dual-Pane Layout | Material You Light Mode |
| :---: | :---: | :---: |
| ![Phase 1 Dot-Matrix](screenshots/02-phase1-dot-matrix.png) | ![Tablet Dual-Pane](screenshots/04-tablet-dual-pane.png) | ![Material You Light](screenshots/05-material-you-light.png) |

## Preview

Open [`index.html`](./index.html) directly in any browser — it is fully self-contained and works offline.

### Features
- **Sequential Phase-by-Phase Flow (`1 → 2 → 3`)**
  - **Phase 1 (Basic & App Hiders):** Local fast checks (`Magisk`, `KernelSU`, `APatch`, `HMA`/`HMA-OSS` cross-API consistency) with low false-positive handling for Developer Options and de-Googled devices.
  - **Phase 2 (Deep Native & Kernel):** Offered only after Phase 1 passes clean — direct ARM64 syscalls (`svc #0`), `isolatedProcess` `/proc/self/mountinfo`, `/proc/self/maps`, `LSPosed`/ART checks, `SuSFS` (`statx`/`uname`), and `vbmeta` boot hash.
  - **Phase 3 (Additional for Bootloader Exploit):** Opt-in server verification offered only after Phase 2 passes clean — random nonce, Hardware Key Attestation chain to Google Root CA, live CRL check (`TrickyStore`), `RootOfTrust` vs `ro.boot.*` (`lkpatcher`/`resetprop`), and MediaTek EL3 (`bl2_ext`/`fenrir`) firmware risk scoring.
- **Clover-Inspired Dot-Matrix Device Spec Card:** True area-proportional halftone `<canvas>` that plays a **one-time bottom-to-top wipe reveal** into original colors on load/scenario switch, then lets users tap to cycle back between dots and color. Also accepts any local photo via **Photo** and dynamically adapts card layout to the photo's real aspect ratio.
- **Adaptive Android Layouts:** Live **Phone**, **Tall (21:9)**, and **Tablet (Dual-Pane)** modes.
- **HyperOS Rose Default × Material You Settings:** HyperOS defaults to the bold condensed display typography and **BGMI Rose** palette (`#FF2E79` main face, `#FF5734` top edge, `#C41153` border depth, `#5A1822` / `#17060B` espresso-wine dark canvas — colors only, no background photo). Switch cleanly to **Hybrid** or **Material You** inside Settings with dynamic color seeds (`Rose`, `Electric Indigo`, `Cyber Emerald`, `Royal Violet`), Dark/Light toggle, and the **φ = 1.618** Golden Ratio grid overlay.
- **Minimalist Interactive Bear Duo:** Original cream-panda and cocoa-bear SVG mascots inspired by Bubu & Dudu peek calmly atop the Phase Hero Card — **happy + sparkles** when passed (luminous `#22FF7A` achievement green), **side-eye suspicious + `?`** on review warnings, and **angry V-brows + `💢`** on flagged devices — plus cursor-tracking eyes and tap-to-hop.
- **Real Scrolling + Rubber-Band Bounce:** Smooth wheel, touch, and drag overscroll bounce right inside HTML.

## Pushing to GitHub

- **Two-step (with `git` only):** Create an empty repo on GitHub first, then run:
  ```bash
  git commit -m "Initial commit: Arundhara Mods adaptive UI prototype"
  git remote add origin https://github.com/<your-username>/<repo-name>.git
  git push -u origin main
  ```
- **One-step (with GitHub CLI `gh`):**
  ```bash
  git commit -m "Initial commit: Arundhara Mods adaptive UI prototype"
  gh repo create arundhara-mods --public --source=. --push
  ```

## Status

Includes both the standalone interactive HTML prototype ([`index.html`](./index.html)) and the compiled native **Kotlin + Jetpack Compose + C++/NDK** Android project ([`android/`](./android)).

### Build the APK
```bash
cd android
gradle :app:assembleDebug
# Output: android/app/build/outputs/apk/debug/app-debug.apk
```
Targets Android 8.0–15 (`minSdk 26`, `targetSdk 35`) with `arm64-v8a` and `armeabi-v7a` native libraries (`libarundhara_native.so`), genuine `isolatedProcess` mount probing, and `AndroidKeyStore` Hardware Key Attestation + DER `RootOfTrust` parsing (optional HTTPS server endpoint configurable inside Settings for Google Root CA signature verification and live CRL revocation checks).

## Privacy Policy & Disclaimer

Read [`PRIVACY.md`](./PRIVACY.md) for full details on local-first data processing, HTTPS-only network calls (GitHub Releases, Google public attestation Root/CRL, `GetTechAPI`), and our **non-certification & no-liability disclaimer**. Arundhara Mods does **not** certify any device and is provided as-is for diagnostic and research purposes.

- **Telegram:** [@arundhara](https://t.me/arundhara)
- **Device Submissions:** [Open a GitHub Issue](https://github.com/Pritam34/arundhara-mods/issues)
