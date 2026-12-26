# Vectorius: technical notes

Client mod (a single jar for Fabric and NeoForge) that generates motion vectors for what Minecraft draws and uses them to upscale the picture: the world is drawn with fewer pixels and rebuilt to the size of the screen, with FSR, XeSS, DLSS or with its own upscaler.

Rule of the project: without valid vectors and jitter, no temporal upscaler is turned on.

## Status

| Content | Status |
|---|---|
| Camera, terrain and sky | Done |
| First-person hand, with and without [Iris](https://modrinth.com/mod/iris) (bobbing, swings, item) | Done |
| Mobs, items, blocks with their own animation, pistons, falling blocks, leashes, equipment and held items, quad particles | Done |
| Glass and water, with what is seen behind | Done: one vector per pixel, that of the surface or that of the background |
| Particles that change their picture with age (smoke, explosions) | Done: vector and reactive mask |
| Vanilla clouds | Done |
| Rain and snow without shaders | Done: reactive mask |
| Rain and snow with shaders | Done: it is known where they fall; their ripples and splashes are found by comparing pictures |
| The shaders' own clouds | Done, approximate: their height and wind are deduced from the picture; in Photon, only partly |
| Plants, leaves and water moved by the shader | Done on normal terrain, with the seven shaders tested |
| [Distant Horizons](https://modrinth.com/mod/distanthorizons) LODs and clouds | Done, with and without shaders: 26.3 and 26.4, with the seven shaders tested |
| Visual mods and resource packs | Some 30 mods and 12 packs tested; see the table. Limits: [Physics Mod](https://modrinth.com/mod/physicsmod) and the particles that other mods draw entirely on the GPU |
| Jitter and render resolution, with and without shaders | Done, with the seven shaders tested |
| FSR 4.1.2, FSR 3.1.6 and XeSS 2.0.2 | Done with Vulkan (Windows x64): 26.4, and 26.3 only tested without mods |
| DLSS | Written on 26.4 with Vulkan, **untested**: the development machine has no NVIDIA graphics card |
| [FSR 1](https://github.com/GPUOpen-Effects/FidelityFX-FSR) | Done: 26.3 and 26.4, OpenGL and Vulkan, any graphics card |
| Vectorius upscaler | Done: 26.3 and 26.4, OpenGL and Vulkan, any graphics card |
| x2 frame generation, its own | Done: 26.3 and 26.4 with Vulkan, tested only on a Radeon |
| FSR 4.0.2, FSR 3.1.6 and XeSS frame generation | Done with Vulkan (Windows x64): 26.3 and 26.4, tested only on a Radeon |
| DLSS frame generation | Written with Vulkan, **untested**: it needs an RTX 40 or later |

26.4 is the main version. The same jar works for 26.4.1: compiled against it, it gives the same classes, and the tests of vectors, usage, menu and frame generation with Vulkan pass.

**NeoForge** (26.3.0.119 and 26.4.0.34-beta; for 26.4 there are only betas): same tests and same figures as on Fabric, without mods and with Sodium, Iris, Distant Horizons and BSL. The jar, which is the same for both loaders, has also been opened in normal installations of Fabric 26.3 and 26.4 and of NeoForge 26.3, 26.4 and 26.4.1.

**26.3 with Vulkan is unstable on the development machine** (RX 9070 XT, driver 26.12.1): it crashes on startup with `VK_ERROR_DEVICE_LOST`, also without Vectorius or other mods. Whether it happens depends on the combination of Java and mods (Temurin 25.0.5.1 fails with Sodium + Iris; Microsoft 25.0.1 fails without mods; the reverse combinations work). The cause is not known. That is why shaders are tested with OpenGL on 26.3; on 26.4 with Vulkan it has not happened.

## How objects are tracked

Vectorius knows nothing about models or animations. It keeps the finished vertices of every object (`motion/MotionTracker`) and pairs them with those of the same object in the previous frame. Then it draws only what moved, and writes its vector where it matches the visible depth. Everything that uses Minecraft's normal drawing system is covered, from other mods too.

This runs for every vertex of every object in every frame, so each object keeps its own history (`Track`) instead of being looked up in a table, and the positions live outside Java's memory. Increase in frame time at 1920×1080 with a Core Ultra 7 265K and an RX 9070 XT, on 26.4 with Vulkan (`-Pperf`):

| Scene | 26.4 vanilla | 26.4 [Complementary Reimagined](https://modrinth.com/shader/complementary-reimagined) | 26.3 vanilla (OpenGL) |
|---|---|---|---|
| 100 mobs | +0.08 ms | +0.18 ms | +0.09 ms |
| 400 mobs | +0.52 ms | +0.75 ms | +0.40 ms |
| 400 mobs, 392 chests and 4000 particles | +0.89 ms | +1.13 ms | +0.92 ms |
| Clouds and rain | +0.17 ms | +0.09 ms | +0.32 ms |
| Screen full of water, in motion | +0.03 ms | not measured | +0.06 ms |

The GPU passes add up to 0.4 ms.

Those figures are from 0.1.0. Since then the positions of all the objects go to the card in two uploads, one for this frame and one for the previous, instead of piece by piece, and passes with nothing to draw are skipped. Tracking 400 mobs went from 0.44 to 0.36 ms of the processor, with the same vectors byte by byte. What the passes take on the card at 4K, on 26.4 without shaders:

| Scene | 0.1.0 | Now |
|---|---|---|
| Clouds | 0.35 ms | 0.30 ms |
| Clouds and rain | 1.46 ms | 0.59 ms |
| Screen full of water, in motion | 0.44 ms | 0.38 ms |

An object that has just appeared has no possible vector. Circular shadows are excluded: what is seen there is the ground.

Particles with less than 10% opacity are not tracked: the game does not show them, and some packs use them only to create others. Without this they left their vector on the ground.

The hand is tracked separately because it uses its own projection.

"Matches the visible depth" allows a relative margin of 5e-4 without shaders and of 6e-3 with shaders, because Complementary brings some mobs closer to the camera. Limitation: with shaders, something buried just under the ground (up to 0.6% of the distance) can leave its vector on the ground.

## Glass and water

In a translucent pixel two things are seen that move differently and there is only room for one vector. Vectorius saves the depth before the translucents are drawn, computes the vector of the surface and that of the background, and in each pixel picks the one that best reproduces the picture of the previous frame (`reactive.fsh`, in the same pass that writes the reactive mask). Vanilla's improved transparency mode is not tested.

## Clouds, rain and snow

Vanilla clouds are a rigid block that the wind drags along. `CloudMotion` draws their mesh again with the exact offset. Sodium uses the same buffers.

A resource pack can bring its own `core/clouds.vsh` and draw them higher or somewhere else. That is why the Vectorius pass is built from whatever program is loaded (`core/PackClouds`), run with the two cameras. If it does not compile, it uses the vanilla one. With Iris it does not apply, because the shader draws them.

If a mod replaces the game's clouds with others painted on the sky, like ImmersiveVFX, pictures are still compared, the same as with those of the shaders.

Rain and snow are too thin and fast, and leave no depth: the vector is still that of the background and they are marked in the reactive mask (`reactive.fsh`), which says how much to distrust the previous frame in each pixel. Without shaders they are marked with their geometry and their texture, and the card itself discards what is behind something, with a copy of the depth of the level (`weather_on_depth.fsh`). With shaders they are marked where the pack's own program draws them, even if it tilts them (see the next section), more or less strongly according to how much the color changes. While it rains, the pixels whose color does not appear nearby in the previous frame are marked too, to cover ripples and splashes. Bliss paints transparent rain fragments over almost the whole screen, so there the place is not exact and only the change of color decides.

If it rains and the game does not draw its rain, because a mod or a pack has replaced it, the whole picture is compared too.

The mask also covers, with the same comparison, particles that are new or change their picture, and glass and water.

## What the shaders move

Plants, leaves and waves are moved by the vertex program of each pack, so Minecraft knows nothing about that motion. Vectorius has no per-pack rules: it modifies the program when it is loaded (`compat/iris/ShaderSourcePatcher`).

- The vertex program runs twice per vertex: with the clock and camera position of the previous frame, and with the current ones. The difference is the motion of the pack.
- The pixel program writes that difference to one more texture. `colortex30` and `colortex31` are used; no tested pack goes past 19.
- `camera_velocity.fsh` adds it to the camera vector if the stored distance matches that of the visible pixel.
- The rain program only marks the pixels it paints.

The two passes go in a loop on purpose. Written one after the other, the OpenGL compiler rounded each copy differently, and BSL's noise turned that difference into another position.

If a program cannot be modified, Iris loads the original and that motion is left untracked. `-Dvectorius.shaderMotion=false` turns it off completely.

Limits:

- It only covers terrain, water and rain. If a pack moved the Distant Horizons LODs, that motion would not be tracked.
- It only tracks what depends on `frameTimeCounter`. A pack that moves things with another clock is not detected.
- With a geometry stage (the 3D grass of [Eclipse](https://github.com/Merlin1809/Eclipse-Shader)) that stage is run twice, like the vertex program. With tessellation it is tracked too, but no test pack uses it and it is not verified.
- The reflections and water patterns that are computed per pixel are not motion of the surface and have no vector.
- If a pack used `colortex30` or `colortex31` in another program, there would be a conflict.

Cost with the screen full of grass and leaves at 1920×1080, on 26.4 with Complementary Reimagined: about 0.09 ms per frame.

**Unsolved:** in the tests, Bliss on 26.3 with OpenGL hung twice (once while loading and once while closing), always with two games open at the same time. It did not happen again in 18 launches of a single game (9 with Vectorius and 9 without it) nor in 3 with two games. The cause is not known.

## Distant Horizons

Distant Horizons draws its terrain into its own textures, so in Minecraft's depth there is sky where its LODs are. `compat/dh/LodDepth` takes that depth and merges it with that of the level (`render/LodPass`); the rest of the passes no longer tell one terrain from the other.

- **With Iris** the depth and the projection come from Iris. Its near plane changes with the speed of the camera, which is why the projection used in each frame is saved.
- **Jitter**: Iris makes a new projection for the LODs and the upscaler's movement was lost. It is added at the end of its vertex programs.
- **Its TAA** is turned off while the upscaler is on, without touching the saved configuration.
- **Its clouds** are blocks dragged by the wind. They are recognized by their height and get the offset of their layer.

- **With a shader and the upscaler in Native**, Iris bound the level's depth to the Distant Horizons programs and a band of LODs covered what was close. Its own is put back (`DHCompatInternalMixin`).

Limits: it only works with the rendering engine that Distant Horizons uses by default, not with its old OpenGL engine. Its Earth curvature option is not taken into account.

## Shader clouds

Each pack paints its clouds on the sky in its own way and does not say where they are. There are no per-pack rules: seen from below, a cloud layer moves like a flat sheet, and that is three numbers, the height and the wind in two directions (`core/CloudSheet`). `render/SkyFlow` compares the small picture of the sky with another from a few frames earlier and adjusts those numbers little by little. The sun, the moon and the stars keep the sky vector where they fit better.

The test finds the real motion by comparing large pictures and measures how far off the vector is. Flying at 22 blocks per second, at 1920×1080 and 60 frames per second, on 26.4 / 26.3:

| Shader | Error tracking the clouds (pixels per frame) | Without tracking them |
|---|---|---|
| [Complementary Unbound](https://modrinth.com/shader/complementary-unbound) | 0.01 / 0.01 | 2.26 |
| Complementary Reimagined | 0.05 / 0.04 | 2.54 |
| [Rethinking Voxels](https://modrinth.com/shader/rethinking-voxels) | 0.04 / 0.04 | 2.54 |
| [Solas](https://modrinth.com/shader/solas-shader) | 0.02 / 0.12 | 0.12 |
| [Bliss](https://modrinth.com/shader/bliss-shader) | 0.35 / 0.05 | 0.90 |
| [BSL](https://modrinth.com/shader/bsl-shaders) | 0.52 / 0.47 | 1.6 |
| [Photon](https://modrinth.com/shader/photon-shader) | 0.53 / 0.48 | 1.3 |

Limits:

- It is an estimate. The 99.9% asked of the rest cannot be asked of it, because there is no exact position to compare with.
- Thick clouds, like Photon's, have parts at several heights at once, and a single sheet only describes the average.
- It only works with the clouds above the camera. Among them or above them the sky vector is used.
- It takes one or two seconds to find the height when entering the world or when the sky clears.
- Those of Solas are so far away that tracking them barely changes anything.

Cost of the new work at 1920×1080, in a flat scene: the LODs add 0.04 ms of GPU and the clouds of a shader, as much again. With all the passes, the frame takes between 0.05 and 0.13 ms longer.

## Mods and resource packs

Worst scene of the `effects` test in what moves: trees, waterfall, lava, campfire, mobs, falling items, an explosion and a block being broken, with and without rain, with the camera still and in motion.

| Group | 26.4 | 26.3 |
|---|---|---|
| Without mods | 99.99% | 99.98% |
| Performance: [Sodium](https://modrinth.com/mod/sodium), [Sodium Extra](https://modrinth.com/mod/sodium-extra), [ImmediatelyFast](https://modrinth.com/mod/immediatelyfast), [EntityCulling](https://modrinth.com/mod/entityculling), [MoreCulling](https://modrinth.com/mod/moreculling), [BadOptimizations](https://modrinth.com/mod/badoptimizations), [LambDynamicLights](https://modrinth.com/mod/lambdynamiclights), [Continuity](https://modrinth.com/mod/continuity), [Better Block Entities](https://modrinth.com/mod/better-block-entities) | 99.95% | 99.98% |
| Animation: [Entity Model](https://modrinth.com/mod/entity-model-features)/[Texture Features](https://modrinth.com/mod/entitytexturefeatures) with [Fresh Animations](https://modrinth.com/resourcepack/fresh-animations), [Not Enough Animations](https://modrinth.com/mod/not-enough-animations), [3D Skin Layers](https://modrinth.com/mod/3dskinlayers), [Wavey Capes](https://modrinth.com/mod/wavey-capes) | 99.96% | 99.97% |
| Particles: [Visuality](https://modrinth.com/mod/visuality), [Falling Leaves](https://modrinth.com/mod/fallingleaves), [Particle Core](https://modrinth.com/mod/particle-core), [Subtle Effects](https://modrinth.com/mod/subtle-effects), [Particular](https://modrinth.com/mod/particular-reforged), [Make Bubbles Pop](https://modrinth.com/mod/make_bubbles_pop), [Explosive Enhancement](https://modrinth.com/mod/explosive-enhancement) | 99.92% | 99.90% |
| [AsyncParticles](https://modrinth.com/mod/asyncparticles) | 99.97% | 99.98% |
| Items: [Hold My Items](https://modrinth.com/mod/hold-my-items), [ItemPhysic Lite](https://modrinth.com/mod/itemphysic-lite), [Animated Items](https://modrinth.com/resourcepack/animated-items) | 99.96% | 99.97% |
| [Particle Rain](https://modrinth.com/mod/particle-rain) | 99.83% | 99.80% |
| [Visual Effects+](https://modrinth.com/resourcepack/visual-effects-plus) (with [Polytone](https://modrinth.com/mod/polytone) and Sodium) | does not exist | 99.98% |
| [ImmersiveVFX](https://www.curseforge.com/minecraft/mc-mods/immersivevfx) (with Sodium) | does not exist | 99.95% |
| Almost all at once, with [Iris](https://modrinth.com/mod/iris), [Distant Horizons](https://modrinth.com/mod/distanthorizons) and 7 packs, with upscaler | 99.98% | 99.99% |
| [Physics Mod](https://modrinth.com/mod/physicsmod) | 99.2% | 98.7% |
| On NeoForge, 17 at once: performance, animation, Particular, Make Bubbles Pop, ItemPhysic Lite (and Hold My Items on 26.3) | 99.98% | 99.97% |

The normal scenes also pass with Continuity with [Faithful 64x](https://modrinth.com/resourcepack/faithful-64x), [Better Leaves](https://modrinth.com/resourcepack/better-leaves), [Fast Better Grass](https://modrinth.com/resourcepack/fast-better-grass), [Better Lanterns](https://modrinth.com/resourcepack/better-lanterns) and [Glowing Glints](https://modrinth.com/resourcepack/glowing-glints), and [Round Trees](https://modrinth.com/resourcepack/round-trees) and [Visual Armor Trims](https://modrinth.com/resourcepack/visual-armor-trims).

- **[Ixeris](https://modrinth.com/mod/ixeris)** moves the whole rendering to another thread. Upscaling works with it on both loaders and both versions, and so do frame generation (Vectorius and XeSS, also when changing the window, the screen and the dimension) and LatencyFleX, on 26.4. The latency is the same with it as without it.
- **AsyncParticles** draws its particles on the GPU, where there are no vertices to track. While Vectorius is active it is asked to use the normal path.
- **Physics Mod** does not pass: its debris and bodies come out of its own engine and get the camera vector. They can leave a trail when moving.
- **Particle Rain**: what fails are drops less than a pixel wide.
- **Visual Effects+**: it raises the clouds 10 blocks, but the game decides which faces to draw according to the original height. When flying between the two heights faces appear all of a sudden, and there is no vector for that (99.7% in that scene).
- **ImmersiveVFX**: its author declares it incompatible with Iris. Its rain is drawn on the GPU: between 40 and 80% of the pixels it spoils are marked.
- **[Better Clouds](https://modrinth.com/mod/better-clouds)**: 99.8–100% from outside. Inside a cloud, with a translucent block right against the camera, it drops to nearly 90%.
- **Almost all with Complementary Reimagined and rain**: 99.74–99.95%. It fails on the splashes of the waterfall seen through the water.

## Upscaling

The settings are upscaler, quality, scale, sharpness, shader vignette, frame generation and reduce latency. With Sodium they are in Options > Video Settings, on the Vectorius page (`compat/sodium/SodiumMenu`, with Sodium's public API), and are applied with its button. The options with several values open a list (`compat/sodium/Dropdown`): Sodium only knows how to go to the next one, so an optional mixin shows it with the notification system of its screen; without it, or with Shift, you go one by one as in the rest. F8 always opens them, also without Sodium, and they are applied when you leave the screen. They are saved in `config/vectorius.properties`. Automatic uses FSR 4 on the RX 9000, if its file is installed, and the one of Vectorius on the other graphics cards. **It comes turned on, in Quality.**

| Upscaler | What it needs | What it is like |
|---|---|---|
| FSR 4 | Vulkan, Windows; Radeon RX 9000, 7000 and 6000 and some Ryzen (on the rest AMD's own library falls back to FSR 3.1). **Only tested on an RX 9070 XT** | Neural network |
| FSR 3.1 | Vulkan, Windows; any graphics card | Combines previous frames |
| XeSS | Vulkan, Windows; graphics cards with `VK_EXT_mutable_descriptor_type` | Intel's neural network |
| DLSS | 26.4, Vulkan, Windows; GeForce RTX. **Untested** | NVIDIA's neural network |
| Vectorius | Any graphics card, OpenGL and Vulkan | Its own: combines previous frames |
| FSR 1 | Any graphics card, OpenGL and Vulkan | Only enlarges each picture; uses no vectors and leaves the pack's antialiasing on |

Those that do not work on the computer show as "not available here"; if chosen, the same as in Automatic is used.

| Quality | Pixels per side |
|---|---|
| Native | 100% (only smooths edges) |
| Quality | 67% |
| Balanced | 59% |
| Performance | 50% |
| Ultra Performance | 33% |

- **Scale** (`UpscaleSettings`): anything from 33 to 100%. The qualities are scales already picked: changing one moves the other, and a scale that belongs to none shows as "Custom". Sodium's API does not let two options be linked in both directions, so an optional mixin (`compat/sodium/mixin`) reports each change; without it they work the same, but do not move together until applied.
- **Panel** (`gui/Panel`, F7): average FPS over the last second and that of the slowest 1% of the last 1000 frames, latency, upscaler, resolution and how long the graphics card takes to upscale (`GpuTimer`; it does not include computing the vectors). Another press splits the screen: on the left the result, on the right the same thing the upscaler receives, just stretched (`Comparison`). It is not the native picture: that would require drawing the world twice.
- **Fixed cost warning** (`compat/iris/FixedCost`): with the panel on, what the pack draws and computes before the picture at its own sizes (Iris's shadow drawing and its computations) is timed on the graphics card. If it is 2 ms or more and at least 30% of the frame, the panel says how much and whether it is worth lowering voxels or shadows. In Rethinking Voxels Ultra it gives 9.3 ms without upscaling and 9.2 with FSR 4 in Performance.
- **Resolution** (`upscale/Upscaler`): while the world is drawn, the game's main target has other, smaller textures. That is why Sodium and Iris follow it without knowing. The interface, and the hand without shaders, are drawn afterwards at full size.
- **Jitter**: each frame moves by less than a pixel (Halton 2,3). Without shaders it goes in the projection. With shaders it is removed from the matrices and added to the position at the end of the last stage that places the vertices (vertex, tessellation or geometry), because Photon and Bliss only read part of the matrix and lost it. The vectors do not carry it.
- **Minimum size with shaders** (`Upscaler.allowed`): the world is not drawn at less than 540×260. Eclipse and Bliss keep sky tables in a corner of their picture, and with fewer pixels they do not fit and everything comes out dark. It is only noticeable in small windows: at 1280×720, Ultra Performance ends up at 42% instead of 33%.
- **Textures** (`MipBias`): the levels that correspond to the size of the screen are chosen, not to that of the small picture.
- **Pack antialiasing** (`PackAntiAliasing`): the TAA, FXAA and similar options are turned off by themselves, recognized by their name and not by that of the pack. The pack's options file does not change, and when the upscaler is turned off they come back. Turning it on or off reloads the pack.
- **Pack vignette** (`PackAntiAliasing`): the darkened corners that many packs paint leave ghosting when moving, so they are also turned off while upscaling with a temporal method. They are kept with the "Shader Vignette" option. The vanilla vignette is painted afterwards, with the interface, and is not touched.
- **Pack sharpening** (`PackAntiAliasing`): CAS and similar are also turned off while upscaling with a temporal method, because they reinforce jagged edges before the upscaler removes them. Sharpness is applied afterwards, with ours. Solas always sharpens and has no option to avoid it.
- **Pack noise** (`PackNoise`): packs only change the noise of clouds, shadows and reflections each frame if their TAA is on. That part is left on, and the upscaler averages it.
- **Files of AMD, Intel and NVIDIA** (`OfficialLibrary`): the mod does not bring them or download them on its own. In F8, "Files of AMD, Intel and NVIDIA" shows each one, its address, its size, where it is saved and its license, and downloads it from the maker's official repository if the player accepts. It also explains how to put it in by hand. Without them the Vectorius upscaler is used.
- **FSR 4 on older graphics cards**: AMD's library (since 2.4.0 with Vulkan too) picks the model on its own: FP8 on the RX 9000, INT8 on the RX 7000, RX 6000 and Ryzen AI Max, and a light INT8 one on the Ryzen AI 9 300 and 400, Z2 A and Z2 Extreme. The Ryzen AI 7 and 5 (Radeon 860M and 840M) are not on AMD's list. INT8 needs `VK_KHR_compute_shader_derivatives`, which is requested if the graphics card has it (`UpscalerFeatures`). With Vulkan it is slow: on an RX 6800 XT, about 5.5 ms at 1440p, in AMD's sample too ([issue 222](https://github.com/GPUOpen-LibrariesAndSDKs/FidelityFX-SDK/issues/222), open). That is why Automatic only uses it where there is FP8; on the rest it has to be chosen. On the RX 9070 XT the INT8 model cannot be forced, so it is not tested here.
- Only the exact file the mod is written for is loaded, by its SHA-256: another one with the same name is ignored.

| File, in the game's `vectorius` folder | Source |
|---|---|
| `amd_fidelityfx_upscaler_vk.dll` (FSR SDK 2.4.0) | [GPUOpen-LibrariesAndSDKs/FidelityFX-SDK](https://github.com/GPUOpen-LibrariesAndSDKs/FidelityFX-SDK/blob/v2.4.0/Kits/FidelityFX/signedbin/amd_fidelityfx_upscaler_vk.dll) |
| `libxess.dll` (XeSS SDK 3.0.2) | [intel/xess](https://github.com/intel/xess/blob/v3.0.2/bin/libxess.dll) |
| `nvngx_dlss.dll` (DLSS SDK 310.9.16) | [NVIDIA/DLSS](https://github.com/NVIDIA/DLSS/blob/v310.9.16/lib/Windows_x86_64/rel/nvngx_dlss.dll) |
| `amd_fidelityfx_framegeneration_vk.dll` (generation, FSR SDK 2.4.0) | [GPUOpen-LibrariesAndSDKs/FidelityFX-SDK](https://github.com/GPUOpen-LibrariesAndSDKs/FidelityFX-SDK/blob/v2.4.0/Kits/FidelityFX/signedbin/amd_fidelityfx_framegeneration_vk.dll) |
| `libxess_fg.dll` and `libxell.dll` (generation, XeSS SDK 3.0.2) | [intel/xess](https://github.com/intel/xess/blob/v3.0.2/bin/libxess_fg.dll) |
| `nvngx_dlssg.dll` (generation, DLSS SDK 310.9.16) | [NVIDIA/DLSS](https://github.com/NVIDIA/DLSS/blob/v310.9.16/lib/Windows_x86_64/rel/nvngx_dlssg.dll) |

- **DLSS**: NVIDIA only provides its interface for linking against it, so `native/dlss` turns it into functions that Java can call (`build.bat`). That bridge (`src/dlss`) carries NVIDIA code inside, which its license allows to be distributed already compiled as part of an application, but not on its own. It goes in the 26.4 jar, but not in the repository ([dlss.md](dlss.md)); it is only loaded with an NVIDIA graphics card. The DLSS library itself does not go in: the player downloads it.
- **Sharpness** (`Sharpening`): the FSR 1 filter (RCAS), the same one for all. It comes at 50%. The picture of the Vectorius upscaler is already sharp, so its strength is also multiplied by the square of the setting: at 50% it is a quarter of that of the others, and at 100% the same.
- **Starting over** (`Upscaler.startOver`): when the Vectorius settings, the video settings, the shader, the resource packs or the dimension change, everything accumulated is thrown away. It also starts over, in `CameraHistory`, when the camera suddenly advances more than 2 blocks in one frame and more than triple what it did in the previous one (teleport, respawn, switch to third person), or more than 32 in any case; flying fast accelerates little by little and does not count. Iris also kept the full-size depth if the shader was loaded outside drawing, and the world disappeared (`RenderTargetsMixin`).

A pack that calls its TAA something else will have two filters at once and will look blurry: it has to be turned off by hand.

Earlier measurement, with less control (the world kept running and the reference was not averaged in linear light), which is useful for comparing shaders with each other. Similarity to the same picture drawn with four times more pixels, in dB (higher is better), with the camera still / in motion, at 1920×1080 on 26.4. The top third is not counted, because the clouds advance between one picture and another. "No upscaling" is the game without upscaling, with the pack's antialiasing.

| | No upscaling | FSR Quality | FSR Performance | Vectorius Quality |
|---|---|---|---|---|
| Vanilla | 29.1 / 29.1 | 31.8 / 29.9 | 30.5 / 28.7 | 32.5 / 28.5 |
| Complementary Reimagined | 29.6 / 30.0 | 32.4 / 29.8 | 32.0 / 28.8 | 33.0 / 29.3 |
| Complementary Unbound | 29.1 / 29.5 | 31.8 / 29.4 | 31.5 / 28.5 | 32.5 / 28.8 |
| BSL | 33.8 / 30.3 | 34.0 / 31.5 | 33.4 / 30.6 | 34.5 / 30.5 |
| Photon | 29.6 / 29.1 | 30.4 / 28.3 | 29.7 / 27.0 | 31.6 / 28.2 |
| Bliss | 32.7 / 31.2 | 32.6 / 31.2 | 31.9 / 30.0 | 33.5 / 31.1 |
| Solas | 31.4 / 31.2 | 32.8 / 30.7 | 31.7 / 29.2 | 33.2 / 29.9 |
| Rethinking Voxels | 28.3 / 28.5 | 30.8 / 28.5 | 30.1 / 27.3 | 31.5 / 27.9 |

Milliseconds per frame at 3840×2160 (RX 9070 XT, 26.4), in the scene built for the tests:

| | No upscaling | FSR Quality | FSR Performance | Vectorius Quality | Vectorius Performance |
|---|---|---|---|---|---|
| Rethinking Voxels | 10.5 | 7.1 | 5.6 | 5.8 | 4.3 |
| Bliss | 5.5 | 4.5 | 3.7 | 3.2 | 2.3 |
| Photon | 5.1 | 4.3 | 3.6 | 3.0 | 2.2 |
| Complementary Unbound | 4.7 | 3.9 | 3.3 | 2.7 | 2.0 |

The same on [Minecraft Benchmark v3](https://www.planetminecraft.com/project/minecraft-benchmark-v3/), a map for 1.14 converted to 26.4 with the official server (`--forceUpgrade`), at its sign "Stand and look this way", with 16 chunks, the packs as they come, Sodium and Iris (2026-12-26, one run of each, median of 3 seconds). Without upscaling it was measured at the beginning and at the end:

| | No upscaling | FSR 4 Quality | FSR 4 Performance | Vectorius Quality | Vectorius Performance |
|---|---|---|---|---|---|
| Rethinking Voxels | 24.7 / 36.1 | 15.8 | 12.4 | 14.1 | 11.0 |
| Bliss | 8.0 / 7.9 | 6.2 | 6.0 | 5.2 | 5.9 |
| Photon | 8.0 / 7.4 | 6.1 | 6.3 | 5.0 | 6.1 |
| Complementary Unbound | 7.9 / 7.7 | 5.7 | 4.9 | 4.3 | 4.6 |
| BSL | 6.6 / 6.4 | 5.9 | 6.3 | 5.2 | 6.3 |
| Without shaders | 2.4 / 2.2 | 3.0 | 2.8 | 2.5 | 2.3 |

- The map has about a thousand animals and preparing each frame takes the processor 3 to 5 ms, so in Performance the graphics card is no longer the limit and nothing is gained over Quality, except with Rethinking Voxels.
- The 36.1 ms of Rethinking Voxels were not repeated: in another run it gave 25.0 at the beginning and 24.3 at the end.
- To repeat it: `-Pupscale -Pspeed -Pmap=C:/path/world -Pways=native,fsr-quality,own-quality,native-again`, with the world already converted. `-Pview=x,y,z,yaw,pitch` looks from another place.
- **When a library cannot start** (`upscale/Retry`): turning the upscaler on reloads the pack, and for a moment the pictures of before and those of now are both in memory. With Rethinking Voxels at 4K that goes from 8 to some 14 of the 16 GB, and FSR may not fit. The Vectorius upscaler is used meanwhile, and FSR is tried again after 3 seconds and after 6 more. Frame generation does the same.
- Reloading the pack leaves more memory in use, also without upscaling: with that pack, from 7.9 to 11.5 GB after four reloads, where it stays.

All of them with all the qualities, at 1920×1080, on 26.4 and with the default sharpness (`-Pcompare` and `tools/quality.py`). The world is frozen, the torches and the shader clock too, so between two pictures only who draws them changes. Each cell is the [FLIP](https://github.com/NVlabs/flip) error from 0 to 100 (**lower is better**), still after 90 frames / in motion (slow walk, fast 16-frame turn at 0.75° and the same downwards), and the dB in motion (higher is better).

The reference is the sum in linear light of 16 pictures of the game shifted by a fraction of a pixel, with the textures as sharp as that allows: what there really is inside each pixel. A picture with four times more pixels is 2.0 away from it.

**Vanilla, daytime** (no upscaling: 2.7 / 2.7 · 30.8 dB)

| | Native | Quality | Balanced | Performance | Ultra Performance |
|---|---|---|---|---|---|
| FSR 4 | 2.2 / 2.5 · 35.3 dB | 2.3 / 2.9 · 33.1 dB | 2.6 / 3.2 · 32.4 dB | 3.0 / 3.6 · 31.9 dB | 4.7 / 5.4 · 29.6 dB |
| FSR 3.1 | 2.8 / 2.6 · 34.5 dB | 3.6 / 3.1 · 32.4 dB | 4.0 / 3.6 · 31.7 dB | 4.5 / 4.2 · 31.0 dB | 6.0 / 6.3 · 28.2 dB |
| XeSS | 2.4 / 2.9 · 34.3 dB | 2.5 / 3.4 · 32.4 dB | 2.7 / 3.8 · 31.7 dB | 3.1 / 4.4 · 30.9 dB | 4.8 / 5.8 · 29.2 dB |
| Vectorius | 1.3 / 2.1 · 34.7 dB | 1.7 / 2.5 · 32.3 dB | 1.9 / 2.8 · 31.8 dB | 2.3 / 3.2 · 31.3 dB | 3.5 / 4.6 · 29.6 dB |
| FSR 1 | 3.6 / 3.6 · 30.3 dB | 4.3 / 4.3 · 29.2 dB | 4.8 / 4.8 · 28.5 dB | 5.6 / 5.6 · 27.9 dB | 8.0 / 8.0 · 25.6 dB |

**Vanilla, night with lights and lava** (no upscaling: 1.5 / 1.5 · 40.2 dB)

| | Native | Quality | Balanced | Performance | Ultra Performance |
|---|---|---|---|---|---|
| FSR 4 | 1.2 / 1.3 · 42.8 dB | 1.2 / 1.6 · 40.4 dB | 1.4 / 1.9 · 38.9 dB | 1.7 / 2.2 · 38.1 dB | 3.0 / 3.6 · 35.3 dB |
| FSR 3.1 | 1.9 / 1.6 · 42.8 dB | 2.2 / 1.8 · 40.0 dB | 2.4 / 2.2 · 38.9 dB | 2.8 / 2.6 · 37.9 dB | 3.7 / 4.0 · 34.9 dB |
| XeSS | 1.1 / 1.3 · 42.7 dB | 1.1 / 1.5 · 41.0 dB | 1.3 / 1.8 · 40.0 dB | 1.5 / 2.1 · 39.2 dB | 2.4 / 3.0 · 37.2 dB |
| Vectorius | 1.4 / 1.5 · 42.2 dB | 1.2 / 1.7 · 39.9 dB | 1.5 / 1.9 · 38.9 dB | 1.8 / 2.3 · 38.0 dB | 3.0 / 3.8 · 35.4 dB |
| FSR 1 | 2.2 / 2.2 · 38.0 dB | 2.4 / 2.4 · 37.0 dB | 2.6 / 2.6 · 36.2 dB | 3.1 / 3.1 · 35.7 dB | 4.8 / 4.8 · 32.8 dB |

**Normal world, seed 42 (`-Pnatural=42`): river, hill and trees** (no upscaling: 2.0 / 2.0 · 32.9 dB)

| | Native | Quality | Balanced | Performance | Ultra Performance |
|---|---|---|---|---|---|
| FSR 4 | 1.7 / 1.9 · 37.3 dB | 1.8 / 2.2 · 35.3 dB | 2.0 / 2.5 · 34.8 dB | 2.4 / 2.9 · 34.0 dB | 3.7 / 4.3 · 31.7 dB |
| FSR 3.1 | 2.4 / 2.1 · 36.7 dB | 3.0 / 2.5 · 34.7 dB | 3.3 / 2.9 · 33.9 dB | 3.8 / 3.4 · 33.2 dB | 4.7 / 4.9 · 31.0 dB |
| XeSS | 1.7 / 2.1 · 36.5 dB | 1.8 / 2.5 · 34.9 dB | 2.0 / 2.8 · 34.3 dB | 2.3 / 3.2 · 33.5 dB | 3.3 / 4.3 · 31.9 dB |
| Vectorius | 1.1 / 1.8 · 36.9 dB | 1.5 / 2.3 · 34.8 dB | 1.7 / 2.6 · 34.2 dB | 2.1 / 2.9 · 33.5 dB | 3.1 / 4.1 · 31.9 dB |
| FSR 1 | 2.8 / 2.8 · 32.3 dB | 3.2 / 3.2 · 31.7 dB | 3.5 / 3.5 · 31.3 dB | 4.0 / 4.0 · 30.7 dB | 5.9 / 5.9 · 29.1 dB |

The rows of Vectorius by day and in the normal world are those of its upscaler since it corrects its picture (see "The upscaler of Vectorius"), measured later with FSR 4 as control: 2.3 / 2.9 and 1.9 / 2.4 in Quality. The night row is still the old one, because that scene no longer measures the same: in the new session FSR 4 gave 1.8 / 2.5 · 35.2 dB in Quality and 2.4 / 3.2 · 33.5 dB in Performance, and Vectorius 1.5 / 2.3 · 34.9 dB and 2.1 / 3.0 · 33.3 dB.

With the camera still and mobs crossing in front of it, in Quality (day / night / normal world, in dB), before that change: FSR 4 37.2 / 43.1 / 38.8, XeSS 35.8 / 43.1 / 37.4, Vectorius 35.4 / 39.4 / 36.8 and FSR 3.1 35.1 / 41.7 / 37.4.

The built scene exaggerates the errors against the sky, because it has a wall of ladders in front; that is why a normal world is measured too.

**The upscaler of Vectorius** (`BuiltInUpscaler`)

1. `temporal_expected`, at the size of the small picture: what each pixel just drawn says that the picture so far did not, that is, its light minus the one that was expected in that very spot. If the depth of the last frame says that something was hiding it, nothing was expected.
2. `temporal_upscale`, at the size of the screen: brings the picture so far to its new place and adds those corrections, instead of blending in the pixels themselves, which blurs.
3. `temporal_present`: to the numbers of the screen.

- **Change or detail**: detail smaller than a pixel surprises both ways from one pixel to the next, but a shadow or a light that changed surprises all of them the same way. That is how what was left behind is thrown away without throwing away detail. Edges that fall in another place between two pixels can look like that too, so eight pixels a bit further away have to agree. Changes too small to be thrown away only shorten the memory.
- **Edges of what moves**: there, half of the pixels around belong to something that moves another way, and what they say is about another place, so it is left out. Little of what is seen there is remembered, because in the next frame it may be what was behind.
- **Half floats**: the RX 9070 XT cuts what does not fit in them instead of rounding it. In a picture that is fed back every frame, that made it up to half a step of 255 darker, so the shader rounds by itself.
- **Light curve**: the powers of sRGB are replaced by a cubic, and the way back is made exact with two steps of Newton. With only an approximate way back the picture drifts.

Error without sharpness in Quality, still / walking / turning / mobs crossing (0 to 100, one run each; the old one from the same scene in another run):

| | Before | Now | FSR 4 |
|---|---|---|---|
| Vanilla, daytime | 2.5 / 3.9 / 3.1 / 3.8 | 1.7 / 2.6 / 2.4 / 1.9 | 2.6 / 3.2 / 3.0 / 2.8 |
| BSL | 4.0 / 4.8 / 4.4 / 7.0 | 3.0 / 4.1 / 4.0 / 3.6 | 3.9 / 4.5 / 4.2 / 4.4 |
| Complementary Reimagined | 4.1 / 5.1 / 4.7 / 5.7 | 3.2 / 4.6 / 4.3 / 3.9 | 4.1 / 4.8 / 4.6 / 4.6 |
| Photon | 7.3 / 8.3 / 8.0 / 10.1 | 6.8 / 8.1 / 7.8 / 8.5 | 7.3 / 8.2 / 7.9 / 8.6 |

In dB, which only counts how far each number is, FSR 4 is still ahead: by 0 to 1.1 with the camera still, 0.4 to 1.1 in motion and 0.4 to 1.5 with mobs crossing. The old figures of Reimagined and Photon were worked out from the same frames outside the game, and their new ones are from before the edges of what moves were looked after (below), like the tables above.

The column of mobs crossing is the mean of the whole screen, and most of it stands still. Only in the strip that they cross, FSR 4 is still ahead, although the trail of dirty specks behind them is gone. Error, pixels with an error above 30 and dB there:

| | Old upscaler | Corrects its picture | And looks after the edges | FSR 4 |
|---|---|---|---|---|
| BSL | 20.2 · 28.80% · 27.2 dB | 9.1 · 2.46% · 31.3 dB | 7.3 · 0.46% · 33.8 dB | 6.7 · 0.23% · 35.3 dB |
| Vanilla, daytime | 11.5 · 8.49% · 30.0 dB | 5.8 · 1.11% · 32.4 dB | 4.4 · 0.17% · 34.5 dB | 4.6 · 0.10% · 34.9 dB |

Tried and left out: more exact interpolation of the past, which makes edges ring; averaging longer in motion, which blurs; lowering the correction where it looks like noise; reading five pixels instead of nine, which is 15% cheaper but loses 0.7 dB; and allowing for the camera moving away when looking for what was hidden, which changes nothing worth it.

**The pack's antialiasing against ours at native size** (`-Pways=taa`; error still / in motion; all without the pack's vignette, with `-PshaderOptions=VIGNETTE=false` or `VIGNETTE_R=false`)

| | The pack's | None | FSR 4 | FSR 3.1 | XeSS | Vectorius | XeSS in Quality |
|---|---|---|---|---|---|---|---|
| Complementary Reimagined | 5.5 / 4.8 | 4.8 / 4.8 | 3.5 / 4.0 | 4.5 / 4.1 | 3.2 / 4.0 | 3.8 / 3.8 | 3.8 / 4.9 |
| Complementary Unbound | 5.4 / 4.9 | 4.8 / 4.8 | 3.3 / 3.9 | 4.5 / 4.0 | 3.2 / 3.9 | 3.7 / 3.8 | 4.0 / 4.9 |
| BSL | 3.7 / 4.4 | 4.3 / 4.3 | 3.1 / 3.6 | 4.1 / 3.7 | 2.7 / 3.4 | 3.4 / 3.6 | 3.3 / 4.2 |
| Photon | 8.8 / 8.6 | 8.9 / 9.0 | 7.1 / 7.9 | 7.9 / 8.1 | 7.3 / 8.1 | 7.4 / 7.7 | 7.7 / 8.7 |
| Bliss | 4.1 / 5.9 | 5.2 / 6.5 | 3.3 / 5.6 | 4.4 / 5.8 | 3.1 / 5.5 | 3.5 / 5.9 | 5.1 / 6.8 |
| Solas | 3.8 / 4.0 | 4.9 / 4.9 | 3.4 / 4.1 | 4.7 / 4.1 | 3.3 / 3.9 | 3.6 / 3.9 | 4.0 / 4.9 |
| Rethinking Voxels | 8.1 / 6.1 | 6.8 / 6.4 | 4.4 / 5.1 | 5.2 / 5.1 | 4.2 / 5.3 | 4.6 / 4.7 | 4.5 / 5.9 |

- **Without shaders** the game has no antialiasing, and at native size all the temporal ones match or improve it almost always. In Quality, with 44% of the pixels, FSR 4, XeSS and Vectorius are more faithful with the camera still and somewhat less in motion. Overall, FSR 4 is the best by day and in a normal world, and XeSS is a little ahead at night.
- **With shaders** XeSS Native beats the antialiasing of the seven packs, still and in motion, and Vectorius does too, although in Bliss it ties in motion. FSR 4 beats all of them except in Solas in motion, where it comes out equal. FSR 3.1 wins in motion in six, but still it loses in BSL, Bliss and Solas. Between FSR 4, XeSS and Vectorius there are a few tenths, and the order changes with the pack. These figures of Vectorius are from before it corrected its picture; since then, at native size and without sharpness, BSL gives 2.2 / 3.1 (3.0 / 3.3 FSR 4) and, with mobs crossing in front, 2.9 instead of 5.5 (3.4 FSR 4).
- **Lights**: in Quality, the brightness of the brightest 2% of the picture stays between 98 and 100% of the real one.
- **Linear light** (`LinearLight`): AMD and Intel ask for the picture as light and not as the numbers of the screen (sRGB), which when mixed darken thin things against the sky. Converting it lowered the error in Quality and in motion from 3.9 to 3.1 in FSR 3.1, from 3.9 to 3.4 in XeSS and from 4.3 to 3.0 in Vectorius.
- **FSR 4 exposure** (`FsrUpscaler`): it blends frames by their logarithm, and with the exposure it computes by itself it darkened thin things against light ones, the more the stiller the camera. With a fixed exposure of 0.01 the error in Quality, by day, dropped from 4.5 / 3.6 to 2.3 / 2.9. Pre-exposure alone does not work at all sizes: in Native and in Performance the automatic one cancels it. With 0.03 it flickers somewhat less and measures up to 1 dB more in motion in the low qualities, in exchange for more error with the camera still. To FSR 3.1 it makes almost no difference.
- **FSR 4 edge**: with its own exposure it darkened the last rows of the screen when moving if the height is not a multiple of 16, such as 1080. It is fixed by asking it for a maximum size rounded to 16; that of each frame is still the real one.
- **Pack vignette**: BSL and Photon darken the corners before the upscaler receives the picture, and so do Complementary and Rethinking Voxels. It is stuck to the screen and the vectors are not, so when moving it is dragged along. In BSL, turning it off lowers the error in motion at native size from 6.6 to 3.6 in Vectorius, from 4.8 to 3.6 in FSR 4 and from 3.8 to 3.4 in XeSS. It is turned off while upscaling; it is not painted again afterwards because each pack computes it in its own way, and some before the final color adjustment.
- **Pack sharpening**: with the sun ahead, in Quality and in motion, removing it in Photon lowers the error from 8.0 to 7.3 in FSR 4, from 7.7 to 7.1 in XeSS and from 7.8 to 7.2 in Vectorius, and the flicker with the camera still by between 25 and 35%. In Reimagined it barely changes (from 4.5 to 4.4 in FSR 4). It was not measured in Unbound, Rethinking Voxels or Bliss.
- **Other pack effects that come before upscaling** and are left as they are: light rays (BSL, Reimagined) and chromatic aberration (BSL) make nothing worse; the Solas lens flare drags a little when turning with the sun in view (from 4.3 to 4.7 in Vectorius, 0.1 in FSR 4 and XeSS). Motion blur and depth of field (Photon, BSL, Reimagined), compared with the same shot with 4 times more pixels and the same effect, give in motion the same error or less than without them. Aberration, blur and depth of field come turned off in the seven packs.
- **Eclipse** (`Unstable` branch, e89e6c6eda24), FSR 4 in Quality, day, error still / when moving / when turning: 6.2 / 5.6 / 5.4, against 6.5 / 7.3 / 6.8 for its own TAA at native size. With 3D grass, 5.4 / 6.9 / 6.6 against 9.1 / 10.5 / 9.6; before tracking it and moving it with the jitter they were 9.3 / 8.3 / 8.1 and the blades came out cut.
- **Eclipse's optional effects**, all off from the factory and painted before upscaling. No problems: fisheye (with its default strength, 0.2), chromatic aberration, motion blur, fewer colors and aerochrome. The grain almost disappears, because the upscaler takes it for noise. They do not fit: pixelation, which below Native comes out with grids and mixed blocks; the guide lines, which leave copies when turning; and depth of field, which measures in pixels and blurs more the lower the resolution. They are not turned off by themselves: whoever turns them on wants them.
- **XeSS as HDR** with exposure 0.1 improves by day (2.3 / 3.2 in Quality), but gets worse at night and in a normal world: it stays as LDR.
- **Sharpness**: from 30 to 70% changes little, 50% is the best or ties in all of them, and at 100% the error rises a lot. The same filter is used for all, because the one FSR brings darkened smooth areas like the sky a little.
- **FSR 3.1 constants** (`ffxConfigure`): four were tried. Three change nothing in these shots and `fVelocityFactor` at 0 makes it worse, so AMD's ones stay.
- **Textures**: the level the quality asks for minus one. Between 0 and −1.5 extra it barely changes; without adjusting anything it is worse.
- **Signs** (`-Pways=signs`): inverting only the X or only the Y of the jitter worsens the edges in all of them, and without vectors the error in motion is multiplied by between 1.4 (FSR 4) and 5.
- **Teleports** (`-Pways=jump`): after jumping 20 blocks, the first XeSS frame went from an error of 10.9 to 4.9 and that of Vectorius from 13.1 to 4.7 by starting over (measured before moving to linear light, like the signs).

In Quality at 4K they add 1.7 ms per frame (FSR 4), 1.4 (XeSS), 0.7 (FSR 3.1), 0.5 (Vectorius) and almost nothing (FSR 1). Linear light accounts for about 0.2 ms of that.

Eclipse at 1440p in a normal world: 5.1 ms without upscaling, 3.9 with FSR 4 in Quality and 3.3 in Performance. With 3D grass, 6.9, 5.6 and 4.8; tracking the blades adds no noticeable cost.

There are packs with a cost that does not depend on the resolution, and there little is gained. Rethinking Voxels in Ultra, at 1440p in a normal world (`-Pspeed -Psize=2560x1440 -Pnatural=42`): 17.7 ms without upscaling, 12.8 with FSR 4 in Performance and 12.2 with Vectorius. Drawn directly at 720p it is 12.1, so no pass is left at full size by mistake. The expense is "Voxel Volume Size" (`VX_VOL_SIZE`): from 2 to 1 it drops to 12.6 without upscaling and to 7.3 with Vectorius in Performance; shadows hardly count, and neither does "SDF Update Interval" (from 2 to 20): 0.3 ms.

FSR 4 costs around 1.7 ms at 4K and 0.3 ms at 1080p. If the frame already takes less than that, as in vanilla, nothing is gained.

Limits:

- **Moving shadows**: the still ground under a shadow carries the vector of the ground, as in any game, and it is the upscaler that has to notice the change of light. With the sun at about 50 times its speed (`-Pshadows`) the picture ends up 38–39 dB from the settled one in Reimagined, and 41 without upscaling: the edge of the shadow drags a little. Marking those changes in the reactive mask made everything else worse by 2–4 dB. The upscaler of Vectorius drags them more since it corrects its picture, because it remembers for longer: 37.2 and 37.8 dB in two runs, against 39.0 in both before. Looking after the edges of what moves did not change that (37.2 dB).
- **Fog**: it carries no vectors of its own; it is seen with those of what is behind.
- **Before bloom**: AMD recommends upscaling before bloom and tonemapping. With shaders that happens inside each pack, so it is done afterwards.
- Iris's color space is only tested in sRGB.

## Latency

When the graphics card is the slow one, or with VSync, the game reads the mouse for frames that then wait in a queue. "Reduce Latency" (`latency/LowLatency`) waits before reading it, so almost the same frames come out with something more recent. It replaces the driver's equivalent option and touches neither the vectors nor the picture.

| Mode | Where | What it does |
|---|---|---|
| Automatic (default) | all | The one of Vectorius |
| Vectorius (`SyncPacer`) | any graphics card, OpenGL and Vulkan | With VSync it follows the refresh of the monitor (`RefreshClock`) and reads the mouse just in time for the next one; without it, it keeps the queue almost empty. It costs no FPS |
| [LatencyFleX](https://github.com/ishitatsuyuki/LatencyFleX) | any graphics card, OpenGL and Vulkan | Tatsuyuki Ishi's algorithm ported to Java (Apache 2.0, `licenses/LatencyFleX.txt`). The one that reduces the most without VSync; it costs 1–5% of FPS, and 8% above 1000 FPS |
| [LatencyFleX 2](https://github.com/ishitatsuyuki/latencyflex2) | any graphics card, OpenGL and Vulkan | Its successor, which the author left in development. Reduces less and costs no FPS, but does not see the VSync queue |
| Anti-Lag 2 | compatible Radeon, Vulkan | `VK_AMD_anti_lag`, from AMD's driver |
| Reflex | GeForce, Vulkan | `VK_NV_low_latency2`, from NVIDIA's driver. **Untested on any NVIDIA**; Automatic does not use it |

What was measured (`-Platency`, RX 9070 XT, 144 Hz monitor, 4K without upscaling), in ms from when the mouse is read until the graphics card finishes the picture. Whatever the monitor takes is extra:

| | Off | Anti-Lag 2 | LatencyFleX | LatencyFleX 2 |
|---|---|---|---|---|
| 26.4 Unbound, about 198 FPS (two runs) | 8.3–9.6 | 7.3 | 7.0–7.1 | 7.1–8.6 |
| 26.4 Photon, about 167 FPS | 9.7 | 8.5 | 8.2 | 8.1 |
| 26.3 OpenGL Reimagined, about 211 FPS | 9.4 | – | 6.7 | 8.2 |
| 26.4 Unbound with VSync | 12.2 | 11.8 | 7.6 | 12.2 |
| 26.4 Unbound at 1080p with VSync | 12.2 | – | 5.4 | 12.2 |
| 26.3 Vulkan without shaders, with VSync (two runs) | 12.9–13.1 | 12.8 | 2.7–3.8 | 13.1 |

The mode of Vectorius came later and was measured apart, with Unbound on 26.4 (latency · FPS · how uneven the frames are, the mean difference between one and the next):

| | Off | Vectorius | LatencyFleX |
|---|---|---|---|
| 4K | 9.4 ms · 201 · 0.09 ms | 7.6 ms · 201 · 0.07 ms | 6.9 ms · 196 · 0.30 ms |
| 4K with VSync | 12.2 ms · 144 · 0.17 ms | 7.0 ms · 144 · 0.26 ms | 7.8 ms · 144 · 0.56 ms |
| 1080p with VSync | 12.2 ms · 144 · 0.11 ms | 3.4 ms · 144 · 0.87 ms | 5.3 ms · 143 · 0.65 ms |

It has only been tested on a 144 Hz monitor, without variable refresh rate and on Windows.

- **The clock of the card**: Vulkan has a function to compare it with that of the processor, and AMD's driver can answer with an error of several milliseconds, always the same (6 ms on the development machine after some time on). Version 0.1.0 trusted it: without VSync, the automatic mode then waited too much and the FPS were halved (105 instead of 201). Now that error is measured on starting, by sending the card something that does nothing (`FrameClock`), and again if a frame seems to finish before it was sent or after now.
- With an FPS limit that the graphics card meets with room to spare there is no queue, and no mode changes anything. Nor with BSL and FSR 4 in Performance (3.5 ms at 1440p, about 500 FPS).
- **Anti-Lag 2 is not the automatic one**: it does not improve on LatencyFleX 2 and, in one of the tests, the graphics card stopped responding and the game crashed right when changing from Anti-Lag 2 to another mode. Since then it waits for the graphics card to finish before turning it off, and it has not happened again in about 40 changes; but it did not happen again either in another 30 without that fix, so the cause is not proven.
- **XeLL** (Intel) only works together with XeSS frame generation, which requires it: while that is on it replaces the chosen mode. On its own it is not available: it only exists for DirectX 12.
- With 26.4's DirectX presentation ("preferDXGIPresent") none of this is tested.
- The game drops by itself to 30 FPS after a minute without touching anything: when measuring, that option has to be removed.

## Frame generation

It shows another picture between every two of the game (`frames`). You choose who makes it: Vectorius, FSR 4, FSR 3.1, XeSS or DLSS. All of them start from the same vectors and depth (`FrameMotion`). Off by default. It does not raise the game's FPS and adds latency: half a frame, plus what generating costs. If the chosen one cannot work, the Vectorius one is used and the panel says which one is working. With the game paused nothing is generated.

| | Needs | Who shows it |
|---|---|---|
| Vectorius (`Interpolator`) | Vulkan | Vectorius |
| FSR 4.0.2 and FSR 3.1.6 (`FsrGenerator`) | Windows, its file; FSR 4, a Radeon RX 9000 and Windows 11 | Vectorius |
| DLSS (`DlssGenerator`) | Windows, RTX 40 or later, Minecraft 26.4, its file and a restart | Vectorius |
| XeSS (`XessDisplay`) | Windows, its two files and Visual C++ Redistributable 14.40 or later; Intel limits other brands to one picture per frame | The library itself |

- **FSR**: with AMD's library and without its swapchain. AMD recommends using it, but ours already paces the frames and lets the interface be drawn on top without touching it. Since the game's pictures are upside down, the camera's "up" is given to it inverted: without that, FSR 4 gets much worse.
- **XeSS**: it only exists for DirectX 12 and takes over the window. Vulkan leaves the picture, the depth and the vectors in shared textures (`SharedImage`, `DirectX`), and its swapchain shows them. It separates the interface by comparing the picture with it and without it. The vectors go at 1/1.5 of the size and without dilation, as Intel asks; larger ones take longer and do not improve.
- **DLSS**: the same bridge as the upscaler (`native/dlss`, `Dlss`). One picture per frame; the 3 and 4 of the RTX 50 are not there.

**Vectorius's own picture** (`frames/Interpolator`)
1. `frame_motion` puts together the vector and depth of each pixel of the screen, and dilates by one pixel what is in front, so that smoothed edges travel with their object. The hand, which without shaders is drawn after upscaling, is added separately (`object_motion`, `frame_hand`).
2. `frame_scatter` places each thing halfway, with a depth test: one point for every four pixels. It is done from this frame and from the previous one; what this one hides carries on as it was going, and what is still is repositioned with the camera.
3. `frame_middle` finds for each pixel what really passes through there, checking it at full size, and blends the two frames in linear light, or uses only one where the other had it hidden or off screen.
4. The interface is drawn again over the generated picture (`GuiRendererMixin`), so it is not distorted and leaves no trail.

**Showing it on time** (`frames/Presenter`, `frames/Pacing`): the game leaves each frame and its generated one in its own images and carries on. A separate thread waits for the graphics card to finish, shows the generated one and, half a frame later, the game's one. It does this through the card's compute queue: through the graphics queue it would have to wait for the next one to be drawn. If the game alone already reaches the Hz of the screen, it generates nothing; and if it is the screen that holds things back, the game starts each frame later so that it does not age in the queue. After a slow stretch it takes up to 2 or 3 seconds to stop holding the game: letting go sooner made frames age when it is the screen that is slow.

Quality: the game also draws the intermediate moment, and that is the reference (`-Pmiddle` and `tools/middle.py`, 1920×1080, FLIP ×1000, lower is better). "Nothing" is carrying on seeing the previous frame.

| | Still | Walking | Turning | Pitching | Mobs crossing | Running and turning |
|---|---|---|---|---|---|---|
| Vanilla without upscaling: generated / nothing | 0 / 0 | 28 / 146 | 26 / 166 | 31 / 182 | 2 / 11 | 34 / 204 |
| Vanilla with FSR 4 Quality | 11 / 7 | 28 / 142 | 27 / 163 | 27 / 176 | 13 / 17 | 34 / 200 |
| BSL with FSR 4 Quality | 14 / 11 | 40 / 153 | 37 / 182 | 38 / 209 | 22 / 24 | 47 / 237 |
| Rethinking Voxels Ultra, natural world, FSR 4 Quality | 16 / 12 | 28 / 72 | 24 / 94 | 24 / 131 | 22 / 26 | 35 / 138 |

With FSR, the still row is the noise of the upscaler itself: two consecutive pictures of its own are not equal either.

The four, in vanilla (1920×1080, same shots and measure), and what each one costs at 1440p with FSR 4 Quality as upscaler and without an FPS limit:

| | Walking | Turning | Pitching | Mobs crossing | Running and turning | Game FPS / shown | Generating |
|---|---|---|---|---|---|---|---|
| Nothing | 146 | 166 | 182 | 11 | 204 | 750 / 750 | – |
| Vectorius | 28 | 26 | 31 | 2.3 | 34 | 506 / 1012 | 0.41 ms |
| FSR 3.1.6 | 34 | 31 | 37 | 2.6 | 38 | 307 / 613 | 1.18 ms |
| FSR 4.0.2 | 33 | 31 | 38 | 3.5 | 39 | 373 / 746 | 1.16 ms |
| XeSS | 35 | 33 | 42 | 2.8 | 40 | 161–181 / 322–361 | about 4 ms, estimated |

The speeds of Vectorius and FSR 4 are with the way of showing frames that came after 0.1.0, which waits less; that of FSR 3.1 is from before. The rows of the first table with FSR 4 as upscaler are from before too: with Bliss, the change in the picture was not noticeable there.

At 4K with BSL, generating with FSR 4 costs 2.1 ms: AMD publishes 2.2 for this graphics card.

With BSL and with FSR 4 as upscaler the order is the same and the differences, smaller. The measure rewards what resembles the real instant in this scene; it does not say which one looks better in shadows and reflections, which have no vector. It cannot be measured with the hand, because its bobbing depends on the clock, so it was checked by eye: none leaves a trail on it or on the interface.

Speed and latency (`-Plive`, RX 9070 XT; latency from reading the mouse until handing the game's frame to the screen):

| | Without generating | Generating |
|---|---|---|
| Rethinking Voxels Ultra, 1440p, FSR 4 Native, Anti-Lag 2 | 100 FPS, 12.7 ms | 94 game FPS, 189 shown, 18.9 ms |
| Unbound, 4K, FSR 4 Quality, Anti-Lag 2 (without the automatic pause) | 211 FPS, 7.2 ms | 170 game FPS, 339 shown, 11.5 ms |

Limits:
- The integration is checked against the official guides (FSR SDK 2.4.0, XeSS SDK 3.0.2, DLSS SDK 310.9.16), and AMD's input checker gives no warnings. It has also been through the Vulkan validation layers (SDK 1.4.370.0, with synchronization and threads) and the DirectX 12 debug layer. What remains is not the mod's:
  - The shaders inside AMD's libraries (FSR 3.1 and 4) declare formats that do not match their textures, and those of FSR 4 an NVIDIA extension. The XeSS network reads an unsigned texture as signed, or the other way around. AMD graphics cards tolerate it.
  - Minecraft copies once with the old size when the window size changes, and does not destroy a timer when closing.
  - Iris queries the graphics card wrongly on startup. Under the layer it crashes, also without Vectorius, unless `VUID-VkPhysicalDeviceProperties2-sType-sType` is excepted.
  - To repeat it: `VK_LAYER_PATH` and `VK_INSTANCE_LAYERS=VK_LAYER_KHRONOS_validation` before Gradle, with `-Pnames`; and `-PdirectxCheck=folder` (plus `-PdirectxGpu`), which needs the Windows "Graphics Tools".
- XeSS makes the game wait with its own XeLL, and the FPS limit is still the game's, which waits before: Intel allows it, although it prefers its own.
- Only with Vulkan. With OpenGL it cannot be shown from another thread, and with "Prefer DXGI Present" on the game presents by another path.
- It needs a graphics card with a compute queue that can present. It is not tested on NVIDIA or on Intel.
- What has no vector is seen half in both places: moving shadows, reflections, new particles.
- What another mod draws outside the game's interface and after it only appears in the game's frames, and would flicker.
- With VSync the game stays at half the Hz of the screen, even if the graphics card can do more, and the generated ones fill it: 71 FPS and 143 shown at 144 Hz (in 0.1.0 it got stuck at 45 and 89). Latency until it is shown is 8 to 12 ms.

## Comparison with other mods

Measured on 2026-12-25 on 26.4 with Vulkan and an RX 9070 XT, with each mod without Vectorius loaded: 67% per side (FSR Reloaded and GGTU adjust a little, 65–71%), sharpness at 0 in all of them and the best upscaler of each one on that graphics card. FLIP error from 0 to 100 against the ideal picture, still / in motion (lower is better), and ms per frame at 4K:

| | Normal world, no shaders | BSL Ultra | Mobs crossing, BSL Ultra | 4K with BSL Ultra |
|---|---|---|---|---|
| Without upscaling | 2.2 / 2.2 | 3.7 / 4.3 | 4.9 | 3.71 |
| Vectorius, FSR 4 | 2.3 / 2.7 | 3.9 / 4.3 | 4.4 | 4.10 |
| Vectorius, FSR 4 in Performance | – | 4.8 / 5.2 | 5.4 | 3.55 |
| Vectorius, Vectorius upscaler | 2.3 / 2.9 | 4.0 / 4.4 | 6.9 | 2.74 |
| [Salt's Anti-Aliasing](https://modrinth.com/mod/salts-anti-aliasing) 1.4, FSR 3 with its textures on automatic | 3.6 / 3.3 | 7.1 / 6.0 | 8.9 | 3.21 |
| [GGTU](https://modrinth.com/mod/ggtu) 1.2.6 | – | 7.3 / 6.1 | 9.0 | 2.48 |
| [FSRCraft](https://github.com/arijitkroy/FSR-Craft) 0.2.6-alpha, FSR 3.1 | – | 7.8 / 6.3 | 9.1 | 2.94 |
| [FSR Reloaded](https://modrinth.com/mod/fsr-reloaded) 2.2.4, FSR 4 | 4.8 / 4.0 | 7.7 / 6.8 | 8.5 | 3.66 |
| [PureScale](https://modrinth.com/mod/purescale) 1.4.0, FSR 3 | 5.2 / 6.7 | – | – | – |
| [Super Resolution](https://modrinth.com/mod/superresolution) 0.9.3-alpha.2, FSR 4 | does not upscale | does not upscale | – | same as without upscaling |

Latency (as in the previous section, 4K with Unbound, without VSync / with VSync at 144 Hz, in ms): with nothing 8.2 / 12.2; Vectorius on automatic 7.0 / 8.1; [Reflex AntiLag](https://modrinth.com/mod/reflex-antilag) on automatic (uses Anti-Lag 2) 7.5 / 11.5 and in its `SOFTWARE` mode 7.0 / **6.7**; [PolyReflex](https://modrinth.com/mod/polyreflex) 0.2.4 (Anti-Lag 2) 7.4 / 11.6. Reflex AntiLag's own mode, which aligns with the monitor's refresh, beats ours with VSync. A single run of each.

- Super Resolution, with Vulkan, only upscales if the pack brings its own file for it; none of the seven test packs does.
- In the normal world the water is not counted: its animation freezes on a different frame each time. GGTU forces the use of Sodium and the reference of that scene does not have it.
- With BSL all of them go without its vignette, which the reference does not have, and with `-Pcompare` the shader clock does not start: otherwise, its clouds end up in another place in each run and add error to all of them.
- FSRCraft (MIT, starts from [MCUpscaler](https://github.com/ConnRaus/MCUpscaler)) also generates frames on Vulkan: its own thread takes over the screen, shows the generated one and half a frame later the real one, and the interface is put on top. Its vectors come from the depth and from one box per mob.
- Our settings were tuned with this same kind of reference; those of the others were not.
- It is repeated with `-Pcompare -Prival=name -PmodFiles=C:/path/mod.jar -PrivalConfig=C:/folder -Pwithout=vectorius`.

## Usage

- Java 25 is needed to build it, with `JAVA_HOME` pointing to it.
- `./gradlew build` produces one jar per Minecraft version in `versions/<mc>/build/libs`. Each one works on Fabric and on NeoForge and brings everything, except the files of AMD, Intel and NVIDIA. DLSS is only in that of 26.4, and only if its [bridge](dlss.md) was built before.
- On NeoForge, Sodium, Iris and Distant Horizons have to be its own ones, not Fabric's. Each version of Distant Horizons only lets itself be opened on the exact Minecraft one: the 26.4 one does not start on 26.4.1.
- F8 opens the upscaling settings.
- F9 shows the vectors on screen: color is direction, gray is "did not move" and white is the reactive mask.
- Other mods read the texture with `dev.vectorius.api.VectoriusApi` (RG16F, `previousUv - currentUv`), and the reactive mask with `reactive()` (R8, from 0 to 1).

## Tests

`./gradlew test` checks the matrices and the modification of programs. `./gradlew runClientGameTest` opens the game, moves the camera and measures what share of the vectors lands on the correct surface of the previous frame:

```
./gradlew runClientGameTest -Pbackend=vulkan
./gradlew runClientGameTest -Pbackend=vulkan -Pbackend_26.3=opengl -Pmods=sodium,iris -Pshader=C:/path/pack.zip
```

The test demands 99.9% hits. The areas that were hidden in the previous frame are counted separately (maximum 1%), because no vector can be right there. As a control, the same vectors shifted by 2 pixels must fail.

The TAA of BSL, Bliss, Photon and Solas shifts the picture in every frame. To measure only the vectors it is turned off with `-PshaderOptions=TAA=false`.

The same test moves mobs, an item, animated blocks and particles, and demands 99.9% on them too. `-Pnoobjects` turns off their vectors: the test must fail (it stays at 83–88%).

The other scenes:

- `objects-gear`: mobs and players with armor and held items, next to 34 types of particle. The drawing animation of the particles is frozen here. `objects-gear-animated` leaves it active and only reports (99.70–99.86%).
- `glass` and `water`, still and in motion, with blocks and mobs behind. They compare the color error of always using the surface, always the background or the chosen vector.
- `hand`: the hand and its item.
- `clouds`: among the clouds, above them and with flat clouds, with the wind multiplied by 400 so that a wrong vector is noticeable. With `-Pnoclouds` the test must fail (it stays at 6–66%). At the horizon flat clouds measure less than a pixel and the test cannot judge them.
- `rain` and `snow`: what share of the pixels that change color ends up marked. 95% is demanded without shaders. With shaders only 50% of the rain is demanded, with the camera still and if more than 1% of the screen changes; snow only reports.
- `plants` and `waves` (with shaders only): plants, leaves, vines and water, with Iris's clock multiplied by 20 so that a wrong vector is noticeable. The terrain also writes which point of its texture each pixel shows, and the vector must lead to that same point in the previous frame, with half a pixel of margin. `-Pnowaving` is the control: it must fail.

| Shader | Plants and leaves | Water | Without tracking the motion |
|---|---|---|---|
| Complementary Reimagined and Unbound | 99.97–99.98% | 99.99–100% | 28–39% |
| Rethinking Voxels | 99.95–99.98% | 100% | 17–36% |
| BSL | 99.96–99.97% | 100% | 14–20% |
| Photon | 99.96–99.97% | 100% | 17–41% |
| Solas | 99.94–99.95% | does not move it | 24–38% |
| Bliss | 99.89–99.92% | does not move it | 15–17% |
| Eclipse, with 3D grass | 99.93–99.97% | does not move it | 14–16% |

With the upscaler on (`-Pupscaler=auto`) the seven give between 99.95 and 100% in these scenes, each one on one of the two versions.

The test demands 99.9% on all the terrain of these scenes and 99.8% on what moves. What fails are edges of leaves seen side-on. In a sample with Reimagined, Photon and Solas the vector there almost always matched (error under 0.1 pixels) the shader's own computation. What was hidden or is seen less than two pixels wide is counted separately (up to 4.5% of what moves).

| Spoiled pixels that end up marked (camera still – in motion) | Rain | Snow |
|---|---|---|
| Vanilla | 98–99% | 95–99.9% |
| Photon | 91 – 89% | 57 – 65% |
| Bliss | 95 – 92% | 89 – 93% |
| Rethinking Voxels | 86 – 87% | 99 – 90% |
| BSL | 68 – 84% | 99 – 96% |
| Complementary Reimagined and Unbound | 69–75 – 85–89% | 53–62 – 80–84% |
| Solas | 62 – 59% | 100 – 80% |

Except in Photon, the rain of the shaders is faint: with the camera still, visibly less than 0.6% of the screen changes with rain and around 1% at most with snow.

With the upscaler on, moving the picture by less than a pixel already changes the color of some pixels without it raining (1.5% of the screen; 7.7% with Sodium). The test measures that in dry weather and subtracts it.

`-Plods -Pmods=sodium,iris,distanthorizons` tests the LODs: it generates terrain, lowers the render distance and measures still, turning, flying and among the Distant Horizons clouds. It demands 99.9% on the distant terrain and on its clouds.

| Distant terrain, worst scene | 26.4 | 26.3 |
|---|---|---|
| Without shaders | 99.995% | 99.994% |
| Without shaders, with upscaler | 99.991% | 99.992% |
| The seven shaders, with upscaler | 99.991–99.995% | 99.989–99.995% |

Without vectors it stays at 12% when turning and at 50–65% when flying. The Distant Horizons clouds give 100%, not counting those that measure less than a pixel. `-Pnolods` is the control: the LODs get the sky vector and the test fails.

`-Ppainted -Pshader=...` tests the clouds of the shaders. It fails if the error goes over 0.3 pixels per frame and does not improve on what is obtained without tracking them; `-Pnoclouds` is its control.

If Iris disables the shader because something does not compile, all the tests fail.

`-Pscenes=sky` tests only the sky, `-Pscenes=waving` only plants and water, and `-Pscenes=ground` everything else.

The `-Pnoobjects` and `-Pshifted` controls stop at the first object scene, so they do not check these.

Complementary uses `-PshaderOptions=TAA_JITTER=0` and Rethinking Voxels `TAA_MODE=0`.

A shader can discard a fragment that does appear in the next frame. This happens, for example, when Rethinking Voxels checks the depth of the clouds while drawing particles.

If the four previous pixels show only farther background, the test demands that the vector reach the projected position within the rounding of RG16F. In addition, it looks for the expected depth in those same pixels of the two layers of unclipped geometry that it saved in the previous frame (margin of 0.01%). The result reports these hits as `geometry only`. Only the test saves those layers. A maximum of 0.5% is accepted.

`-Pshifted` is the control of that path: the vectors are coherent but shifted by 5 cm, and the test must fail (it stays at 72–77%).

- `-Pupscaler=auto -Pquality=quality` repeats the vector tests with the upscaler on; without that it is off. The window grows so that the world keeps its pixels.
- `-Pupscale` compares each upscaler with the picture of four times more pixels; `-Pways=native,fsr-quality` chooses which ones, and `-Pspeed` measures only the time at 4K.
- `-Pmiddle=off,fsr` saves the generated frames and the real ones of that moment for `tools/middle.py`; with `-Phand`, with the hand and the interface.
- `-Pgenerator=built_in,fsr,fsr3,xess` chooses who makes them in `-Pmiddle`, and only one in `-Plive`.
- `-Plive` shows them for real: how many, how regularly, the latency and whether it withstands changes of size, fullscreen, VSync and dimension. `-Pways=brief` only measures; `-Psize` and `-Pfull`, the size. Do not open another game at the same time.
- `-Pframes` turns on generation in the other tests.
- `-Pcompare` saves the pictures that `tools/quality.py` compares (it needs [`flip-evaluator`](https://github.com/NVlabs/flip)), and fails if two upscalers give exactly the same one; `-Pnight` does it at night, `-Pnatural=42` in a normal world with that seed, `-Pways=fsr4` (or `fsr3`, `xess`, `own`, `fsr1`) measures only that one, `-Pways=own-quality,fsr4-native` only those, `-Psharpness=0` without sharpening, and `-Pways=tune`, `sharpness`, `signs`, `jump` or `taa` test textures, sharpness, signs, teleports and the pack's antialiasing.
- `-Pusage` changes settings, window size, weather and dimension with the upscaler on.
- `-Pscale=72` uses a scale that belongs to no quality.
- `-Pmenu`, with `-Pmods=sodium` or `sodium,iris`, opens the page of Sodium's video settings and checks that it shows, changes and saves the same as F8.
- `-Platency=3840x2160,1920x1080@60,1920x1080@vsync` measures the latency and FPS of each mode in turns, at that size and with that limit. Do not open another game at the same time. `-Pways=off,latencyflex` chooses modes; `-Prounds` and `-Psettle`, how many times they take turns and how many ticks are waited after each change. The other tests run without reduction, except with `-PlowLatency=auto`.
- `-Prefresh` changes settings, shader, packs and dimension, and demands that turning the upscaler off and on does not improve the picture. With `-Pways=auto` or `-Pways=own` it tests only that one, to split it between two games.
- `-Pshadows`, with a shader, measures how much shadows drag. `-Psharpness=0.7` sets the sharpness of `-Pupscale`.
- `-Plibraries` gets the files of AMD and Intel from the menu, like a player. The other tests expect them in `.artifacts/libs`.
- `-Pslot=2` uses another game folder, to open several tests of the same version at once. With 32 GB of memory four fit.
- `-Pcontrol` repeats the route with the Vectorius passes off, to know whether a failure is someone else's.
- `-Pperf` measures the cost with hundreds of mobs, alternating Vectorius on and off; with `-Pscenes=plants` it measures the vegetation, which is compared by repeating with `-Pnoshadermotion`; with `-Pscenes=lods`, the distant terrain and the sky; `-Pjfr=C:/path/x.jfr` also saves a profile.
- `-Pscenes=effects` tests the scene of the mods table. It demands 99.8% on what moves and 99.9% on the rest.
- `-Pmods=a,b` installs Modrinth mods; the versions are in `versions/<mc>/test-mods.properties` and, those of NeoForge, in `neoforge/<mc>/test-mods.properties`. `-PmodFiles=C:/x.jar` adds those that are not there, and `-Ppacks=C:/a.zip,C:/b.zip` activates resource packs.
- `-Pbaseline` only opens the menu and a world; with `-Pwithout=vectorius` it does so without the mod.
- `-PtestJava` opens the game with another Java (25 or later).
- `-Pnohand` uses spectator mode.
- With nothing in front, all versions are opened at once. For just one it is enough to put its project in front: `:mc26.4:runClientGameTest` is the Fabric one and `:neo26.4:runClientGameTest` the NeoForge one, with the same options.
- The tests use Fabric's system ([`fabric-client-gametest-api`](https://modrinth.com/mod/fabric-api)). On NeoForge it does not exist, so `neoforge/neoforge.gradle` compiles it from its sources and `src/neoforge-gametest` provides what talks to the loader. It goes only in the tests, not in the jar.
- On NeoForge the tests remove its loading screen; `-PearlyScreen` keeps it.

## Structure

- `src/client`: common code. `src/fabric` and `src/neoforge`: how it starts on each loader and what answers `Loader`, which chooses when the game is opened. The classes specific to a loader carry its name (`FabricAccess`, `NeoForgeHudLayer`): when building it is checked that all the others come out identical compiled against both, and if not, there is no jar.
- `versions/<mc>/src`: only what changes between versions (`FullscreenPass`, `MovedQuadsPass`, `Readback`, some mixins), and inside, in `fabric` and `neoforge`, what also changes with the loader (`FabricHudLayer`, `NeoForgeHudLayer`).
- `neoforge/`: compiles and tests against NeoForge; its part ends up in the jar that `versions/<mc>` makes. `gradle/test-run.gradle`: the test options, common to both.
- `upscale`: resolution, jitter and all the upscalers.
- `native/dlss`: the bridge with NVIDIA's library.
- `latency`: measuring and reducing latency.
- `frames`: frame generation.
- `compat/iris`: optional integration with Iris.
- `compat/dh`: optional integration with Distant Horizons.

## Authorship and license

Copyright (c) 2026 diegus0504. If you use its code or its ideas, please cite Vectorius and its author (it is a request, not a condition of the license).

[MPL-2.0](../LICENSE), except for what [NOTICE.txt](../NOTICE.txt) says: FSR 1 (MIT), LatencyFleX (Apache 2.0) and `vectorius_dlss.dll`, which carries closed NVIDIA code.
