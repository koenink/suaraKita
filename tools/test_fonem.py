#!/usr/bin/env python3
"""CI check: APK data layout, and every Indonesian phoneme exists in Omar/Nina maps."""
import argparse, io, json, re, subprocess, sys, unicodedata, zipfile

SENTENCES = [
    "halo selamat pagi", "apa kabar", "saya sedang membeli kelapa dan jeruk",
    "kue dan tempe enak di sore hari", "nyanyian burung di pegunungan",
    "harga sepuluh ribu rupiah", "khusus syarat zaman foto video",
    "download file online", "quiz xenon jum'at",
]
REQUIRED = ["phondata", "phonindex", "phontab", "intonations", "id_dict"]

p = argparse.ArgumentParser()
p.add_argument("--apk", required=True)
p.add_argument("--espeak", required=True)
p.add_argument("--data", required=True, help="folder that contains espeak-ng-data")
a = p.parse_args()

with zipfile.ZipFile(a.apk) as apk:
    names = zipfile.ZipFile(io.BytesIO(apk.read("assets/espeak-ng-data.zip"))).namelist()
missing = [n for n in REQUIRED if n not in names]
if missing or not any(n.startswith("lang/") and n.endswith("/id") for n in names):
    sys.exit(f"Struktur data salah. Kurang: {missing or 'lang/*/id'}")
print("OK struktur espeak-ng-data")

maps = {}
for persona in ("omar", "nina"):
    path = f"app/src/main/assets/arbotts/arbotts_v2_{persona}_fp32.onnx.json"
    with open(path, encoding="utf-8") as f:
        maps[persona] = json.load(f)["phoneme_id_map"]

failed = False
for text in SENTENCES:
    out = subprocess.run([a.espeak, f"--path={a.data}", "-q", "--ipa", "-v", "id", text],
                         check=True, capture_output=True, text=True, encoding="utf-8").stdout
    ipa = " ".join(re.sub(r"\([a-z-]+\)", "", out).replace("\u200d", "").replace("\u0361", "").split())
    print(f"{text!r} -> {ipa}")
    if not ipa:
        failed = True
    for persona, table in maps.items():
        unknown = sorted(set(unicodedata.normalize("NFD", ipa)) - set(table))
        if unknown:
            failed = True
            print(f"  GAGAL {persona}: simbol tidak dikenal {unknown}")
for persona, table in maps.items():
    unknown = [m for m in ".,!?;:" if m not in table]
    if unknown:
        failed = True
        print(f"GAGAL {persona}: tanda baca tidak dikenal {unknown}")
sys.exit(1 if failed else 0)
