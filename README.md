# Vectorius

**Upscaling and frame generation for Minecraft, with or without shaders.** The game draws fewer pixels and Vectorius rebuilds the picture at the size of your screen, with FSR 4, FSR 3.1, XeSS, DLSS or its own upscaler.

A client mod for **Fabric and NeoForge**, in a single jar, for Minecraft **26.4.x** and **26.3**. It is a **beta**.

![The same scene drawn at full size, and upscaled from a quarter of the pixels](docs/images/comparison.jpg)

*BSL Shaders at 1920×1080 in a normal world, camera still, sharpness at its default. Vectorius turns off the vignette and the TAA of the pack while it upscales, which is why the corners are brighter.*

## What makes it different

Modern upscalers need to know where every pixel was in the previous frame. Minecraft does not say, so Vectorius works it out for everything it draws: terrain, mobs and their animations, held items, particles, clouds, water and what is behind it, the leaves and waves that shaders move, and the distant terrain of Distant Horizons.

- **Works with shader packs as they are.** No patches, and nothing made for one pack in particular. Tested with BSL, Complementary Reimagined and Unbound, Photon, Bliss, Solas, Rethinking Voxels and Eclipse.
- **Works with other mods.** Sodium, Iris, Distant Horizons, and some 30 visual mods and 13 resource packs tested.
- **Frame generation** that shows a picture between every two of the game.
- **Lower latency**, with LatencyFleX on any card.

## Installing it

1. Put the jar for your version of Minecraft in the `mods` folder. On Fabric you also need [Fabric API](https://modrinth.com/mod/fabric-api).
2. Start the game. It comes turned on, in Quality.
3. For FSR 4, FSR 3.1, XeSS or DLSS, press **F8**, open **Files of AMD, Intel and NVIDIA** and download the one you want.

Those files belong to their makers. The mod does not bring them, and only downloads them if you ask, from the official repository of each one and checking that they are exactly the expected ones. Without them, the upscaler of Vectorius and FSR 1 work anyway.

| Key | |
|---|---|
| **F8** | Settings. With Sodium they are in its video settings, too |
| **F7** | FPS, latency and resolution. Press it again to compare both halves of the screen |
| **F9** | See the motion vectors |

![The settings, inside the menu of Sodium](docs/images/settings.png)

## Upscalers

| | Needs | |
|---|---|---|
| **FSR 4** | Windows, Vulkan, Radeon RX 9000 | The best picture. RX 7000 and 6000 can choose it, but it is slow there |
| **FSR 3.1** | Windows, Vulkan, any card | |
| **XeSS** | Windows, Vulkan, most cards | |
| **DLSS** | Windows, Vulkan, GeForce RTX, Minecraft 26.4 | **Never tested on a real card yet** |
| **Vectorius** | Any card, OpenGL or Vulkan | Its own, the fastest of those that use previous frames |
| **FSR 1** | Any card, OpenGL or Vulkan | Only enlarges each frame |

Frame generation needs Vulkan. It can be done by Vectorius, FSR, XeSS or DLSS (untested, RTX 40 or later).

## What to expect

Milliseconds per frame at 4K on a Radeon RX 9070 XT (less is better):

| | Without upscaling | FSR 4 Quality | FSR 4 Performance | Vectorius Performance |
|---|---|---|---|---|
| Rethinking Voxels | 10.5 | 7.1 | 5.6 | 4.3 |
| Bliss | 5.5 | 4.5 | 3.7 | 2.3 |
| Photon | 5.1 | 4.3 | 3.6 | 2.2 |
| Complementary Unbound | 4.7 | 3.9 | 3.3 | 2.0 |

- **It only helps if the graphics card is the limit.** If the processor is, or the game already runs at hundreds of FPS, there is little to gain.
- **Some shaders cost the same at any resolution**, such as large shadow maps and voxels. F7 tells you when that is the problem.
- **Frame generation makes the game look smoother, not respond faster.** It adds some latency, so use it from about 60 FPS on.

## Known limits

- Almost everything has been tested on a single computer, with a Radeon RX 9070 XT. **Reports from other cards are very welcome**, above all GeForce RTX and older Radeon.
- NeoForge for 26.4 is itself a beta.
- Minecraft 26.3 with Vulkan is experimental and may crash, with or without this mod. With OpenGL there is no FSR 4, FSR 3.1, XeSS, DLSS or frame generation.
- The debris of Physics Mod may leave a trail.
- Distant Horizons needs its version for your exact version of Minecraft.

## Building it

With Java 25 in `JAVA_HOME`:

```
./gradlew build
```

The jars end up in `versions/<minecraft>/build/libs`. DLSS needs [one more step](docs/dlss.md); without it everything else works.

How it works, all the measurements and how to run the tests are in the [technical notes](docs/notas-tecnicas.md), in Spanish.

## License

Copyright (c) 2026 diegus0504. [Mozilla Public License 2.0](LICENSE), except for the parts of others listed in [NOTICE.txt](NOTICE.txt). If you use its code or its ideas, please say that they come from Vectorius.

Modpacks may include it. It is not affiliated with Mojang, AMD, Intel or NVIDIA. The pictures use [BSL Shaders](https://modrinth.com/shader/bsl-shaders), by Capt Tatsu.
