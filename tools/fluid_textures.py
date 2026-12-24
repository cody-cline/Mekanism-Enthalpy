#!/usr/bin/env python3
"""Draws the opaque fluid textures (numpy and Pillow). Bright cells well up, drift and cool in a seamless loop.

molten: warm shading for glowing fluids, meant for a yellow, orange or red tint.
thick:  grey shading for heavy fluids, meant for any tint.
"""
from pathlib import Path
import numpy as np
from PIL import Image

OUT = Path(__file__).resolve().parents[1] / "src/main/resources/assets/mekenthalpy/textures/block/fluid"
FRAMES = 32
MOLTEN = [(.80, .50, .07), (.90, .65, .10), (.98, .79, .15), (1, .88, .25), (1, .93, .40), (1, .96, .60), (1, .98, .80), (1, 1, 1)]
THICK = [(v, v, v) for v in (.70, .75, .80, .84, .88, .92, .96, 1)]


def field(size, step, radius, strength, seed):
    """Height map per frame. One cell starts in every step x step patch, several times per loop. It wraps in x, y and time."""
    rng = np.random.default_rng(seed)
    y, x = np.mgrid[0:size, 0:size]
    out = np.zeros((FRAMES, size, size))
    for patch in np.ndindex(size // step, size // step, 3):
        cx, cy = (np.array(patch[:2]) + rng.uniform(0, 1, 2)) * step
        dx, dy = rng.uniform(-2, 2, 2)
        stretch = rng.uniform(.7, 1.4)
        r = rng.uniform(*radius)
        born = (patch[2] + rng.uniform(0, 1)) * FRAMES / 3
        life = rng.uniform(.4, .7) * FRAMES
        power = rng.uniform(*strength)
        for frame in range(FRAMES):
            age = ((frame - born) % FRAMES) / life
            if age >= 1:
                continue
            ox = (x - cx - dx * age + size / 2) % size - size / 2
            oy = (y - cy - dy * age + size / 2) % size - size / 2
            out[frame] += power * np.sin(np.pi * age) ** 1.3 * np.exp(-((ox * stretch) ** 2 + (oy / stretch) ** 2) / r ** 2)
    # Level out wide light and dark patches. They would show as a grid on a lake.
    wide = np.exp(-(np.minimum(np.arange(size), size - np.arange(size)) / 4.) ** 2)
    spectrum = np.fft.fft(wide / wide.sum())
    blurred = np.fft.ifft2(np.fft.fft2(out) * np.outer(spectrum, spectrum)).real
    return out - .8 * blurred


def shade(height, ramp, cut):
    """cut: share of the pixels at or below each step of the ramp."""
    levels = np.searchsorted(np.quantile(height, cut), height)
    return (np.array(ramp)[levels] * 255).round().astype(np.uint8)


def save(name, frames, frametime):
    size = frames.shape[1]
    OUT.mkdir(parents=True, exist_ok=True)
    Image.fromarray(frames.reshape(-1, size, 3)).save(OUT / f"{name}.png", optimize=True)
    (OUT / f"{name}.png.mcmeta").write_text('{\n  "animation": {\n    "frametime": %d\n  }\n}\n' % frametime)


def pair(name, ramp, cut, step, radius, strength, seed, frametime):
    save(f"{name}_still", shade(field(16, step, radius, strength, seed), ramp, cut), frametime)
    flow = field(32, step, radius, strength, seed + 1)
    # The renderer moves the flow along +v. One pixel per frame closes the loop after 32.
    flow = np.stack([np.roll(frame, i, axis=0) for i, frame in enumerate(flow)])
    save(f"{name}_flow", shade(flow, ramp, cut), frametime)


if __name__ == "__main__":
    pair("molten", MOLTEN, [.08, .25, .50, .72, .87, .955, .99], 4, (1.0, 2.3), (.4, 1.6), 11, 3)
    pair("thick", THICK, [.08, .24, .46, .68, .85, .95, .99], 4, (1.6, 3.0), (.5, 1.3), 23, 4)
