# Privacy Policy & Disclaimer — Arundhara Mods

**Effective Date:** December 26, 2026  
**Project:** Arundhara Mods (`com.arundharamods.detector`)  
**Maintainer:** ArundharaMods ([@Pritam34](https://github.com/Pritam34) · Telegram [@arundhara](https://t.me/arundhara))

---

## 1. Privacy Policy

Arundhara Mods is designed to be **local-first** with no analytics SDKs, no advertising trackers, and no developer-operated telemetry servers.

### Data Processed On-Device
- **Installed app metadata (`QUERY_ALL_PACKAGES`)**: inspected locally on your phone solely to check for root managers, app-list hiders (e.g., HMA-OSS), custom ROM overlays, and PackageManager API consistency.
- **System, kernel, mount & memory signals**: read locally via Android APIs and native C++/NDK (`libarundhara_native.so`) for integrity diagnostics.
- **KeyStore attestation certificates**: generated locally with a fresh random nonce to verify X.509 signatures, Google Root SPKI pinning, `RootOfTrust` / `vbmeta` consistency, and certificate tags.
- **Rolling 30-entry diagnostic logs**: saved **only inside the app's private local storage** (`filesDir`, FIFO cap of 30 entries — log `#31` automatically deletes `#1`). Logs never leave your device unless **you** explicitly tap **Save Logs (.txt)**, **Share Logs**, configure a custom HTTPS Log Server URL, or enable **Auto-POST**.

### Network Requests Made by the App
All connections are strictly **HTTPS-only** (`usesCleartextTraffic="false"`):
1. **GitHub Releases API** (`api.github.com`) — checks for new releases and downloads an updated APK only when you tap **Download & Install**.
2. **Device Catalog** (`raw.githubusercontent.com` & `gettechapi.github.io/TechAPI`) — fetches optional device metadata (friendly SoC name, dimensions, camera count) and device image assets, cached locally.
3. **Google Public Attestation Endpoints** (`android.googleapis.com/attestation/root` and `/attestation/status`) — refreshes trusted Google Hardware Attestation Root CAs and checks certificate serials against Google's public revocation list (cached locally; treated neutrally as `INFO` if offline).
4. **Optional User-Configured HTTPS Backends** — only contacted if **you** manually enter your own **Attestation Server URL** or **Log Server URL** in Settings.

---

## 2. Disclaimer & Non-Certification Notice

- **No Device Certification:** Arundhara Mods **does NOT certify, endorse, attest to, or guarantee** the security, authenticity, or integrity of any smartphone, ROM, kernel, or bootloader. A **`99 / 100 · PASSED`** result does **not** mean a device is officially certified or impossible to modify — the score caps at `99` intentionally because no client-side software check can mathematically prove 100% absence of kernel-level or private-keybox modifications.
- **Informational & Research Use Only:** This application is provided **"AS IS"**, without warranty of any kind, express or implied, for educational, diagnostic, and security research purposes.
- **No Liability:** The developer (**ArundharaMods / @Pritam34 / @arundhara**) is **not responsible or liable** for any false positives, false negatives, account restrictions, game bans, payment/banking rejections, data loss, or device issues resulting from the use of, inability to use, or reliance upon this application or its reports.
- **Open Submissions:** Device submissions opened via GitHub Issues are public and reviewed manually; do not include sensitive personal information, serial numbers, IMEIs, or private keyboxes in public issues or shared diagnostic logs.

---

## 3. Contact

For questions, bug reports, or privacy concerns:
- **GitHub Issues:** [github.com/Pritam34/arundhara-mods/issues](https://github.com/Pritam34/arundhara-mods/issues)
- **Telegram:** [@arundhara](https://t.me/arundhara)
