#!/usr/bin/env python3
"""Checks the exported ONNX voice-cloning models against the PyTorch originals and writes reference audio.

usage: verify_vc_onnx.py <arbotts repo dir> <output dir>
"""
import sys, json, time, pathlib
import numpy as np, torch, librosa, soundfile as sf, onnxruntime as ort

repo = pathlib.Path(sys.argv[1]).resolve()
out = pathlib.Path(sys.argv[2]).resolve(); out.mkdir(parents=True, exist_ok=True)
sys.path.insert(0, str(repo))
from arbotts.vc import ToneColorConverter

vc = ToneColorConverter(device="cpu", use_bf16=False)
sr = vc.sampling_rate
ck = repo / "checkpoints_vc"
lines = []
def log(*a):
    s = " ".join(str(x) for x in a); print(s); lines.append(s)

def session(name):
    return ort.InferenceSession(str(ck / name), providers=["CPUExecutionProvider"])

source_wav, _ = librosa.load(str(repo / "examples/audio/id_halo_pagi.wav"), sr=sr)
target_wav, _ = librosa.load(str(repo / "examples/audio/id_berita_pasar.wav"), sr=sr)
sf.write(out / "golden_source.wav", source_wav, sr)
sf.write(out / "golden_target.wav", target_wav, sr)
log(f"sample_rate {sr}  hop {vc.hps.data.hop_length}  n_fft {vc.hps.data.filter_length}  win {vc.hps.data.win_length}")

spec_s = vc._get_spec(torch.FloatTensor(source_wav).unsqueeze(0))
spec_t = vc._get_spec(torch.FloatTensor(target_wav).unsqueeze(0))
log("spec shapes", tuple(spec_s.shape), tuple(spec_t.shape))

ref = session("ref_enc.onnx")
se_src_t = vc.extract_se(source_wav).numpy()[..., 0]
se_tgt_t = vc.extract_se(target_wav).numpy()[..., 0]
se_src = ref.run(None, {"spec": spec_s.numpy()})[0]
se_tgt = ref.run(None, {"spec": spec_t.numpy()})[0]
err_ref = max(abs(se_src - se_src_t).max(), abs(se_tgt - se_tgt_t).max())
log(f"ref_enc max abs diff vs torch: {err_ref:.2e}")

def convert(name):
    s = session(name)
    t = time.time()
    audio = s.run(None, {
        "spec": spec_s.numpy(),
        "spec_lengths": np.array([spec_s.shape[-1]], dtype=np.int64),
        "sid_src": se_src[..., None].astype(np.float32),
        "sid_tgt": se_tgt[..., None].astype(np.float32),
    })[0].flatten()
    return audio, time.time() - t

with torch.no_grad():
    ref_audio = vc.model.voice_conversion(
        spec_s, torch.LongTensor([spec_s.shape[-1]]),
        sid_src=torch.from_numpy(se_src[..., None]), sid_tgt=torch.from_numpy(se_tgt[..., None]), tau=0.0,
    )[0][0, 0].numpy()
sf.write(out / "clone_torch.wav", ref_audio, sr)
ok = err_ref < 1e-3
for name in ("converter_fp32.onnx", "converter_int8.onnx"):
    if not (ck / name).exists():
        log(name, "missing"); continue
    audio, seconds = convert(name)
    n = min(len(audio), len(ref_audio))
    corr = float(np.corrcoef(audio[:n], ref_audio[:n])[0, 1])
    log(f"{name}: {len(audio) / sr:.2f}s audio in {seconds:.2f}s (RTF {seconds / (len(audio) / sr):.2f}), corr vs torch {corr:.4f}, size {(ck / name).stat().st_size / 1e6:.1f} MB")
    sf.write(out / name.replace(".onnx", ".wav").replace("converter", "clone"), audio, sr)
    if name.endswith("fp32.onnx"):
        ok = ok and corr > 0.99

golden = {
    "sample_rate": sr, "spec_shape": list(spec_s.shape),
    "spec_frame0_first8": spec_s[0, :8, 0].tolist(), "spec_frame10_bins100_108": spec_s[0, 100:108, 10].tolist(),
    "se_source_first8": se_src[0, :8].tolist(), "se_target_first8": se_tgt[0, :8].tolist(),
}
(out / "golden.json").write_text(json.dumps(golden, indent=1))
(out / "vc_report.txt").write_text("\n".join(lines))
sys.exit(0 if ok else 1)
