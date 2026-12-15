#!/usr/bin/env python3
"""Lists the ArboTTS release assets and prints the inputs/outputs of every ONNX model."""
import json, os, urllib.request, pathlib, sys

API = "https://api.github.com/repos/ARBO-TEAM/arboTTS/releases?per_page=30"
MAX_BYTES = 150 * 1024 * 1024
out = []
def log(*a):
    line = " ".join(str(x) for x in a); print(line); out.append(line)

def get(url, binary=False):
    headers = {"User-Agent": "suaraKita-inspect"}
    if os.environ.get("GITHUB_TOKEN"): headers["Authorization"] = "Bearer " + os.environ["GITHUB_TOKEN"]
    with urllib.request.urlopen(urllib.request.Request(url, headers=headers), timeout=300) as r:
        data = r.read()
    return data if binary else json.loads(data)

work = pathlib.Path("arbo_assets"); work.mkdir(exist_ok=True)
seen = set()
for release in get(API):
    log(f"\n## {release['tag_name']} - {release['name']}")
    for asset in release["assets"]:
        log(f"  {asset['name']}  {asset['size'] / 1e6:.2f} MB")
        name = asset["name"]
        if name in seen or asset["size"] > MAX_BYTES or not name.lower().endswith((".onnx", ".json", ".bin", ".npz", ".npy", ".txt")):
            continue
        seen.add(name)
        try:
            (work / name).write_bytes(get(asset["browser_download_url"], True))
        except Exception as e:
            log(f"    download failed: {e}")

import onnxruntime as ort
import numpy as np
log("\n# MODEL DETAILS")
for path in sorted(work.iterdir()):
    log(f"\n## {path.name} ({path.stat().st_size / 1e6:.2f} MB)")
    try:
        if path.suffix == ".onnx":
            s = ort.InferenceSession(str(path), providers=["CPUExecutionProvider"])
            for i in s.get_inputs(): log("  input ", i.name, i.shape, i.type)
            for o in s.get_outputs(): log("  output", o.name, o.shape, o.type)
            meta = s.get_modelmeta().custom_metadata_map
            if meta: log("  metadata", json.dumps(meta)[:800])
        elif path.suffix == ".json":
            data = json.loads(path.read_text(encoding="utf-8"))
            if isinstance(data, dict):
                for k, v in list(data.items())[:40]:
                    log("  ", k, (f"<{len(v)} entries>" if isinstance(v, (dict, list)) and len(v) > 12 else json.dumps(v, ensure_ascii=False)[:300]))
        elif path.suffix == ".npz":
            for k, v in np.load(path, allow_pickle=False).items(): log("  ", k, v.shape, v.dtype)
        elif path.suffix == ".npy":
            v = np.load(path, allow_pickle=False); log("  ", v.shape, v.dtype)
        elif path.suffix == ".bin":
            log("  floats(4B):", path.stat().st_size // 4, " head bytes:", path.read_bytes()[:16].hex())
        else:
            log(path.read_text(encoding="utf-8", errors="replace")[:600])
    except Exception as e:
        log("  error:", e)
pathlib.Path("model-report.txt").write_text("\n".join(out), encoding="utf-8")
