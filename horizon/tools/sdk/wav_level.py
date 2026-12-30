#!/usr/bin/env python3
"""Print the length, the peak and the number of separate sounds of float WAV files.

A separate sound starts when a 50 ms window is above -70 dB and 12 dB louder than the window before it.
Usage: python3 -I wav_level.py FILE...
"""
import array
import math
from pathlib import Path
import struct
import sys


def samples(path):
    data = path.read_bytes()
    if data[:4] != b"RIFF":
        raise ValueError("not a RIFF file")
    at, form = 12, None
    while at + 8 <= len(data):
        name, size = data[at:at + 4], struct.unpack_from("<I", data, at + 4)[0]
        if name == b"fmt ":
            form = struct.unpack_from("<HHI", data, at + 8)
            bits = struct.unpack_from("<H", data, at + 22)[0]
        if name == b"data":
            if bits != 32:
                raise ValueError(f"{bits} bits, not a float file")
            values = array.array("f")
            values.frombytes(data[at + 8:at + 8 + size - size % 4])
            return form[1], form[2], values
        at += 8 + size + size % 2
    raise ValueError("no data chunk")


for name in sys.argv[1:]:
    path = Path(name)
    channels, rate, values = samples(path)
    peak = max(map(abs, values), default=0.0)
    window = rate // 20 * channels
    peaks = [max(map(abs, values[i:i + window])) for i in range(0, len(values), window)]
    loud = 10 ** (-70 / 20)
    starts = sum(b > loud and b > 4 * a for a, b in zip([0.0] + peaks, peaks))
    level = f"{20 * math.log10(peak):6.1f} dB" if peak else "  silent"
    print(f"{path.name:14} {len(values) / channels / rate:5.2f} s  peak {peak:.6f} ({level})  sounds {starts}")
