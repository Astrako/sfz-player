#!/usr/bin/env python3
"""Generate the bundled demo instrument (original synthesized content)."""
import math
import struct
import wave
from pathlib import Path

SAMPLE_RATE = 44100
ROOTS = [36, 43, 48, 55, 60, 67, 72]  # C2, G2, C3, G3, C4, G4, C5
LOOP_START_SECONDS = 1.35
LOOP_LENGTH_SECONDS = 1.30
TOTAL_SECONDS = 3.1

OUT = Path(__file__).resolve().parents[1] / "app/src/main/assets/demo"
SAMPLES = OUT / "samples"


def midi_freq(note: int) -> float:
    return 440.0 * (2.0 ** ((note - 69) / 12.0))


def synth(note: int, hard: bool) -> tuple[list[float], int, int]:
    target = midi_freq(note)
    period = max(2, round(SAMPLE_RATE / target))
    f0 = SAMPLE_RATE / period
    total = int(TOTAL_SECONDS * SAMPLE_RATE)
    loop_start = int(math.ceil(LOOP_START_SECONDS * SAMPLE_RATE / period)) * period
    loop_periods = max(1, round(LOOP_LENGTH_SECONDS * SAMPLE_RATE / period))
    loop_end = loop_start + loop_periods * period

    # Harmonic recipe: soft layers focus on the warm lower partials, hard
    # layers add tine brightness and a bit more body.
    if hard:
        harmonics = [1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 12, 15]
        amplitudes = [1.0, 0.42, 0.23, 0.15, 0.10, 0.085, 0.055, 0.042,
                      0.03, 0.022, 0.015, 0.008]
        tine = [6, 9, 14]
        tine_gain = 0.10
        peak = 0.82
    else:
        harmonics = [1, 2, 3, 4, 5, 6, 8]
        amplitudes = [1.0, 0.33, 0.14, 0.08, 0.045, 0.025, 0.01]
        tine = [5, 8]
        tine_gain = 0.045
        peak = 0.52

    phases = [(idx * 0.7 + note * 0.13) % (2 * math.pi) for idx in range(len(harmonics))]
    tine_phases = [(idx * 1.3 + note * 0.21) % (2 * math.pi) for idx in range(len(tine))]
    attack = 0.004 * SAMPLE_RATE
    decay_start = attack + 0.02 * SAMPLE_RATE
    decay_end = loop_start
    sustain = 0.62 if hard else 0.58
    total_len = max(loop_end + period * 8, total)

    data: list[float] = []
    for n in range(total_len):
        t = n / SAMPLE_RATE
        if n < attack:
            env = n / attack
        elif n < decay_start:
            env = 1.0
        elif n < decay_end:
            progress = (n - decay_start) / max(1.0, decay_end - decay_start)
            env = 1.0 + (sustain - 1.0) * (1.0 - math.exp(-4.0 * progress)) / (1.0 - math.exp(-4.0))
        else:
            env = sustain

        value = 0.0
        for h, amp, phase in zip(harmonics, amplitudes, phases):
            value += amp * math.sin(2 * math.pi * f0 * h * t + phase)
        # A short metallic transient. It decays completely before the loop.
        tine_env = math.exp(-t * 8.5) * (1.0 - math.exp(-t * 900.0))
        for h, phase in zip(tine, tine_phases):
            value += tine_gain * tine_env * math.sin(2 * math.pi * f0 * h * t + phase)
        # Gentle movement that completes exactly one cycle across the loop.
        movement = 1.0 + 0.025 * math.sin(2 * math.pi * f0 * t / loop_periods)
        value *= env * movement

        # End fade only after the loop end, as a fallback for one-shot hosts.
        if n > loop_end + period * 2:
            fade = max(0.0, 1.0 - (n - (loop_end + period * 2)) / (period * 6.0))
            value *= fade
        data.append(value)

    # Normalize to the layer peak.
    current = max(abs(v) for v in data) or 1.0
    scale = peak / current
    data = [v * scale for v in data]
    return data, loop_start, loop_end


def write_wav(path: Path, data: list[float]) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    with wave.open(str(path), "wb") as out:
        out.setnchannels(1)
        out.setsampwidth(2)
        out.setframerate(SAMPLE_RATE)
        frames = bytearray()
        for value in data:
            sample = max(-32767, min(32767, int(round(value * 32767))))
            frames += struct.pack("<h", sample)
        out.writeframes(bytes(frames))


def main() -> None:
    SAMPLES.mkdir(parents=True, exist_ok=True)
    regions = []
    for note in ROOTS:
        name = ["C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B"][note % 12]
        octave = note // 12 - 1
        for hard in (False, True):
            layer = "hard" if hard else "soft"
            filename = f"aurora_{name.replace('#', 's')}{octave}_{layer}.wav"
            data, loop_start, loop_end = synth(note, hard)
            write_wav(SAMPLES / filename, data)
            regions.append((note, filename, loop_start, loop_end, hard, len(data)))
            print(f"wrote {filename}: {len(data)} frames, loop {loop_start}..{loop_end}")

    # Key zones keep every root within a few semitones of its recorded pitch.
    zone_high = {}
    for index, note in enumerate(ROOTS):
        if index + 1 < len(ROOTS):
            zone_high[note] = ROOTS[index + 1] - 1
        else:
            zone_high[note] = 84

    lines = [
        "// Aurora Keys - bundled demo instrument for SFZ Player.",
        "// Original synthesized samples. Six roots, two velocity layers,",
        "// seamless sustain loops and a soft electric-piano character.",
        "<control>",
        "default_path=samples/",
        "<global>",
        "ampeg_attack=0.003",
        "ampeg_hold=0.02",
        "ampeg_decay=0.9",
        "ampeg_sustain=62",
        "ampeg_release=0.55",
        "ampeg_veltrack=55",
        "loop_mode=loop_continuous",
        "",
    ]
    for note, filename, loop_start, loop_end, hard, _ in regions:
        low_vel, high_vel = (1, 78) if not hard else (79, 127)
        lines.extend([
            f"<region> sample={filename}",
            f" key={note} pitch_keycenter={note}",
            f" lokey={note} hikey={zone_high[note]}",
            f" lovel={low_vel} hivel={high_vel}",
            f" loop_start={loop_start} loop_end={loop_end}",
            "",
        ])
    (OUT / "Aurora Keys.sfz").write_text("\n".join(lines))
    print(f"wrote {OUT / 'Aurora Keys.sfz'}")


if __name__ == "__main__":
    main()
