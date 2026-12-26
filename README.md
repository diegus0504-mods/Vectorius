<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/images/logo-dark.svg">
    <img src="docs/images/logo-light.svg" alt="Vectorius" width="420">
  </picture>
</p>

**Upscaling and frame generation for Minecraft, with or without shaders.** The game draws fewer pixels and Vectorius rebuilds the picture at the size of your screen, with FSR 4, FSR 3.1, XeSS, DLSS or its own upscaler.

A client mod for **Fabric and NeoForge**, in a single jar, for Minecraft **26.4.x** and **26.3**. It is a **beta**.

![The same scene drawn at full size, and upscaled from a quarter of the pixels](docs/images/comparison.jpg)

*BSL Shaders at 1920×1080 in a normal world, camera still, sharpness at its default. Vectorius turns off the vignette and the TAA of the pack while it upscales, which is why the corners are brighter.*

## What makes it different

Modern upscalers need to know where every pixel was in the previous frame. Minecraft does not say, so Vectorius works it out for everything it draws: terrain, mobs and their animations, held items, particles, clouds, water and what is behind it, the leaves and waves that shaders move, and the distant terrain of Distant Horizons.

- **Works with shader packs as they are.** No patches, and nothing made for one pack in particular. Tested with BSL, Complementary Reimagined and Unbound, Photon, Bliss, Solas, Rethinking Voxels and Eclipse.
- **Works with other mods.** Sodium, Iris, Distant Horizons, and some 30 visual mods and 12 resource packs tested.
- **Frame generation** that shows a picture between every two of the game.
- **Lower latency** on any card, with its own method or LatencyFleX.

## Installing it

1. Download the jar for your version of Minecraft from [Releases](https://github.com/diegus0504-mods/Vectorius/releases) and put it in the `mods` folder. On Fabric you also need [Fabric API](https://modrinth.com/mod/fabric-api).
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
| **FSR 4** | Windows, Vulkan, Radeon RX 9000 | AMD's neural network. RX 7000 and 6000 can choose it, but it is slow there |
| **FSR 3.1** | Windows, Vulkan, any card | |
| **XeSS** | Windows, Vulkan, most cards | |
| **DLSS** | Windows, Vulkan, GeForce RTX, Minecraft 26.4 | **Never tested on a real card yet** |
| **Vectorius** | Any card, OpenGL or Vulkan | Its own, the fastest of those that use previous frames |
| **FSR 1** | Any card, OpenGL or Vulkan | Only enlarges each frame |

Frame generation needs Vulkan. It can be done by Vectorius, FSR, XeSS or DLSS (untested, RTX 40 or later).

## What to expect

At 4K, going from no upscaling to Quality already gives a good part of what there is to gain:

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/images/performance-dark.svg">
  <img src="docs/images/performance-light.svg" alt="FPS at 4K without upscaling, with FSR 4 in Quality and with the upscaler of Vectorius in Quality. Rethinking Voxels: 41, 63 and 71. Complementary Unbound: 131, 175 and 234. Bliss: 126, 161 and 194. Photon: 136, 165 and 199. BSL: 156, 170 and 192.">
</picture>

FSR 4 costs more than the upscaler of Vectorius. Which one looks better depends on the place: that of Vectorius is usually closer to the real picture where things are still or move with the camera, and FSR 4 around the animals and shadows that move on their own. Measured at the "Stand and look this way" sign of [Minecraft Benchmark v3](https://www.planetminecraft.com/project/minecraft-benchmark-v3/), a map with hundreds of animals and fires, converted to 26.4, with version 0.1.0. Since then the upscaler of Vectorius has a better picture and takes about 0.2 ms more.

- **It only helps if the graphics card is the limit.** If the processor is, or the game already runs at hundreds of FPS, there is little to gain and it can even be slower: without shaders, that same place went from 448 to 339 FPS with FSR 4.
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

How it works, all the measurements and how to run the tests are in the [technical notes](docs/technical-notes.md).

## Use of AI

Most of the code, the texts and the logo of Vectorius were made with AI tools.

It has been tested a lot before publishing it. Automated tests open the real game and compare the motion of every pixel with the one it should have, on both versions of Minecraft and both loaders, with shader packs, mods and resource packs. The performance and the latency are measured in the game too, and it has been played with normally. The results, including what does not work well, are in the [technical notes](docs/technical-notes.md). The screenshots are real captures of the game.

## License

Copyright (c) 2026 diegus0504. [Mozilla Public License 2.0](LICENSE), except for the parts of others listed in [NOTICE.txt](NOTICE.txt). If you use its code or its ideas, please say that they come from Vectorius.

Modpacks may include it. It is not affiliated with Mojang, AMD, Intel or NVIDIA. The pictures use [BSL Shaders](https://modrinth.com/shader/bsl-shaders), by Capt Tatsu.
