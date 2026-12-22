#!/usr/bin/env python3
"""Writes the numbers of Silero's voice detector the way core/.../Voice.kt reads them.

    python3 tools/voice/pack.py silero_vad.onnx core/src/main/resources/voice.bin

The network is `silero_vad/data/silero_vad.onnx` of the Python package silero-vad 6.3 (MIT licence, licenses/MIT-silero-vad.txt).
Only the half of it for sound of 8000 samples a second is used. Needs the packages onnx and numpy.

The file, little endian: for each layer a scale and a bias for every output as 32-bit floats, then its weights as 16-bit integers,
ordered [neighbouring frame][input][output]; the memory comes as one layer of 256 inputs (what is heard, what was said before)
and 512 outputs (four gates of 128); at the end the 128 weights and the bias of the answer.
"""
import sys

import numpy as np
import onnx
from onnx import numpy_helper


def main(source, target):
    graph = onnx.load(source).graph
    half = next(a.g for n in graph.node if n.op_type == "If" for a in n.attribute if a.name == "else_branch")
    part = {t.name.replace("8k/", ""): numpy_helper.to_array(t) for t in half.initializer}
    out = bytearray()

    def layer(weights, bias):
        scale = np.abs(weights).reshape(-1, weights.shape[-1]).max(0) / 32767
        out.extend(scale.astype("<f4").tobytes() + bias.astype("<f4").tobytes() + np.round(weights / scale).astype("<i2").tobytes())

    for i in range(4):
        layer(part[f"encoder.{i}.reparam_conv.weight"].transpose(2, 1, 0), part[f"encoder.{i}.reparam_conv.bias"])
    layer(np.concatenate((part["decoder.rnn.weight_ih"].T, part["decoder.rnn.weight_hh"].T)), part["decoder.rnn.bias_ih"] + part["decoder.rnn.bias_hh"])
    out.extend(part["decoder.decoder.2.weight"][0, :, 0].astype("<f4").tobytes() + part["decoder.decoder.2.bias"].astype("<f4").tobytes())
    with open(target, "wb") as file:
        file.write(out)
    print(target, len(out), "bytes")


if __name__ == "__main__":
    main(*sys.argv[1:3])
