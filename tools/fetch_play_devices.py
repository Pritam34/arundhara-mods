#!/usr/bin/env python3
"""Query Google's official Play Certified Devices CSV for names/brands/codenames.

No scraping — uses Google's public supported_devices.csv feed directly.
Usage:
    python3 tools/fetch_play_devices.py --query "Redmi K50i"
    python3 tools/fetch_play_devices.py --codename xagain
"""
import argparse
import csv
import io
import json
import urllib.request

CSV_URL = "https://storage.googleapis.com/play_public/supported_devices.csv"


def fetch_rows():
    req = urllib.request.Request(CSV_URL, headers={"User-Agent": "ArundharaMods-Catalog/1.0"})
    with urllib.request.urlopen(req, timeout=20) as resp:
        raw = resp.read()
    # Google's CSV is UTF-16LE encoded
    text = raw.decode("utf-16", errors="ignore")
    return list(csv.DictReader(io.StringIO(text)))


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--query", default="", help="Substring match on brand/marketing name/model")
    ap.add_argument("--codename", default="", help="Exact match on Device codename")
    ap.add_argument("--limit", type=int, default=15)
    args = ap.parse_args()

    q = args.query.strip().lower()
    cn = args.codename.strip().lower()
    rows = fetch_rows()
    out = {}

    for r in rows:
        brand = (r.get("Retail Branding") or "").strip()
        name = (r.get("Marketing Name") or "").strip()
        device = (r.get("Device") or "").strip()
        model = (r.get("Model") or "").strip()
        if not device:
            continue
        if cn and device.lower() != cn:
            continue
        if q and q not in f"{brand} {name} {model} {device}".lower():
            continue
        if device not in out:
            out[device] = {
                "brand": brand,
                "name": name or model,
                "model": model,
                "image": f"device-images/{device}.png",
            }
        if len(out) >= args.limit:
            break

    print(json.dumps(out, indent=2, ensure_ascii=False))


if __name__ == "__main__":
    main()
