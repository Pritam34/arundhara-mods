# Device Images (`device-images/`)

Drop clean phone renders named `<codename>.png` (matching `Build.DEVICE`, e.g. `onyx.png`, `xagain.png`, `rodin.png`) into this folder and optionally add its physical dimensions to [`../devices.json`](../devices.json).

**Arundhara Mods** fetches only the matching image for the running device directly from GitHub (`raw.githubusercontent.com/<owner>/<repo>/main/device-images/<codename>.png`), caches it locally, adapts the card strictly to the image's real aspect ratio, and runs the Clover-inspired dot-matrix → color wipe reveal — **with zero APK rebuild required**.

### Licensing Guidelines
Only commit images you own or have permission to redistribute:
- Official OEM press-room renders
- Creative Commons photos (e.g. Wikimedia Commons, properly attributed)
- Custom original vector/dot-matrix renders

Do **not** commit scraped images from third-party sites that prohibit redistribution or hotlinking.

### Adding Phone Metadata
Use the official Google Play Certified Devices CSV helper:
```bash
python3 ../tools/fetch_play_devices.py --query "Redmi K50i"
```
