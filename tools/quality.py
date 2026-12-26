# Copyright (c) 2026 diegus0504
#
# This Source Code Form is subject to the terms of the Mozilla Public
# License, v. 2.0. If a copy of the MPL was not distributed with this
# file, You can obtain one at https://mozilla.org/MPL/2.0/.

"""Compara las capturas de `-Pcompare`: python tools/quality.py <carpeta quality> [salida.json]

Necesita flip-evaluator, numpy y pillow. FLIP (NVIDIA) es el error que ve una persona: 0 es igual, menos es mejor.
Todas las tomas acaban en la misma pose, así que la última captura de cada una se compara con las dos referencias:
`views` (16 vistas movidas de la imagen normal) y `truth` (lo mismo con las texturas todo lo nítidas que permiten
16 vistas: lo que de verdad hay en cada píxel). `big` (4x píxeles) solo sirve para el centelleo, que es lo que cambia un píxel entre
las últimas capturas de más respecto a lo que cambia en `big`.
"""
import json, sys
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
import flip_evaluator as flip
import numpy as np
from PIL import Image

D = Path(sys.argv[1]); KEEP = 4
load = lambda n: np.asarray(Image.open(D / n).convert("RGB"), np.float32) / 255
SHOTS = ("still", "move", "turn", "tilt", "cross")
big = {s: [load(f"big.{s}.{i}.png") for i in range(KEEP)] for s in SHOTS}
views = load("views.still.3.png"); truth = load("truth.still.3.png")
luma = lambda a: a @ np.array([.2126, .7152, .0722], np.float32)
steps = lambda f: [luma(b) - luma(a) for a, b in zip(f, f[1:])]
big_steps = {s: steps(big[s]) for s in SHOTS}

g = luma(truth)
edge = np.zeros_like(g); edge[1:, 1:] = np.hypot(np.diff(g, axis=0)[:, 1:], np.diff(g, axis=1)[1:, :])
busy = np.asarray(Image.fromarray((edge > .08).astype(np.uint8) * 255).resize((240, 135), Image.BOX).resize((1920, 1080), Image.NEAREST)) / 255
zones = {"liso": busy < .02, "bordes": edge > .15, "denso": busy > .4, "luces": g > np.quantile(g, .98)}

def error(reference, test):
    m, mean, _ = flip.evaluate(reference, test, "LDR", inputsRGB=True, applyMagma=False, computeMeanError=True, parameters={})
    return np.asarray(m).reshape(g.shape), float(mean)

def measure(name):
    r = {}
    for s in SHOTS:
        f = [load(f"{name}.{s}.{i}.png") for i in range(KEEP)]
        m, r[s] = error(truth, f[-1])
        r[s + "_views"] = error(views, f[-1])[1]
        r[s + "_db"] = float(-10 * np.log10(((f[-1] - truth) ** 2).mean()))
        r[s + "_centelleo"] = 255 * float(np.mean([np.abs(a - b).mean() for a, b in zip(steps(f), big_steps[s])]))
        if s in ("still", "turn"):
            r[s + "_zonas"] = {z: round(float(m[k].mean()), 4) for z, k in zones.items()}
        if s == "still":
            r["brillo_luces"] = float(luma(f[-1])[zones["luces"]].mean() / g[zones["luces"]].mean())
            r["brillo"] = float(luma(f[-1]).mean() / g.mean())
    return r

names = sorted({p.name.removesuffix(".still.3.png") for p in D.glob("*.still.3.png")} - {"big", "views", "truth"})
with ThreadPoolExecutor(6) as pool:
    result = dict(zip(names, pool.map(measure, names)))
print(f"{'':26s} FLIP x1000 contra truth (contra views)             | dB                    | centelleo x/255          | luces")
print(f"views contra truth {1000*error(truth, views)[1]:.0f}, big {1000*error(truth, big['still'][-1])[1]:.0f}")
for n, r in result.items():
    print(f"{n:26s}", *(f"{s} {1000*r[s]:3.0f} ({1000*r[s+'_views']:3.0f})" for s in SHOTS), "|", *(f"{r[s+'_db']:.1f}" for s in SHOTS), "|", *(f"{r[s+'_centelleo']:5.2f}" for s in SHOTS),
          f"| {r['brillo_luces']:.3f} {r['brillo']:.3f} | giro", *(f"{z} {1000*v:.0f}" for z, v in r["turn_zonas"].items()))
if len(sys.argv) > 2:
    Path(sys.argv[2]).write_text(json.dumps(result, indent=1), encoding="utf8")
