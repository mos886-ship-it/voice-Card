"""Export and verify the local OpenVoice V2 converter (no audio or weights in Git)."""

import argparse
from pathlib import Path

import numpy as np
import onnxruntime as ort
import torch
from torch import nn

from openvoice import utils
from openvoice.models import SynthesizerTrn


class ReferenceEncoder(nn.Module):
    def __init__(self, model):
        super().__init__()
        self.encoder = model.ref_enc

    def forward(self, spectrum):
        return self.encoder(spectrum.transpose(1, 2)).unsqueeze(-1)


class Converter(nn.Module):
    def __init__(self, model):
        super().__init__()
        self.model = model

    def forward(self, spectrum, source, target):
        lengths = torch.ones_like(spectrum[:, 0, 0], dtype=torch.long) * spectrum.shape[2]
        return self.model.voice_conversion(spectrum, lengths, source, target, tau=0.0)[0]


def export_and_check(module, path, names, output_name, dynamic_axes, examples):
    module.eval()
    torch.onnx.export(module, examples[0], str(path), input_names=names,
                      output_names=[output_name], dynamic_axes=dynamic_axes,
                      opset_version=17, dynamo=False)
    options = ort.SessionOptions()
    options.intra_op_num_threads = 4
    session = ort.InferenceSession(str(path), options, providers=["CPUExecutionProvider"])
    for inputs in examples:
        with torch.no_grad():
            expected = module(*inputs).numpy()
        actual = session.run(None, dict(zip(names, (value.numpy() for value in inputs))))[0]
        np.testing.assert_allclose(actual, expected, rtol=0.01, atol=0.002)
        print(path.name, tuple(inputs[0].shape), actual.shape, "verified", flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("config", type=Path)
    parser.add_argument("weights", type=Path)
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    torch.set_num_threads(4)
    torch.manual_seed(7)
    config = utils.get_hparams_from_file(str(args.config))
    bins = config.data.filter_length // 2 + 1
    model = SynthesizerTrn(len(getattr(config, "symbols", [])), bins,
                           n_speakers=config.data.n_speakers, **config.model).eval()
    weights = torch.load(args.weights, map_location="cpu", weights_only=True)
    model.load_state_dict(weights["model"])
    args.output.mkdir(parents=True, exist_ok=True)
    spectra = [torch.rand(1, bins, frames) for frames in (256, 320)]
    reference = ReferenceEncoder(model).eval()
    with torch.no_grad():
        source, target = [reference(spectrum) for spectrum in spectra]
    export_and_check(reference, args.output / "ref_encoder.onnx", ["spectrum"], "embedding",
                     {"spectrum": {2: "frames"}}, [(spectrum,) for spectrum in spectra])
    export_and_check(Converter(model), args.output / "converter.onnx",
                     ["spectrum", "source", "target"], "pcm",
                     {"spectrum": {2: "frames"}, "pcm": {2: "samples"}},
                     [(spectrum, source, target) for spectrum in spectra])


if __name__ == "__main__":
    main()
