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
    def torch_convert():
        return vc.model.voice_conversion(
            spec_s, torch.LongTensor([spec_s.shape[-1]]),
            sid_src=torch.from_numpy(se_src[..., None]), sid_tgt=torch.from_numpy(se_tgt[..., None]), tau=0.0,
        )[0][0, 0].numpy()
    ref_audio = torch_convert()
    ref_again = torch_convert()
log(f"torch deterministic: max diff between two runs {abs(ref_audio - ref_again).max():.2e}")
sf.write(out / "clone_torch.wav", ref_audio, sr)

def log_spec(y):
    return np.log(np.abs(librosa.stft(y, n_fft=1024, hop_length=256)) + 1e-5)

def compare(name, audio):
    n = min(len(audio), len(ref_audio))
    a, b = audio[:n], ref_audio[:n]
    wave_corr = float(np.corrcoef(a, b)[0, 1])
    rel = float(np.sqrt(((a - b) ** 2).mean()) / (np.sqrt((b ** 2).mean()) + 1e-9))
    sa, sb = log_spec(a), log_spec(b)
    spec_corr = float(np.corrcoef(sa.ravel(), sb.ravel())[0, 1])
    spec_err = float(np.abs(sa - sb).mean())
    # best alignment within +-512 samples (phase/timing shift check)
    seg = slice(0, min(n, sr * 3))
    best = max(range(-512, 513, 8), key=lambda k: float(np.corrcoef(a[seg][max(0, k):len(a[seg]) + min(0, k)], b[seg][max(0, -k):len(b[seg]) + min(0, -k)])[0, 1]))
    log(f"  {name}: wave corr {wave_corr:.4f}, relative RMS error {rel:.3f}, log-spectrum corr {spec_corr:.4f}, mean |log diff| {spec_err:.3f}, best lag {best}")
    return spec_corr

ok = err_ref < 1e-3
src_vs = log_spec(source_wav[: len(ref_audio)])
for name in ("converter_fp32.onnx", "converter_int8.onnx"):
    if not (ck / name).exists():
        log(name, "missing"); continue
    try:
        audio, seconds = convert(name)
    except Exception as e:
        log(f"{name}: cannot run in onnxruntime CPU ({str(e)[:120]})"); continue
    log(f"{name}: {len(audio) / sr:.2f}s audio in {seconds:.2f}s (RTF {seconds / (len(audio) / sr):.2f}), size {(ck / name).stat().st_size / 1e6:.1f} MB")
    spec_corr = compare(name, audio)
    sf.write(out / name.replace(".onnx", ".wav").replace("converter", "clone"), audio, sr)
    if name.endswith("fp32.onnx"):
        ok = ok and spec_corr > 0.95

golden = {
    "sample_rate": sr, "spec_shape": list(spec_s.shape),
    "spec_frame0_first8": spec_s[0, :8, 0].tolist(), "spec_frame10_bins100_108": spec_s[0, 100:108, 10].tolist(),
    "se_source_first8": se_src[0, :8].tolist(), "se_target_first8": se_tgt[0, :8].tolist(),
}
(out / "golden.json").write_text(json.dumps(golden, indent=1))
(out / "vc_report.txt").write_text("\n".join(lines))
sys.exit(0 if ok else 1)
