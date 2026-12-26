# Copyright (c) 2026 diegus0504
#
# This Source Code Form is subject to the terms of the Mozilla Public
# License, v. 2.0. If a copy of the MPL was not distributed with this
# file, You can obtain one at https://mozilla.org/MPL/2.0/.

"""Compara los fotogramas generados de `-Pmiddle`: python tools/middle.py <carpeta middle> [carpeta para recortes]

El juego dibuja además el momento que hay entre dos fotogramas: esa es la referencia. FLIP x1000, menos es mejor.
`repetir` es no generar nada (se sigue viendo el fotograma anterior) y `mezclar`, la media de los dos fotogramas.
"""
import sys
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
import flip_evaluator as flip
import numpy as np
from PIL import Image

D = Path(sys.argv[1]); OUT = Path(sys.argv[2]) if len(sys.argv) > 2 else None
SHOTS = ("still", "move", "turn", "tilt", "cross", "run")
load = lambda n: np.asarray(Image.open(D / n).convert("RGB"), np.float32) / 255
def error(a, b):
    m, mean, _ = flip.evaluate(a, b, "LDR", inputsRGB=True, applyMagma=False, computeMeanError=True, parameters={})
    return np.asarray(m).reshape(a.shape[:2]), 1000 * float(mean)

names = sorted({p.name.split(".")[0] for p in D.glob("*.middle.still.0.png")})
def measure(job):
    n, s = job
    # Fotogramas 1 y 2: del 0 no hay fotograma anterior guardado.
    r = []
    for k in (1, 2):
        real = [load(f"{n.split('-')[0]}.real.{s}.{i}.png") for i in (2 * k - 1, 2 * k, 2 * k + 1)]
        made = load(f"{n}.middle.{s}.{k}.png")
        m, e = error(real[1], made)
        r.append((e, error(real[1], real[0])[1], error(real[1], (real[0] + real[2]) / 2)[1], 100 * float((m > .3).mean())))
        if OUT and k == 2:
            OUT.mkdir(parents=True, exist_ok=True)
            # La zona de 480x270 con mas error: real, generada y error.
            blocks = m[:1080, :1920].reshape(4, 270, 4, 480).mean((1, 3))
            y, x = np.unravel_index(blocks.argmax(), blocks.shape)
            cut = (slice(y * 270, y * 270 + 270), slice(x * 480, x * 480 + 480))
            row = np.concatenate([real[1][cut], made[cut], np.repeat(m[cut][..., None], 3, 2)], 1)
            Image.fromarray((row * 255).round().astype(np.uint8)).resize((2160, 405), Image.NEAREST).save(OUT / f"{n}.{s}.png")
    return np.mean(r, 0)

jobs = [(n, s) for n in names for s in SHOTS]
with ThreadPoolExecutor(8) as pool:
    results = dict(zip(jobs, pool.map(measure, jobs)))
for n in names:
    print(f"{n:14s}{'generado':>9s} {'repetir':>9s} {'mezclar':>9s} {'% muy mal':>9s}")
    for s in SHOTS:
        print(f"  {s:12s}", *(f"{v:9.1f}" for v in results[n, s][:3]), f"{results[n, s][3]:9.2f}")
