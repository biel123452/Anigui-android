"""Synthesize the original journey radio loop and soft event sounds."""
from pathlib import Path
import math
import random
import struct
import wave

out = Path(__file__).resolve().parents[1] / 'androidApp/src/main/res/raw'
rate = 8000

def write(name, samples):
    with wave.open(str(out / f'{name}.wav'), 'wb') as file:
        file.setparams((1, 2, rate, 0, 'NONE', 'not compressed'))
        file.writeframes(b''.join(struct.pack('<h', int(max(-1, min(1, s)) * 32767)) for s in samples))

notes = [60, 64, 67, 71, 69, 67, 64, 62, 57, 60, 64, 67, 65, 64, 62, 55]
def song(t):
    n = min(int(t * 2), 15)
    age = t - n / 2
    f = 440 * 2 ** ((notes[n] - 69) / 12)
    env = min(age * 110, 1) * math.exp(-age * 8) * min(1, (0.5 - age) * 60)
    return env * (.29 * math.sin(2 * math.pi * f * age) + .065 * math.sin(4 * math.pi * f * age))

write('journey_radio', (song(i / rate) for i in range(rate * 8)))
rng = random.Random(39)
write('journey_rain', (rng.uniform(-.12, .12) for _ in range(rate)))
write('journey_step', (rng.uniform(-.19, .19) * (1 - i / 530) ** 2 for i in range(530)))
write('journey_rail', (.3 * math.sin(i / rate * 2 * math.pi * 95) *
    math.exp(-22 * (i / rate % .12)) * (1 - i / 2000) for i in range(2000)))
