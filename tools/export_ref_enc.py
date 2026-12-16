#!/usr/bin/env python3
"""Exports the OpenVoice/ArboTTS ReferenceEncoder (speaker embedding extractor) to ONNX.

usage: export_ref_enc.py <arbotts repo dir>
input  spec [1, 513, T]  (linear magnitude spectrogram, as ToneColorConverter._get_spec)
output se   [1, 256]
"""
import sys, pathlib, torch

repo = pathlib.Path(sys.argv[1]).resolve()
sys.path.insert(0, str(repo))
from arbotts.vc import ToneColorConverter

vc = ToneColorConverter(device="cpu", use_bf16=False)
for module in vc.model.modules():
    try:
        torch.nn.utils.remove_weight_norm(module)
    except Exception:
        pass


class RefEncoder(torch.nn.Module):
    def __init__(self, enc):
        super().__init__()
        self.enc = enc

    def forward(self, spec):
        return self.enc(spec.transpose(1, 2))


out = repo / "checkpoints_vc" / "ref_enc.onnx"
model = RefEncoder(vc.model.ref_enc).eval()
with torch.no_grad():
    torch.onnx.export(
        model, (torch.randn(1, 513, 200),), str(out),
        input_names=["spec"], output_names=["se"],
        dynamic_axes={"spec": {2: "time"}},
        opset_version=17, export_params=True, do_constant_folding=True,
    )
print(f"ref_enc.onnx: {out.stat().st_size / 1e6:.2f} MB")
