"""Bake a looping spectrum of dispersive capillary and wind-wave slopes."""
import numpy as np


def wave_atlas():
    size, frames, tile_span = 192, 32, 352
    rng = np.random.default_rng(1724)
    k = 2 * np.pi * np.fft.fftfreq(size, d=tile_span / size)
    kx, kz = np.meshgrid(k, k)
    radius = np.hypot(kx, kz)
    safe_radius = np.maximum(radius, .001)
    wind = np.maximum((-0.37 * kx + .929 * kz) / safe_radius, 0)
    spread = .62 + .38 * wind**3
    shape = np.exp(-.5 * (np.log(safe_radius / .51) / .52)**2)
    shape += .16 * np.exp(-.5 * (np.log(safe_radius / 1.16) / .29)**2)
    shape[radius == 0] = 0
    noise = rng.standard_normal((size, size)) + 1j * rng.standard_normal((size, size))
    # Slopes multiply amplitudes by wave number. Normalize the input spectrum
    # in slope space so a few short waves cannot swamp the long waves.
    start = noise * np.sqrt(shape * spread) / safe_radius
    opposite = (-np.arange(size)) % size
    reversed_wave = np.conj(start[np.ix_(opposite, opposite)])
    cycles = np.rint(np.sqrt(9.81 * radius) * 8.5 / (2 * np.pi))
    samples = []
    for tick in range(frames):
        phase = np.exp(-2j * np.pi * cycles * tick / frames)
        frequency = start * phase + reversed_wave * np.conj(phase)
        slopes = [np.fft.ifft2(1j * axis * frequency).real for axis in (kx, kz)]
        samples.append(np.stack(slopes, axis=-1))
    slopes = np.array(samples)
    encoded = np.rint(np.clip(.5 + slopes / slopes.std() * .112, 0, 1) * 255).astype('u1')
    tile = size + 2
    atlas = np.zeros((4 * tile, 8 * tile, 3), 'u1')
    for tick, frame in enumerate(encoded):
        x, z = (tick % 8) * tile, (tick // 8) * tile
        atlas[z:z+tile, x:x+tile, :2] = np.pad(frame, ((1, 1), (1, 1), (0, 0)), mode='wrap')
    return atlas
