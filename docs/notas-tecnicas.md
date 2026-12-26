# Vectorius: notas técnicas

Mod de cliente (un solo jar para Fabric y NeoForge) que genera motion vectors de lo que dibuja Minecraft y los usa para reescalar la imagen: el mundo se dibuja con menos píxeles y se reconstruye al tamaño de la pantalla, con FSR, XeSS, DLSS o con un reescalador propio.

Regla del proyecto: si no hay vectores y jitter válidos, no se activa un upscaler temporal.

## Estado

| Contenido | Estado |
|---|---|
| Cámara, terreno y cielo | Hecho |
| Mano en primera persona, con y sin Iris (balanceo, golpes, objeto) | Hecho |
| Mobs, objetos, bloques con animación propia, pistones, bloques que caen, correas, equipo y objetos en la mano, partículas de tipo quad | Hecho |
| Cristal y agua, con lo que se ve detrás | Hecho: un vector por píxel, el de la superficie o el del fondo |
| Partículas que cambian de dibujo con la edad (humo, explosiones) | Hecho: vector y máscara reactiva |
| Nubes de vanilla | Hecho |
| Lluvia y nieve sin shaders | Hecho: máscara reactiva |
| Lluvia y nieve con shaders | Hecho: se sabe dónde caen; sus ondas y salpicaduras se buscan comparando imágenes |
| Nubes propias de los shaders | Hecho, aproximado: su altura y su viento se deducen de la imagen; en Photon, solo en parte |
| Plantas, hojas y agua que mueve el shader | Hecho en el terreno normal, con los siete shaders probados |
| LODs y nubes de Distant Horizons | Hecho, con y sin shaders: 26.3 y 26.4, con los siete shaders probados |
| Mods visuales y packs de recursos | Probados unos 30 mods y 13 packs; ver la tabla. Límites: Physics Mod y las partículas que otros mods dibujan enteramente en la GPU |
| Jitter y resolución interna, con y sin shaders | Hecho, con los siete shaders probados |
| FSR 4.1.2, FSR 3.1.6 y XeSS 2.0.2 | Hecho con Vulkan (Windows x64): 26.4, y 26.3 solo probado sin mods |
| DLSS | Escrito en 26.4 con Vulkan, **sin probar**: el equipo de desarrollo no tiene tarjeta NVIDIA |
| FSR 1 | Hecho: 26.3 y 26.4, OpenGL y Vulkan, cualquier tarjeta |
| Reescalador propio | Hecho: 26.3 y 26.4, OpenGL y Vulkan, cualquier tarjeta |
| Generación de fotogramas x2, propia | Hecho: 26.3 y 26.4 con Vulkan, probada solo en una Radeon |
| Generación de fotogramas de FSR 4.0.2, FSR 3.1.6 y XeSS | Hecho con Vulkan (Windows x64): 26.3 y 26.4, probada solo en una Radeon |
| Generación de fotogramas de DLSS | Escrita con Vulkan, **sin probar**: necesita una RTX 40 o posterior |

26.4 es la versión principal. El mismo jar sirve para 26.4.1: compilado contra ella da las mismas clases, y pasan las pruebas de vectores, uso, menú y generación de fotogramas con Vulkan.

**NeoForge** (26.3.0.119 y 26.4.0.34-beta; para 26.4 solo hay betas): mismas pruebas y mismas cifras que en Fabric, sin mods y con Sodium, Iris, Distant Horizons y BSL. El jar, que es el mismo para los dos cargadores, se ha abierto además en instalaciones normales de Fabric 26.3 y 26.4 y de NeoForge 26.3, 26.4 y 26.4.1.

**26.3 con Vulkan es inestable en el equipo de desarrollo** (RX 9070 XT, driver 26.12.1): se cierra al arrancar con `VK_ERROR_DEVICE_LOST`, también sin Vectorius ni otros mods. Que ocurra depende de la combinación de Java y mods (falla Temurin 25.0.5.1 con Sodium + Iris; falla Microsoft 25.0.1 sin mods; las combinaciones inversas funcionan). La causa no se conoce. En 26.3 se prueba con OpenGL; en 26.4 con Vulkan no ha ocurrido.

## Cómo se siguen los objetos

Vectorius no conoce modelos ni animaciones. Guarda los vértices ya terminados de cada objeto (`motion/MotionTracker`) y los empareja con los del mismo objeto en el frame anterior. Después dibuja solo lo que se movió, y escribe su vector donde coincide con la profundidad visible. Todo lo que use el sistema de dibujo normal de Minecraft queda cubierto, también de otros mods.

Esto se ejecuta por cada vértice de cada objeto en cada frame, así que cada objeto guarda su propio historial (`Track`) en vez de buscarse en una tabla, y las posiciones viven fuera de la memoria de Java. Aumento del tiempo por frame a 1920×1080 con un Core Ultra 7 265K y una RX 9070 XT, en 26.4 con Vulkan (`-Pperf`):

| Escena | 26.4 vanilla | 26.4 Complementary Reimagined | 26.3 vanilla (OpenGL) |
|---|---|---|---|
| 100 mobs | +0,08 ms | +0,18 ms | +0,09 ms |
| 400 mobs | +0,52 ms | +0,75 ms | +0,40 ms |
| 400 mobs, 392 cofres y 4000 partículas | +0,89 ms | +1,13 ms | +0,92 ms |
| Nubes y lluvia | +0,17 ms | +0,09 ms | +0,32 ms |
| Pantalla llena de agua, en movimiento | +0,03 ms | sin medir | +0,06 ms |

Los pases de GPU suman hasta 0,4 ms.

Un objeto recién aparecido no tiene vector posible. Las sombras circulares se excluyen: lo que se ve ahí es el suelo.

Las partículas con menos de un 10 % de opacidad no se siguen: el juego no las muestra, y algunos packs las usan solo para crear otras. Sin esto dejaban su vector en el suelo.

La mano se sigue aparte porque usa su propia proyección.

"Coincide con la profundidad visible" admite un margen relativo de 5e-4 sin shaders y de 6e-3 con shaders, porque Complementary acerca algunos mobs a la cámara. Limitación: con shaders, algo enterrado justo bajo el suelo (hasta un 0,6 % de la distancia) puede dejar su vector en el suelo.

## Cristal y agua

En un píxel translúcido se ven dos cosas que se mueven distinto y solo cabe un vector. Vectorius guarda la profundidad antes de dibujar los translúcidos, calcula el vector de la superficie y el del fondo, y en cada píxel elige el que mejor reproduce la imagen del frame anterior (`select_velocity.fsh`). El modo de transparencia mejorada de vanilla no está probado.

## Nubes, lluvia y nieve

Las nubes de vanilla son un bloque rígido que el viento arrastra. `CloudMotion` vuelve a dibujar su malla con el desplazamiento exacto. Sodium usa los mismos buffers.

Un pack de recursos puede traer su propio `core/clouds.vsh` y dibujarlas más altas o en otro sitio. Por eso el pase de Vectorius se construye a partir del programa que esté cargado (`core/PackClouds`), ejecutado con las dos cámaras. Si no compila, usa el de vanilla. Con Iris no se aplica, porque las dibuja el shader.

Si un mod sustituye las nubes del juego por otras pintadas en el cielo, como ImmersiveVFX, se siguen comparando imágenes, igual que las de los shaders.

La lluvia y la nieve son demasiado finas y rápidas, y no dejan profundidad: el vector sigue siendo el del fondo y se marcan en la máscara reactiva (`reactive.fsh`), que dice cuánto desconfiar del frame anterior en cada píxel. Sin shaders se marcan con su geometría y su textura. Con shaders se marcan donde el propio programa del pack las dibuja, aunque las incline (ver la sección siguiente), con más o menos fuerza según cuánto cambie el color. Mientras llueve se marcan también los píxeles cuyo color no aparece cerca en el frame anterior, para cubrir ondas y salpicaduras. Bliss pinta fragmentos de lluvia transparentes en casi toda la pantalla, así que ahí el sitio no es exacto y solo decide el cambio de color.

Si llueve y el juego no dibuja su lluvia, porque un mod o un pack la ha sustituido, también se compara la imagen entera.

La máscara también cubre, con la misma comparación, las partículas nuevas o que cambian de dibujo, y el cristal y el agua.

## Lo que mueven los shaders

Las plantas, las hojas y las olas las mueve el programa de vértices de cada pack, así que Minecraft no sabe nada de ese movimiento. Vectorius no tiene reglas por pack: modifica el programa al cargarlo (`compat/iris/ShaderSourcePatcher`).

- El programa de vértices se ejecuta dos veces por vértice: con el reloj y la posición de cámara del frame anterior, y con los actuales. La diferencia es el movimiento del pack.
- El programa de píxeles escribe esa diferencia en una textura más. Se usan `colortex30` y `colortex31`; ningún pack probado pasa de la 19.
- `camera_velocity.fsh` la suma al vector de la cámara si la distancia guardada coincide con la del píxel visible.
- El programa de la lluvia solo marca los píxeles que pinta.

Las dos pasadas van en un bucle a propósito. Escritas una detrás de otra, el compilador de OpenGL redondeaba distinto cada copia, y el ruido de BSL convertía esa diferencia en otra posición.

Si un programa no se puede modificar, Iris carga el original y ese movimiento queda sin seguir. `-Dvectorius.shaderMotion=false` lo desactiva del todo.

Límites:

- Solo cubre terreno, agua y lluvia. Si un pack moviera los LODs de Distant Horizons, ese movimiento no se seguiría.
- Solo sigue lo que depende de `frameTimeCounter`. Un pack que mueva cosas con otro reloj no se detecta.
- Con etapa de geometría (la hierba 3D de Eclipse) se ejecuta esa etapa dos veces, como el programa de vértices. Con teselación también se sigue, pero ningún pack de prueba la usa y no está comprobado.
- Los reflejos y dibujos del agua que se calculan por píxel no son movimiento de la superficie y no tienen vector.
- Si un pack usara `colortex30` o `colortex31` en otro programa, habría conflicto.

Coste con la pantalla llena de hierba y hojas a 1920×1080, en 26.4 con Complementary Reimagined: unos 0,09 ms por frame.

**Sin resolver:** en las pruebas, Bliss en 26.3 con OpenGL se quedó colgado dos veces (una al cargar y otra al cerrar), siempre con dos juegos abiertos a la vez. No se repitió en 18 arranques de un solo juego (9 con Vectorius y 9 sin él) ni en 3 con dos juegos. La causa no se conoce.

## Distant Horizons

Distant Horizons dibuja su terreno en texturas propias, así que en la profundidad de Minecraft hay cielo donde están sus LODs. `compat/dh/LodDepth` toma esa profundidad y la une a la del nivel (`render/LodPass`); el resto de pases ya no distingue un terreno del otro.

- **Con Iris** la profundidad y la proyección salen de Iris. Su plano cercano cambia con la velocidad de la cámara, por eso se guarda la proyección usada en cada fotograma.
- **Jitter**: Iris hace una proyección nueva para los LODs y perdía el movimiento del reescalador. Se añade al final de sus programas de vértices.
- **Su TAA** se apaga mientras el reescalador está encendido, sin tocar la configuración guardada.
- **Sus nubes** son bloques que arrastra el viento. Se reconocen por su altura y reciben el desplazamiento de su capa.

- **Con un shader y el reescalador en Nativa**, Iris ataba la profundidad del nivel a los programas de Distant Horizons y una franja de LODs tapaba lo cercano. Se vuelve a poner la suya (`DHCompatInternalMixin`).

Límites: solo funciona con el motor de dibujo que Distant Horizons usa por defecto, no con su antiguo motor de OpenGL. No se tiene en cuenta su opción de curvatura de la Tierra.

## Nubes de los shaders

Cada pack pinta sus nubes sobre el cielo a su manera y no dice dónde están. No hay reglas por pack: vista desde abajo, una capa de nubes se mueve como una lámina plana, y eso son tres números, la altura y el viento en dos direcciones (`core/CloudSheet`). `render/SkyFlow` compara la imagen pequeña del cielo con otra de hace unos fotogramas y ajusta esos números poco a poco. El sol, la luna y las estrellas conservan el vector del cielo donde encajan mejor.

La prueba busca el movimiento real comparando imágenes grandes y mide cuánto se desvía el vector. Volando a 22 bloques por segundo, a 1920×1080 y 60 fotogramas por segundo, en 26.4 / 26.3:

| Shader | Error siguiendo las nubes (píxeles por fotograma) | Sin seguirlas |
|---|---|---|
| Complementary Unbound | 0,01 / 0,01 | 2,26 |
| Complementary Reimagined | 0,05 / 0,04 | 2,54 |
| Rethinking Voxels | 0,04 / 0,04 | 2,54 |
| Solas | 0,02 / 0,12 | 0,12 |
| Bliss | 0,35 / 0,05 | 0,90 |
| BSL | 0,52 / 0,47 | 1,6 |
| Photon | 0,53 / 0,48 | 1,3 |

Límites:

- Es una estimación. No se le puede exigir el 99,9 % del resto, porque no hay una posición exacta con la que comparar.
- Las nubes gruesas, como las de Photon, tienen a la vez partes a varias alturas, y una sola lámina solo describe la media.
- Solo sirve con las nubes por encima de la cámara. Entre ellas o por encima se usa el vector del cielo.
- Tarda uno o dos segundos en encontrar la altura al entrar al mundo o al despejarse el cielo.
- Las de Solas están tan lejos que seguirlas apenas cambia nada.

Coste de lo nuevo a 1920×1080, en una escena plana: los LODs suman 0,04 ms de GPU y las nubes de un shader, otro tanto. Con todos los pases, el fotograma tarda entre 0,05 y 0,13 ms más.

## Mods y packs de recursos

Peor escena de la prueba `effects` en lo que se mueve: árboles, cascada, lava, hoguera, mobs, objetos que caen, una explosión y un bloque que se rompe, con y sin lluvia, con la cámara quieta y en movimiento.

| Grupo | 26.4 | 26.3 |
|---|---|---|
| Sin mods | 99,99 % | 99,98 % |
| Rendimiento: Sodium, Sodium Extra, ImmediatelyFast, EntityCulling, MoreCulling, BadOptimizations, LambDynamicLights, Continuity, Better Block Entities | 99,95 % | 99,98 % |
| Animación: Entity Model/Texture Features con Fresh Animations, Not Enough Animations, 3D Skin Layers, Wavey Capes | 99,96 % | 99,97 % |
| Partículas: Visuality, Falling Leaves, Particle Core, Subtle Effects, Particular, Make Bubbles Pop, Explosive Enhancement | 99,92 % | 99,90 % |
| AsyncParticles | 99,97 % | 99,98 % |
| Objetos: Hold My Items, ItemPhysic Lite, Animated Items | 99,96 % | 99,97 % |
| Particle Rain | 99,83 % | 99,80 % |
| Visual Effects+ (con Polytone y Sodium) | no existe | 99,98 % |
| ImmersiveVFX (con Sodium) | no existe | 99,95 % |
| Casi todos a la vez, con Iris, Distant Horizons y 7 packs, con reescalador | 99,98 % | 99,99 % |
| Physics Mod | 99,2 % | 98,7 % |
| En NeoForge, 17 a la vez: rendimiento, animación, Particular, Make Bubbles Pop, ItemPhysic Lite (y Hold My Items en 26.3) | 99,98 % | 99,97 % |

También pasan las escenas normales Continuity con Faithful 64x, Better Leaves, Fast Better Grass, Better Lanterns y Glowing Glints, y Round Trees, Visual Armor Trims y VVI.

- **AsyncParticles** dibuja sus partículas en la GPU, donde no hay vértices que seguir. Mientras Vectorius está activo se le pide que use el camino normal.
- **Physics Mod** no pasa: sus escombros y cuerpos salen de su propio motor y reciben el vector de la cámara. Pueden dejar rastro al moverse.
- **Particle Rain**: lo que falla son gotas de menos de un píxel de ancho.
- **Visual Effects+**: sube las nubes 10 bloques, pero el juego decide qué caras dibujar según la altura original. Al volar entre las dos alturas aparecen caras de golpe, y no hay vector para eso (99,7 % en esa escena).
- **ImmersiveVFX**: su autor lo declara incompatible con Iris. Su lluvia se dibuja en la GPU: se marcan entre un 40 y un 80 % de los píxeles que estropea.
- **Better Clouds**: 99,8–100 % desde fuera. Dentro de una nube, con un bloque translúcido pegado a la cámara, baja a cerca del 90 %.
- **Casi todos con Complementary Reimagined y lluvia**: 99,74–99,95 %. Falla en las salpicaduras de la cascada vistas a través del agua.

## Reescalado

Los ajustes son reescalador, calidad, escala, nitidez, viñeteado del shader y reducir latencia. Con Sodium están en Opciones > Ajustes de vídeo, en la página de Vectorius (`compat/sodium/SodiumMenu`, con la API pública de Sodium), y se aplican con su botón. Las opciones con varios valores abren una lista (`compat/sodium/Dropdown`): Sodium solo sabe pasar al siguiente, así que un mixin opcional la muestra con el sistema de avisos de su pantalla; sin él, o con mayúsculas, se pasa de una en una como en el resto. F8 los abre siempre, también sin Sodium, y se aplican al salir de la pantalla. Se guardan en `config/vectorius.properties`. Automático usa FSR 4 en las RX 9000 y FSR 3.1 en las demás tarjetas, si su archivo está instalado; si no, el propio. **Viene encendido, en Calidad.**

| Reescalador | Qué necesita | Cómo es |
|---|---|---|
| FSR 4 | Vulkan, Windows; Radeon RX 9000, 7000 y 6000 y algunos Ryzen (en las demás la propia biblioteca de AMD pasa a FSR 3.1). **Solo probado en una RX 9070 XT** | Red neuronal |
| FSR 3.1 | Vulkan, Windows; cualquier tarjeta | Junta fotogramas anteriores |
| XeSS | Vulkan, Windows; tarjetas con `VK_EXT_mutable_descriptor_type` | Red neuronal de Intel |
| DLSS | 26.4, Vulkan, Windows; GeForce RTX. **Sin probar** | Red neuronal de NVIDIA |
| Vectorius | Cualquier tarjeta, OpenGL y Vulkan | Propio: junta fotogramas anteriores |
| FSR 1 | Cualquier tarjeta, OpenGL y Vulkan | Solo amplía cada imagen; no usa vectores y deja encendido el antialiasing del pack |

Los que no funcionan en el equipo salen como "no disponible aquí"; si se eligen, se usa lo mismo que en Automático.

| Calidad | Píxeles por lado |
|---|---|
| Nativa | 100 % (solo suaviza bordes) |
| Calidad | 67 % |
| Equilibrado | 59 % |
| Rendimiento | 50 % |
| Ultrarrendimiento | 33 % |

- **Escala** (`UpscaleSettings`): cualquiera del 33 al 100 %. Las calidades son escalas ya elegidas: al cambiar una se mueve la otra, y una escala que no es de ninguna sale como "Personalizada". La API de Sodium no deja enlazar dos opciones en los dos sentidos, así que un mixin opcional (`compat/sodium/mixin`) avisa de cada cambio; sin él funcionan igual, pero no se mueven juntas hasta aplicar.
- **Panel** (`gui/Panel`, F7): FPS de media en el último segundo y los del 1 % más lento de los últimos 1000 fotogramas, latencia, reescalador, resolución y lo que tarda la gráfica en reescalar (`GpuTimer`; no incluye calcular los vectores). Otra pulsación parte la pantalla: a la izquierda el resultado, a la derecha lo mismo que recibe el reescalador, solo estirado (`Comparison`). No es la imagen nativa: para eso habría que dibujar el mundo dos veces.
- **Aviso de coste fijo** (`compat/iris/FixedCost`): con el panel encendido se cronometra en la gráfica lo que el pack dibuja y calcula antes de la imagen a tamaños propios (el dibujado de sombras de Iris y sus cálculos). Si son 2 ms o más y al menos el 30 % del fotograma, el panel dice cuánto y si conviene bajar los vóxeles o las sombras. En Rethinking Voxels Ultra da 9,3 ms sin reescalar y 9,2 con FSR 4 en Rendimiento.
- **Resolución** (`upscale/Upscaler`): mientras se dibuja el mundo, el destino principal del juego tiene otras texturas, más pequeñas. Por eso Sodium e Iris lo siguen sin saberlo. La interfaz, y la mano sin shaders, se dibujan después a tamaño completo.
- **Jitter**: cada fotograma se mueve menos de un píxel (Halton 2,3). Sin shaders va en la proyección. Con shaders se quita de las matrices y se suma a la posición al final de la última etapa que coloca los vértices (vértices, teselación o geometría), porque Photon y Bliss solo leen parte de la matriz y lo perdían. Los vectores no lo llevan.
- **Tamaño mínimo con shaders** (`Upscaler.allowed`): el mundo no se dibuja a menos de 540×260. Eclipse y Bliss guardan tablas del cielo en una esquina de su imagen, y con menos píxeles no caben y todo sale oscuro. Solo se nota en ventanas pequeñas: a 1280×720, Ultra rendimiento queda en 42 % en vez de 33 %.
- **Texturas** (`MipBias`): se eligen los niveles que corresponden al tamaño de la pantalla, no al de la imagen pequeña.
- **Antialiasing del pack** (`PackAntiAliasing`): se apagan solas las opciones de TAA, FXAA y similares, reconocidas por su nombre y no por el del pack. El archivo de opciones del pack no cambia, y al apagar el reescalador vuelven. Encenderlo o apagarlo recarga el pack.
- **Viñeteado del pack** (`PackAntiAliasing`): las esquinas oscurecidas que pintan muchos packs dejan rastro al moverse, así que también se apagan mientras se reescala con un método temporal. Se conservan con la opción "Viñeteado del shader". El viñeteado de vanilla se pinta después, con la interfaz, y no se toca.
- **Enfoque del pack** (`PackAntiAliasing`): CAS y similares también se apagan mientras se reescala con un método temporal, porque refuerzan los dientes de sierra antes de que el reescalador los quite. La nitidez se pone después, con la nuestra. Solas enfoca siempre y no trae opción para evitarlo.
- **Ruido del pack** (`PackNoise`): los packs solo cambian el ruido de nubes, sombras y reflejos en cada fotograma si su TAA está encendido. Se deja encendida esa parte, y el reescalador lo promedia.
- **Archivos de AMD, Intel y NVIDIA** (`OfficialLibrary`): el mod no los trae ni los descarga por su cuenta. En F8, "Archivos de AMD, Intel y NVIDIA" muestra cada uno, su dirección, su tamaño, dónde se guarda y su licencia, y lo baja del repositorio oficial del fabricante si el jugador acepta. También explica cómo ponerlo a mano. Sin ellos se usa el reescalador propio.
- **FSR 4 en tarjetas anteriores**: la biblioteca de AMD (desde la 2.4.0 también con Vulkan) elige sola el modelo: FP8 en las RX 9000, INT8 en las RX 7000, RX 6000 y Ryzen AI Max, y uno INT8 ligero en los Ryzen AI 9 300 y 400, Z2 A y Z2 Extreme. Los Ryzen AI 7 y 5 (Radeon 860M y 840M) no están en la lista de AMD. El INT8 necesita `VK_KHR_compute_shader_derivatives`, que se pide si la tarjeta lo tiene (`UpscalerFeatures`). Con Vulkan va lento: en una RX 6800 XT, unos 5,5 ms a 1440p, también en el ejemplo de AMD ([aviso 222](https://github.com/GPUOpen-LibrariesAndSDKs/FidelityFX-SDK/issues/222), abierto). Por eso Automático solo lo usa donde hay FP8; en las demás hay que elegirlo. En la RX 9070 XT no se puede forzar el modelo INT8, así que no está probado aquí.
- Solo se carga el archivo exacto para el que está escrito el mod, por su SHA-256: otro con el mismo nombre se ignora.

| Archivo, en la carpeta `vectorius` del juego | Origen |
|---|---|
| `amd_fidelityfx_upscaler_vk.dll` (FSR SDK 2.4.0) | [GPUOpen-LibrariesAndSDKs/FidelityFX-SDK](https://github.com/GPUOpen-LibrariesAndSDKs/FidelityFX-SDK/blob/v2.4.0/Kits/FidelityFX/signedbin/amd_fidelityfx_upscaler_vk.dll) |
| `libxess.dll` (XeSS SDK 3.0.2) | [intel/xess](https://github.com/intel/xess/blob/v3.0.2/bin/libxess.dll) |
| `nvngx_dlss.dll` (DLSS SDK 310.9.16) | [NVIDIA/DLSS](https://github.com/NVIDIA/DLSS/blob/v310.9.16/lib/Windows_x86_64/rel/nvngx_dlss.dll) |
| `amd_fidelityfx_framegeneration_vk.dll` (generación, FSR SDK 2.4.0) | [GPUOpen-LibrariesAndSDKs/FidelityFX-SDK](https://github.com/GPUOpen-LibrariesAndSDKs/FidelityFX-SDK/blob/v2.4.0/Kits/FidelityFX/signedbin/amd_fidelityfx_framegeneration_vk.dll) |
| `libxess_fg.dll` y `libxell.dll` (generación, XeSS SDK 3.0.2) | [intel/xess](https://github.com/intel/xess/blob/v3.0.2/bin/libxess_fg.dll) |
| `nvngx_dlssg.dll` (generación, DLSS SDK 310.9.16) | [NVIDIA/DLSS](https://github.com/NVIDIA/DLSS/blob/v310.9.16/lib/Windows_x86_64/rel/nvngx_dlssg.dll) |

- **DLSS**: NVIDIA solo da su interfaz para enlazarla, así que `native/dlss` la convierte en funciones que Java puede llamar (`build.bat`). Ese puente (`src/dlss`) lleva dentro código de NVIDIA, que su licencia deja repartir ya compilado como parte de una aplicación, pero no suelto. Va en el jar de 26.4, pero no en el repositorio ([dlss.md](dlss.md)); solo se carga con una tarjeta NVIDIA. La biblioteca de DLSS en sí no va: la descarga el jugador.
- **Nitidez** (`Sharpening`): el filtro de FSR 1 (RCAS), el mismo para todos. Viene al 50 %.
- **Empezar de cero** (`Upscaler.startOver`): al cambiar los ajustes de Vectorius, los de vídeo, el shader, los packs de recursos o la dimensión se tira todo lo acumulado. También se empieza de cero, en `CameraHistory`, cuando la cámara avanza de golpe más de 2 bloques en un fotograma y más del triple que en el anterior (teletransporte, reaparición, cambio a tercera persona), o más de 32 en cualquier caso; volar rápido acelera poco a poco y no cuenta. Iris además se quedaba con la profundidad de tamaño completo si el shader se cargaba fuera del dibujado, y el mundo desaparecía (`RenderTargetsMixin`).

Un pack que llame a su TAA de otra forma tendrá dos filtros a la vez y se verá borroso: hay que apagarlo a mano.

Medida anterior, con menos control (el mundo seguía en marcha y la referencia no se promediaba en luz lineal), que sirve para comparar shaders entre sí. Parecido con la misma imagen dibujada con cuatro veces más píxeles, en dB (más es mejor), con la cámara quieta / en movimiento, a 1920×1080 en 26.4. No se cuenta el tercio superior, porque las nubes avanzan entre una imagen y otra. "Nativo" es el juego sin reescalar, con el antialiasing del pack.

| | Nativo | FSR Calidad | FSR Rendimiento | Propio Calidad |
|---|---|---|---|---|
| Vanilla | 29,1 / 29,1 | 31,8 / 29,9 | 30,5 / 28,7 | 32,5 / 28,5 |
| Complementary Reimagined | 29,6 / 30,0 | 32,4 / 29,8 | 32,0 / 28,8 | 33,0 / 29,3 |
| Complementary Unbound | 29,1 / 29,5 | 31,8 / 29,4 | 31,5 / 28,5 | 32,5 / 28,8 |
| BSL | 33,8 / 30,3 | 34,0 / 31,5 | 33,4 / 30,6 | 34,5 / 30,5 |
| Photon | 29,6 / 29,1 | 30,4 / 28,3 | 29,7 / 27,0 | 31,6 / 28,2 |
| Bliss | 32,7 / 31,2 | 32,6 / 31,2 | 31,9 / 30,0 | 33,5 / 31,1 |
| Solas | 31,4 / 31,2 | 32,8 / 30,7 | 31,7 / 29,2 | 33,2 / 29,9 |
| Rethinking Voxels | 28,3 / 28,5 | 30,8 / 28,5 | 30,1 / 27,3 | 31,5 / 27,9 |

Milisegundos por fotograma a 3840×2160 (RX 9070 XT, 26.4):

| | Nativo | FSR Calidad | FSR Rendimiento | Propio Calidad | Propio Rendimiento |
|---|---|---|---|---|---|
| Rethinking Voxels | 10,5 | 7,1 | 5,6 | 5,8 | 4,3 |
| Bliss | 5,5 | 4,5 | 3,7 | 3,2 | 2,3 |
| Photon | 5,1 | 4,3 | 3,6 | 3,0 | 2,2 |
| Complementary Unbound | 4,7 | 3,9 | 3,3 | 2,7 | 2,0 |

Todos con todas las calidades, a 1920×1080, en 26.4 y con la nitidez de serie (`-Pcompare` y `tools/quality.py`). El mundo está congelado, también las antorchas y el reloj del shader, así que entre dos imágenes solo cambia quién las dibuja. Cada celda es el error [FLIP](https://github.com/NVlabs/flip) de 0 a 100 (**menos es mejor**), quieto tras 90 fotogramas / en movimiento (paseo lento, giro rápido de 16 fotogramas a 0,75° y lo mismo hacia abajo), y los dB en movimiento (más es mejor).

La referencia es la suma en luz lineal de 16 imágenes del juego movidas una fracción de píxel, con las texturas todo lo nítidas que eso permite: lo que de verdad hay dentro de cada píxel. Una imagen con cuatro veces más píxeles queda a 2,0 de ella.

**Vanilla, de día** (sin reescalar: 2,7 / 2,7 · 30,8 dB)

| | Nativa | Calidad | Equilibrado | Rendimiento | Ultrarrendimiento |
|---|---|---|---|---|---|
| FSR 4 | 2,2 / 2,5 · 35,3 dB | 2,3 / 2,9 · 33,1 dB | 2,6 / 3,2 · 32,4 dB | 3,0 / 3,6 · 31,9 dB | 4,7 / 5,4 · 29,6 dB |
| FSR 3.1 | 2,8 / 2,6 · 34,5 dB | 3,6 / 3,1 · 32,4 dB | 4,0 / 3,6 · 31,7 dB | 4,5 / 4,2 · 31,0 dB | 6,0 / 6,3 · 28,2 dB |
| XeSS | 2,4 / 2,9 · 34,3 dB | 2,5 / 3,4 · 32,4 dB | 2,7 / 3,8 · 31,7 dB | 3,1 / 4,4 · 30,9 dB | 4,8 / 5,8 · 29,2 dB |
| Propio | 2,2 / 2,5 · 34,2 dB | 2,1 / 3,0 · 32,3 dB | 2,4 / 3,4 · 31,5 dB | 3,0 / 4,2 · 30,8 dB | 4,9 / 6,8 · 28,6 dB |
| FSR 1 | 3,6 / 3,6 · 30,3 dB | 4,3 / 4,3 · 29,2 dB | 4,8 / 4,8 · 28,5 dB | 5,6 / 5,6 · 27,9 dB | 8,0 / 8,0 · 25,6 dB |

**Vanilla, de noche con luces y lava** (sin reescalar: 1,5 / 1,5 · 40,2 dB)

| | Nativa | Calidad | Equilibrado | Rendimiento | Ultrarrendimiento |
|---|---|---|---|---|---|
| FSR 4 | 1,2 / 1,3 · 42,8 dB | 1,2 / 1,6 · 40,4 dB | 1,4 / 1,9 · 38,9 dB | 1,7 / 2,2 · 38,1 dB | 3,0 / 3,6 · 35,3 dB |
| FSR 3.1 | 1,9 / 1,6 · 42,8 dB | 2,2 / 1,8 · 40,0 dB | 2,4 / 2,2 · 38,9 dB | 2,8 / 2,6 · 37,9 dB | 3,7 / 4,0 · 34,9 dB |
| XeSS | 1,1 / 1,3 · 42,7 dB | 1,1 / 1,5 · 41,0 dB | 1,3 / 1,8 · 40,0 dB | 1,5 / 2,1 · 39,2 dB | 2,4 / 3,0 · 37,2 dB |
| Propio | 1,4 / 1,5 · 42,2 dB | 1,2 / 1,7 · 39,9 dB | 1,5 / 1,9 · 38,9 dB | 1,8 / 2,3 · 38,0 dB | 3,0 / 3,8 · 35,4 dB |
| FSR 1 | 2,2 / 2,2 · 38,0 dB | 2,4 / 2,4 · 37,0 dB | 2,6 / 2,6 · 36,2 dB | 3,1 / 3,1 · 35,7 dB | 4,8 / 4,8 · 32,8 dB |

**Mundo normal, semilla 42 (`-Pnatural=42`): río, colina y árboles** (sin reescalar: 2,0 / 2,0 · 32,9 dB)

| | Nativa | Calidad | Equilibrado | Rendimiento | Ultrarrendimiento |
|---|---|---|---|---|---|
| FSR 4 | 1,7 / 1,9 · 37,3 dB | 1,8 / 2,2 · 35,3 dB | 2,0 / 2,5 · 34,8 dB | 2,4 / 2,9 · 34,0 dB | 3,7 / 4,3 · 31,7 dB |
| FSR 3.1 | 2,4 / 2,1 · 36,7 dB | 3,0 / 2,5 · 34,7 dB | 3,3 / 2,9 · 33,9 dB | 3,8 / 3,4 · 33,2 dB | 4,7 / 4,9 · 31,0 dB |
| XeSS | 1,7 / 2,1 · 36,5 dB | 1,8 / 2,5 · 34,9 dB | 2,0 / 2,8 · 34,3 dB | 2,3 / 3,2 · 33,5 dB | 3,3 / 4,3 · 31,9 dB |
| Propio | 1,9 / 2,1 · 36,2 dB | 1,9 / 2,6 · 34,4 dB | 2,2 / 2,9 · 33,8 dB | 2,5 / 3,4 · 33,1 dB | 3,8 / 5,1 · 31,4 dB |
| FSR 1 | 2,8 / 2,8 · 32,3 dB | 3,2 / 3,2 · 31,7 dB | 3,5 / 3,5 · 31,3 dB | 4,0 / 4,0 · 30,7 dB | 5,9 / 5,9 · 29,1 dB |

Con la cámara quieta y mobs que la cruzan, en Calidad (día / noche / mundo normal, en dB): FSR 4 37,2 / 43,1 / 38,8, XeSS 35,8 / 43,1 / 37,4, el propio 35,4 / 39,4 / 36,8 y FSR 3.1 35,1 / 41,7 / 37,4.

La escena construida exagera los errores contra el cielo, porque tiene un muro de escaleras de mano delante; por eso se mide también un mundo normal.

**Antialiasing del pack contra los nuestros a tamaño nativo** (`-Pways=taa`; error quieto / en movimiento; todos sin el viñeteado del pack, con `-PshaderOptions=VIGNETTE=false` o `VIGNETTE_R=false`)

| | El del pack | Sin ninguno | FSR 4 | FSR 3.1 | XeSS | Propio | XeSS en Calidad |
|---|---|---|---|---|---|---|---|
| Complementary Reimagined | 5,5 / 4,8 | 4,8 / 4,8 | 3,5 / 4,0 | 4,5 / 4,1 | 3,2 / 4,0 | 3,8 / 3,8 | 3,8 / 4,9 |
| Complementary Unbound | 5,4 / 4,9 | 4,8 / 4,8 | 3,3 / 3,9 | 4,5 / 4,0 | 3,2 / 3,9 | 3,7 / 3,8 | 4,0 / 4,9 |
| BSL | 3,7 / 4,4 | 4,3 / 4,3 | 3,1 / 3,6 | 4,1 / 3,7 | 2,7 / 3,4 | 3,4 / 3,6 | 3,3 / 4,2 |
| Photon | 8,8 / 8,6 | 8,9 / 9,0 | 7,1 / 7,9 | 7,9 / 8,1 | 7,3 / 8,1 | 7,4 / 7,7 | 7,7 / 8,7 |
| Bliss | 4,1 / 5,9 | 5,2 / 6,5 | 3,3 / 5,6 | 4,4 / 5,8 | 3,1 / 5,5 | 3,5 / 5,9 | 5,1 / 6,8 |
| Solas | 3,8 / 4,0 | 4,9 / 4,9 | 3,4 / 4,1 | 4,7 / 4,1 | 3,3 / 3,9 | 3,6 / 3,9 | 4,0 / 4,9 |
| Rethinking Voxels | 8,1 / 6,1 | 6,8 / 6,4 | 4,4 / 5,1 | 5,2 / 5,1 | 4,2 / 5,3 | 4,6 / 4,7 | 4,5 / 5,9 |

- **Sin shaders** el juego no trae antialiasing, y a tamaño nativo todos los temporales lo igualan o mejoran casi siempre. En Calidad, con el 44 % de los píxeles, FSR 4, XeSS y el propio son más fieles con la cámara quieta y algo menos en movimiento. En conjunto, FSR 4 es el mejor de día y en un mundo normal, y XeSS queda un poco por delante de noche.
- **Con shaders** XeSS nativo supera al antialiasing de los siete packs, quieto y en movimiento, y el propio también, aunque en Bliss empata en movimiento. FSR 4 gana a todos salvo en Solas en movimiento, donde queda igual. FSR 3.1 gana en movimiento en seis, pero quieto pierde en BSL, Bliss y Solas. Entre FSR 4, XeSS y el propio hay unas décimas, y el orden cambia con el pack. Con mobs que cruzan delante el propio sí queda atrás: en BSL, 5,8 frente a 3,5 de FSR 4 y 3,0 de XeSS.
- **Luces**: en Calidad, el brillo del 2 % más claro de la imagen queda entre el 98 y el 100 % del real.
- **Luz lineal** (`LinearLight`): AMD e Intel piden la imagen como luz y no como los números de la pantalla (sRGB), que al mezclarse oscurecen lo fino contra el cielo. Convertirla bajó el error en Calidad y en movimiento de 3,9 a 3,1 en FSR 3.1, de 3,9 a 3,4 en XeSS y de 4,3 a 3,0 en el propio.
- **Exposición de FSR 4** (`FsrUpscaler`): mezcla los fotogramas por su logaritmo, y con la exposición que calcula él solo oscurecía lo fino contra lo claro, más cuanto más quieta la cámara. Con una exposición fija de 0,01 el error en Calidad, de día, bajó de 4,5 / 3,6 a 2,3 / 2,9. La preexposición sola no sirve en todos los tamaños: en Nativa y en Rendimiento la automática la anula. Con 0,03 parpadea algo menos y mide hasta 1 dB más en movimiento en las calidades bajas, a cambio de más error con la cámara quieta. A FSR 3.1 le da casi igual.
- **Borde de FSR 4**: con exposición propia oscurecía las últimas filas de la pantalla al moverse si el alto no es múltiplo de 16, como 1080. Se arregla pidiéndole un tamaño máximo redondeado a 16; el de cada fotograma sigue siendo el real.
- **Viñeteado de los packs**: BSL y Photon oscurecen las esquinas antes de que el reescalador reciba la imagen, y también Complementary y Rethinking Voxels. Está pegado a la pantalla y los vectores no, así que al moverse se arrastra. En BSL, apagarlo baja el error en movimiento a tamaño nativo de 6,6 a 3,6 en el propio, de 4,8 a 3,6 en FSR 4 y de 3,8 a 3,4 en XeSS. Se apaga mientras se reescala; no se vuelve a pintar después porque cada pack lo calcula a su manera, y algunos antes del ajuste final de color.
- **Enfoque de los packs**: con el sol de frente, en Calidad y en movimiento, quitarlo en Photon baja el error de 8,0 a 7,3 en FSR 4, de 7,7 a 7,1 en XeSS y de 7,8 a 7,2 en el propio, y el parpadeo con la cámara quieta entre un 25 y un 35 %. En Reimagined apenas cambia (de 4,5 a 4,4 en FSR 4). No se midió en Unbound, Rethinking Voxels ni Bliss.
- **Otros efectos de los packs que van antes de reescalar** y que se dejan como están: los rayos de luz (BSL, Reimagined) y la aberración cromática (BSL) no empeoran nada; el destello de lente de Solas se arrastra un poco al girar con el sol a la vista (de 4,3 a 4,7 en el propio, 0,1 en FSR 4 y XeSS). El desenfoque de movimiento y la profundidad de campo (Photon, BSL, Reimagined), comparados con la misma toma con 4 veces más píxeles y el mismo efecto, dan en movimiento el mismo error o menos que sin ellos. Aberración, desenfoque y profundidad de campo vienen apagados en los siete packs.
- **Eclipse** (rama `Unstable`, e89e6c6eda24), FSR 4 en Calidad, día, error quieto / al moverse / al girar: 6,2 / 5,6 / 5,4, frente a 6,5 / 7,3 / 6,8 de su propio TAA a tamaño nativo. Con la hierba 3D, 5,4 / 6,9 / 6,6 frente a 9,1 / 10,5 / 9,6; antes de seguirla y moverla con el jitter eran 9,3 / 8,3 / 8,1 y las briznas salían cortadas.
- **Efectos opcionales de Eclipse**, todos apagados de fábrica y pintados antes de reescalar. Sin problemas: ojo de pez (con su fuerza por defecto, 0,2), aberración cromática, desenfoque de movimiento, menos colores y aerochrome. El grano casi desaparece, porque el reescalador lo toma por ruido. No encajan: el pixelado, que por debajo de Nativa sale con rejillas y bloques mezclados; las líneas de guía, que dejan copias al girar; y la profundidad de campo, que mide en píxeles y desenfoca más cuanto menor es la resolución. No se apagan solos: quien los enciende los quiere.
- **XeSS como HDR** con exposición 0,1 mejora de día (2,3 / 3,2 en Calidad), pero empeora de noche y en un mundo normal: se queda como LDR.
- **Nitidez**: del 30 al 70 % cambia poco, el 50 % es lo mejor o empata en todos, y al 100 % el error sube mucho. Se usa el mismo filtro para todos, porque el que trae FSR oscurecía un poco las zonas lisas como el cielo.
- **Constantes de FSR 3.1** (`ffxConfigure`): se probaron cuatro. Tres no cambian nada en estas tomas y `fVelocityFactor` a 0 empeora, así que se quedan las de AMD.
- **Texturas**: el nivel que pide la calidad menos uno. Entre 0 y −1,5 de más apenas cambia; sin ajustar nada es peor.
- **Signos** (`-Pways=signs`): invertir solo la X o solo la Y del jitter empeora los bordes en todos, y sin vectores el error en movimiento se multiplica por entre 1,4 (FSR 4) y 5.
- **Teletransportes** (`-Pways=jump`): tras saltar 20 bloques, el primer fotograma de XeSS pasó de un error de 10,9 a 4,9 y el del propio de 13,1 a 4,7 al empezar de cero (medido antes de pasar a luz lineal, como los signos).

En Calidad a 4K añaden 1,7 ms por fotograma (FSR 4), 1,4 (XeSS), 0,7 (FSR 3.1), 0,3 (propio) y casi nada (FSR 1). La luz lineal supone unos 0,2 ms de eso.

Eclipse a 1440p en un mundo normal: 5,1 ms sin reescalar, 3,9 con FSR 4 en Calidad y 3,3 en Rendimiento. Con hierba 3D, 6,9, 5,6 y 4,8; seguir las briznas no añade un coste que se note.

Hay packs con un coste que no depende de la resolución, y ahí se gana poco. Rethinking Voxels en Ultra, a 1440p en un mundo normal (`-Pspeed -Psize=2560x1440 -Pnatural=42`): 17,7 ms sin reescalar, 12,8 con FSR 4 en Rendimiento y 12,2 con el propio. Dibujado directamente a 720p son 12,1, así que no queda ningún paso a tamaño completo por error. El gasto es "Voxel Volume Size" (`VX_VOL_SIZE`): de 2 a 1 baja a 12,6 sin reescalar y a 7,3 con el propio en Rendimiento; las sombras casi no cuentan, y "SDF Update Interval" (de 2 a 20) tampoco: 0,3 ms.

FSR 4 cuesta alrededor de 1,7 ms a 4K y de 0,3 ms a 1080p. Si el fotograma ya tarda menos que eso, como en vanilla, no se gana nada.

Límites:

- **Sombras que se mueven**: el suelo quieto bajo una sombra lleva el vector del suelo, como en cualquier juego, y es el reescalador quien tiene que notar el cambio de luz. Con el sol a unas 50 veces su velocidad (`-Pshadows`) la imagen queda a 38–39 dB de la asentada en Reimagined, y a 41 sin reescalar: el borde de la sombra se arrastra un poco. Marcar esos cambios en la máscara reactiva empeoraba lo demás en 2–4 dB.
- **Niebla**: no lleva vectores propios; se ve con los de lo que hay detrás.
- **Antes del bloom**: AMD recomienda reescalar antes del bloom y el tonemapping. Con shaders eso ocurre dentro de cada pack, así que se hace después.
- El espacio de color de Iris solo está probado en sRGB.

## Latencia

Cuando la gráfica es la lenta, o con VSync, el juego lee el ratón para fotogramas que luego hacen cola. "Reducir latencia" (`latency/LowLatency`) espera antes de leerlo, así que salen casi los mismos fotogramas con algo más reciente. Sustituye a la opción equivalente del driver y no toca los vectores ni la imagen.

| Modo | Dónde | Qué hace |
|---|---|---|
| Automático (por defecto) | todas | LatencyFleX con VSync, LatencyFleX 2 sin él |
| LatencyFleX | cualquier tarjeta, OpenGL y Vulkan | Algoritmo de Tatsuyuki Ishi pasado a Java (Apache 2.0, `licenses/LatencyFleX.txt`). El que más reduce; cuesta un 1–5 % de FPS, y un 8 % a más de 1000 FPS |
| LatencyFleX 2 | cualquier tarjeta, OpenGL y Vulkan | Su sucesor, que el autor dejó en desarrollo. Reduce menos y no cuesta FPS, pero no ve la cola del VSync |
| Anti-Lag 2 | Radeon compatibles, Vulkan | `VK_AMD_anti_lag`, del driver de AMD |
| Reflex | GeForce, Vulkan | `VK_NV_low_latency2`, del driver de NVIDIA. **Sin probar en ninguna NVIDIA**; Automático no lo usa |

Lo medido (`-Platency`, RX 9070 XT, monitor de 144 Hz, 4K sin reescalar), en ms desde que se lee el ratón hasta que la gráfica acaba la imagen. Lo que tarde el monitor va aparte:

| | No | Anti-Lag 2 | LatencyFleX | LatencyFleX 2 |
|---|---|---|---|---|
| 26.4 Unbound, unos 198 FPS (dos pasadas) | 8,3–9,6 | 7,3 | 7,0–7,1 | 7,1–8,6 |
| 26.4 Photon, unos 167 FPS | 9,7 | 8,5 | 8,2 | 8,1 |
| 26.3 OpenGL Reimagined, unos 211 FPS | 9,4 | – | 6,7 | 8,2 |
| 26.4 Unbound con VSync | 12,2 | 11,8 | 7,6 | 12,2 |
| 26.4 Unbound a 1080p con VSync | 12,2 | – | 5,4 | 12,2 |
| 26.3 Vulkan sin shaders, con VSync (dos pasadas) | 12,9–13,1 | 12,8 | 2,7–3,8 | 13,1 |

- Con un límite de FPS que la gráfica cumple de sobra no hay cola, y ningún modo cambia nada. Tampoco con BSL y FSR 4 en Rendimiento (3,5 ms a 1440p, unos 500 FPS).
- **Anti-Lag 2 no es el automático**: no mejora a LatencyFleX 2 y, en una de las pruebas, la gráfica dejó de responder y el juego se cerró justo al cambiar de Anti-Lag 2 a otro modo. Desde entonces se espera a que la gráfica termine antes de apagarlo, y no ha vuelto a pasar en unos 40 cambios; pero tampoco se repitió en otros 30 sin ese arreglo, así que la causa no está demostrada.
- **XeLL** (Intel) solo funciona junto a la generación de fotogramas de XeSS, que lo exige: mientras está encendida sustituye al modo elegido. Por su cuenta no está: solo existe para DirectX 12.
- Con la presentación por DirectX de 26.4 ("preferDXGIPresent") nada de esto está probado.
- El juego baja solo a 30 FPS tras un minuto sin tocar nada: al medir hay que quitar esa opción.

## Generación de fotogramas

Enseña otra imagen entre cada dos del juego (`frames`). Se elige quién la hace: Vectorius, FSR 4, FSR 3.1, XeSS o DLSS. Todas parten de los mismos vectores y profundidad (`FrameMotion`). Apagada de serie. No sube los FPS del juego y añade latencia: medio fotograma, más lo que cuesta generar. Si la elegida no puede funcionar, se usa la propia y el panel dice cuál trabaja. Con el juego en pausa no se genera nada.

| | Necesita | Quién la enseña |
|---|---|---|
| Vectorius (`Interpolator`) | Vulkan | Vectorius |
| FSR 4.0.2 y FSR 3.1.6 (`FsrGenerator`) | Windows, su archivo; la 4, una Radeon RX 9000 y Windows 11 | Vectorius |
| DLSS (`DlssGenerator`) | Windows, RTX 40 o posterior, Minecraft 26.4, su archivo y reiniciar | Vectorius |
| XeSS (`XessDisplay`) | Windows, sus dos archivos y Visual C++ Redistributable 14.40 o posterior; Intel limita las demás marcas a una imagen por fotograma | La propia biblioteca |

- **FSR**: con la biblioteca de AMD y sin su swapchain. AMD recomienda usarlo, pero el nuestro ya reparte los fotogramas y deja dibujar la interfaz encima sin tocarla. Como las imágenes del juego están boca abajo, el "arriba" de la cámara se le da invertido: sin eso, FSR 4 empeora mucho.
- **XeSS**: solo existe para DirectX 12 y se queda con la ventana. Vulkan deja la imagen, la profundidad y los vectores en texturas compartidas (`SharedImage`, `DirectX`), y su swapchain las enseña. Separa la interfaz comparando la imagen con ella y sin ella. Los vectores van a 1/1,5 del tamaño y sin ensanchar, como pide Intel; más grandes tardan más y no mejoran.
- **DLSS**: el mismo puente que el reescalador (`native/dlss`, `Dlss`). Una imagen por fotograma; las 3 y 4 de las RTX 50 no están.

**La imagen propia** (`frames/Interpolator`)
1. `frame_motion` junta vector y profundidad de cada píxel de la pantalla, y ensancha un píxel lo que está delante, para que los bordes suavizados viajen con su objeto. La mano, que se dibuja después de reescalar, se añade aparte (`object_motion`, `frame_hand`).
2. `frame_scatter` coloca cada cosa a mitad de camino, con prueba de profundidad: un punto por cada cuatro píxeles. Se hace desde este fotograma y desde el anterior; lo que este tapa sigue como iba, y lo quieto se recoloca con la cámara.
3. `frame_middle` busca para cada píxel qué pasa de verdad por ahí, comprobándolo a tamaño completo, y mezcla los dos fotogramas, o usa solo uno donde el otro lo tenía tapado o fuera de la pantalla.
4. La interfaz se dibuja otra vez sobre la imagen generada (`GuiRendererMixin`), así que no se deforma ni deja rastro.

**Enseñarla a tiempo** (`frames/Presenter`, `frames/Pacing`): el juego deja cada fotograma y su generado en imágenes propias y sigue. Un hilo aparte espera a que la gráfica acabe, enseña el generado y, medio fotograma después, el del juego. Lo hace por la cola de cómputo de la tarjeta: por la de dibujo tendría que esperar a que se dibujase el siguiente. Si el juego solo ya llega a los Hz de la pantalla, no genera nada; y si es la pantalla la que frena, el juego empieza cada fotograma más tarde para que no envejezca en la cola.

Calidad: el juego dibuja también el momento intermedio, y esa es la referencia (`-Pmiddle` y `tools/middle.py`, 1920×1080, FLIP ×1000, menos es mejor). "Nada" es seguir viendo el fotograma anterior.

| | Quieto | Andar | Giro | Cabeceo | Mobs que cruzan | Correr y girar |
|---|---|---|---|---|---|---|
| Vanilla sin reescalar: generado / nada | 0 / 0 | 31 / 146 | 28 / 166 | 34 / 182 | 2 / 11 | 37 / 204 |
| Vanilla con FSR 4 Calidad | 11 / 7 | 28 / 142 | 27 / 163 | 27 / 176 | 13 / 17 | 34 / 200 |
| BSL con FSR 4 Calidad | 14 / 11 | 40 / 153 | 37 / 182 | 38 / 209 | 22 / 24 | 47 / 237 |
| Rethinking Voxels Ultra, mundo natural, FSR 4 Calidad | 16 / 12 | 28 / 72 | 24 / 94 | 24 / 131 | 22 / 26 | 35 / 138 |

Con FSR, la fila de quieto es el ruido del propio reescalador: dos imágenes seguidas suyas tampoco son iguales.

Las cuatro, en vanilla (1920×1080, mismas tomas y medida), y lo que cuesta cada una a 1440p con FSR 4 Calidad como reescalador y sin límite de FPS:

| | Andar | Giro | Cabeceo | Mobs que cruzan | Correr y girar | FPS del juego / enseñados | Generar |
|---|---|---|---|---|---|---|---|
| Nada | 146 | 166 | 182 | 11 | 204 | 750 / 750 | – |
| Vectorius | 31 | 28 | 34 | 2,4 | 37 | 423 / 846 | 0,38 ms |
| FSR 3.1.6 | 34 | 31 | 37 | 2,6 | 38 | 307 / 613 | 1,18 ms |
| FSR 4.0.2 | 33 | 31 | 38 | 3,5 | 39 | 309 / 618 | 1,12 ms |
| XeSS | 35 | 33 | 42 | 2,8 | 40 | 161–181 / 322–361 | unos 4 ms, estimado |

A 4K con BSL, generar con FSR 4 cuesta 2,1 ms: AMD publica 2,2 para esta tarjeta.

Con BSL y con FSR 4 de reescalador el orden es el mismo y las diferencias, más pequeñas. La medida premia lo que se parece al instante real en esta escena; no dice cuál se ve mejor en sombras y reflejos, que no tienen vector. Con la mano no se puede medir, porque su balanceo depende del reloj, así que se miró a ojo: ninguna deja rastro en ella ni en la interfaz.

Velocidad y latencia (`-Plive`, RX 9070 XT; latencia desde leer el ratón hasta entregar a la pantalla el fotograma del juego):

| | Sin generar | Generando |
|---|---|---|
| Rethinking Voxels Ultra, 1440p, FSR 4 Nativa, Anti-Lag 2 | 100 FPS, 12,7 ms | 94 FPS del juego, 189 enseñados, 18,9 ms |
| Unbound, 4K, FSR 4 Calidad, Anti-Lag 2 (sin la pausa automática) | 211 FPS, 7,2 ms | 170 FPS del juego, 339 enseñados, 11,5 ms |

Límites:
- La integración está contrastada con las guías oficiales (FSR SDK 2.4.0, XeSS SDK 3.0.2, DLSS SDK 310.9.16), y el comprobador de entradas de AMD no da avisos. También ha pasado por las capas de validación de Vulkan (SDK 1.4.370.0, con sincronización e hilos) y la de depuración de DirectX 12. Lo que queda no es del mod:
  - Los shaders de dentro de las bibliotecas de AMD (FSR 3.1 y 4) declaran formatos que no coinciden con sus texturas, y los de FSR 4 una extensión de NVIDIA. La red de XeSS lee con signo una textura sin él, o al revés. Las tarjetas AMD lo toleran.
  - Minecraft copia una vez con el tamaño viejo al cambiar el de la ventana, y no destruye un cronómetro al cerrarse.
  - Iris pregunta mal por la tarjeta al arrancar. Bajo la capa se cae, también sin Vectorius, si no se exceptúa `VUID-VkPhysicalDeviceProperties2-sType-sType`.
  - Para repetirlo: `VK_LAYER_PATH` y `VK_INSTANCE_LAYERS=VK_LAYER_KHRONOS_validation` antes de Gradle, con `-Pnames`; y `-PdirectxCheck=carpeta` (más `-PdirectxGpu`), que necesita las "Herramientas de gráficos" de Windows.
- XeSS hace esperar al juego con su propio XeLL, y el límite de FPS sigue siendo el del juego, que espera antes: Intel lo admite, aunque prefiere el suyo.
- Solo con Vulkan. Con OpenGL no se puede enseñar desde otro hilo, y con "Prefer DXGI Present" encendido el juego presenta por otro camino.
- Necesita una tarjeta con una cola de cómputo que pueda presentar. No está probado en NVIDIA ni en Intel.
- Lo que no tiene vector se ve en los dos sitios a medias: sombras que se mueven, reflejos, partículas nuevas.
- Lo que otro mod dibuje fuera de la interfaz del juego y después de ella solo sale en los fotogramas del juego, y parpadearía.
- Con VSync se queda en la mitad de los Hz de la pantalla, aunque la gráfica pueda con más; la latencia queda en unos 11 ms, como sin generar.

## Comparación con otros mods

Medido el 25-12-2026 en 26.4 con Vulkan y una RX 9070 XT, con cada mod sin Vectorius cargado: 67 % por lado (FSR Reloaded y GGTU ajustan un poco, 65–71 %), nitidez a 0 en todos y el mejor reescalador de cada uno en esa tarjeta. Error FLIP de 0 a 100 contra la imagen ideal, quieto / en movimiento (menos es mejor), y ms por fotograma a 4K:

| | Mundo normal, sin shaders | BSL Ultra | Mobs que cruzan, BSL Ultra | 4K con BSL Ultra |
|---|---|---|---|---|
| Sin reescalar | 2,2 / 2,2 | 3,7 / 4,3 | 4,9 | 3,71 |
| Vectorius, FSR 4 | 2,3 / 2,7 | 3,9 / 4,3 | 4,4 | 4,10 |
| Vectorius, FSR 4 en Rendimiento | – | 4,8 / 5,2 | 5,4 | 3,55 |
| Vectorius, propio | 2,3 / 2,9 | 4,0 / 4,4 | 6,9 | 2,74 |
| Salt's Anti-Aliasing 1.4, FSR 3 con sus texturas en automático | 3,6 / 3,3 | 7,1 / 6,0 | 8,9 | 3,21 |
| GGTU 1.2.6 | – | 7,3 / 6,1 | 9,0 | 2,48 |
| FSRCraft 0.2.6-alpha, FSR 3.1 | – | 7,8 / 6,3 | 9,1 | 2,94 |
| FSR Reloaded 2.2.4, FSR 4 | 4,8 / 4,0 | 7,7 / 6,8 | 8,5 | 3,66 |
| PureScale 1.4.0, FSR 3 | 5,2 / 6,7 | – | – | – |
| Super Resolution 0.9.3-alpha.2, FSR 4 | no reescala | no reescala | – | igual que sin reescalar |

Latencia (como en la sección anterior, 4K con Unbound, sin VSync / con VSync a 144 Hz, en ms): sin nada 8,2 / 12,2; Vectorius en automático 7,0 / 8,1; Reflex AntiLag en automático (usa Anti-Lag 2) 7,5 / 11,5 y en su modo `SOFTWARE` 7,0 / **6,7**; PolyReflex 0.2.4 (Anti-Lag 2) 7,4 / 11,6. El modo propio de Reflex AntiLag, que se alinea con el refresco del monitor, gana al nuestro con VSync. Una sola pasada de cada uno.

- Super Resolution, con Vulkan, solo reescala si el pack trae su propio archivo para él; ninguno de los siete packs de prueba lo trae.
- En el mundo normal no se cuenta el agua: su animación se congela en otro fotograma cada vez. GGTU obliga a usar Sodium y la referencia de esa escena no lo lleva.
- Con BSL todos van sin su viñeteado, que la referencia no tiene, y con `-Pcompare` el reloj del shader no arranca: si no, sus nubes quedan en otro sitio en cada ejecución y suman error a todos.
- FSRCraft (MIT, parte de MCUpscaler) también genera fotogramas en Vulkan: un hilo propio se queda con la pantalla, muestra el generado y medio fotograma después el real, y la interfaz se pone encima. Sus vectores salen de la profundidad y de una caja por mob.
- Nuestros ajustes se afinaron con este mismo tipo de referencia; los de los demás, no.
- Se repite con `-Pcompare -Prival=nombre -PmodFiles=C:/ruta/mod.jar -PrivalConfig=C:/carpeta -Pwithout=vectorius`.

## Uso

- Hace falta Java 25 para construirlo, con `JAVA_HOME` apuntando a él.
- `./gradlew build` genera un jar por versión de Minecraft en `versions/<mc>/build/libs`. Cada uno sirve en Fabric y en NeoForge y lo trae todo, salvo los archivos de AMD, Intel y NVIDIA.
- En NeoForge, Sodium, Iris y Distant Horizons tienen que ser los suyos, no los de Fabric. Cada versión de Distant Horizons solo se deja abrir en la de Minecraft exacta: la de 26.4 no arranca en 26.4.1.
- F8 abre los ajustes de reescalado.
- F9 muestra los vectores en pantalla: el color es la dirección, gris es "no se movió" y blanco es la máscara reactiva.
- Otros mods leen la textura con `dev.vectorius.api.VectoriusApi` (RG16F, `uvAnterior - uvActual`), y la máscara reactiva con `reactive()` (R8, de 0 a 1).

## Pruebas

`./gradlew test` comprueba las matrices y la modificación de programas. `./gradlew runClientGameTest` abre el juego, mueve la cámara y mide qué parte de los vectores cae en la superficie correcta del frame anterior:

```
./gradlew runClientGameTest -Pbackend=vulkan
./gradlew runClientGameTest -Pbackend=vulkan -Pbackend_26.3=opengl -Pmods=sodium,iris -Pshader=C:/ruta/pack.zip
```

La prueba exige un 99,9 % de aciertos. Las zonas que estaban tapadas en el frame anterior se cuentan aparte (máximo 1 %), porque ningún vector puede acertar ahí. Como control, los mismos vectores desviados 2 píxeles deben suspender.

El TAA de BSL, Bliss, Photon y Solas desplaza la imagen en cada frame. Para medir solo los vectores se apaga con `-PshaderOptions=TAA=false`.

La misma prueba mueve mobs, un objeto, bloques animados y partículas, y exige el 99,9 % también en ellos. `-Pnoobjects` apaga sus vectores: la prueba debe suspender (queda en 83–88 %).

Las demás escenas:

- `objects-gear`: mobs y jugadores con armadura y objetos en la mano, junto a 34 tipos de partícula. La animación de dibujo de las partículas se congela aquí. `objects-gear-animated` la deja activa y solo informa (99,70–99,86 %).
- `glass` y `water`, quietas y en movimiento, con bloques y mobs detrás. Comparan el error de color de usar siempre la superficie, siempre el fondo o el vector elegido.
- `hand`: la mano y su objeto.
- `clouds`: entre las nubes, por encima y con nubes planas, con el viento multiplicado por 400 para que un vector equivocado se note. Con `-Pnoclouds` la prueba debe suspender (queda en 6–66 %). En el horizonte las nubes planas miden menos de un píxel y la prueba no puede juzgarlas.
- `rain` y `snow`: qué parte de los píxeles que cambian de color queda marcada. Se exige el 95 % sin shaders. Con shaders solo se exige un 50 % de la lluvia, con la cámara quieta y si cambia más del 1 % de la pantalla; la nieve solo informa.
- `plants` y `waves` (solo con shaders): plantas, hojas, enredaderas y agua, con el reloj de Iris multiplicado por 20 para que un vector equivocado se note. El terreno escribe además qué punto de su textura muestra cada píxel, y el vector debe llevar a ese mismo punto en el frame anterior, con medio píxel de margen. `-Pnowaving` es el control: debe suspender.

| Shader | Plantas y hojas | Agua | Sin seguir el movimiento |
|---|---|---|---|
| Complementary Reimagined y Unbound | 99,97–99,98 % | 99,99–100 % | 28–39 % |
| Rethinking Voxels | 99,95–99,98 % | 100 % | 17–36 % |
| BSL | 99,96–99,97 % | 100 % | 14–20 % |
| Photon | 99,96–99,97 % | 100 % | 17–41 % |
| Solas | 99,94–99,95 % | no la mueve | 24–38 % |
| Bliss | 99,89–99,92 % | no la mueve | 15–17 % |
| Eclipse, con hierba 3D | 99,93–99,97 % | no la mueve | 14–16 % |

Con el reescalador encendido (`-Pupscaler=auto`) los siete dan entre 99,95 y 100 % en estas escenas, cada uno en una de las dos versiones.

La prueba exige el 99,9 % en todo el terreno de estas escenas y el 99,8 % en lo que se mueve. Lo que falla son bordes de hojas vistas de canto. En una muestra con Reimagined, Photon y Solas el vector coincidía ahí casi siempre (error menor de 0,1 píxeles) con el cálculo del propio shader. Se cuenta aparte lo que estaba tapado o se ve con menos de dos píxeles de ancho (hasta un 4,5 % de lo que se mueve).

| Píxeles estropeados que quedan marcados (cámara quieta – en movimiento) | Lluvia | Nieve |
|---|---|---|
| Vanilla | 98–99 % | 95–99,9 % |
| Photon | 91 – 89 % | 57 – 65 % |
| Bliss | 95 – 92 % | 89 – 93 % |
| Rethinking Voxels | 86 – 87 % | 99 – 90 % |
| BSL | 68 – 84 % | 99 – 96 % |
| Complementary Reimagined y Unbound | 69–75 – 85–89 % | 53–62 – 80–84 % |
| Solas | 62 – 59 % | 100 – 80 % |

Salvo en Photon, la lluvia de los shaders es tenue: con la cámara quieta cambia visiblemente menos del 0,6 % de la pantalla con lluvia y alrededor del 1 % como mucho con nieve.

Con el reescalador encendido, mover la imagen menos de un píxel ya cambia el color de algunos píxeles sin que llueva (1,5 % de la pantalla; 7,7 % con Sodium). La prueba mide eso en seco y lo descuenta.

`-Plods -Pmods=sodium,iris,distanthorizons` prueba los LODs: genera terreno, baja la distancia de dibujado y mide quieto, girando, volando y entre las nubes de Distant Horizons. Exige el 99,9 % en el terreno lejano y en sus nubes.

| Terreno lejano, peor escena | 26.4 | 26.3 |
|---|---|---|
| Sin shaders | 99,995 % | 99,994 % |
| Sin shaders, con reescalador | 99,991 % | 99,992 % |
| Los siete shaders, con reescalador | 99,991–99,995 % | 99,989–99,995 % |

Sin vectores queda en un 12 % girando y en un 50–65 % volando. Las nubes de Distant Horizons dan el 100 %, sin contar las que miden menos de un píxel. `-Pnolods` es el control: los LODs reciben el vector del cielo y la prueba suspende.

`-Ppainted -Pshader=...` prueba las nubes de los shaders. Suspende si el error pasa de 0,3 píxeles por fotograma y no mejora lo que se obtiene sin seguirlas; `-Pnoclouds` es su control.

Si Iris desactiva el shader porque algo no compila, todas las pruebas suspenden.

`-Pscenes=sky` prueba solo el cielo, `-Pscenes=waving` solo plantas y agua, y `-Pscenes=ground` todo lo demás.

Los controles `-Pnoobjects` y `-Pshifted` se detienen en la primera escena de objetos, así que no comprueban estas.

Complementary usa `-PshaderOptions=TAA_JITTER=0` y Rethinking Voxels `TAA_MODE=0`.

Un shader puede descartar un fragmento que sí aparece en el frame siguiente. Esto ocurre, por ejemplo, cuando Rethinking Voxels comprueba la profundidad de las nubes al dibujar partículas.

Si los cuatro píxeles anteriores muestran solo fondo más lejano, la prueba exige que el vector llegue a la posición proyectada dentro del redondeo de RG16F. Además, busca la profundidad esperada en esos mismos píxeles de las dos capas de geometría sin recortes que guardó en el frame anterior (margen del 0,01 %). El resultado indica estos aciertos como `geometry only`. Solo la prueba guarda esas capas. Se admite como máximo un 0,5 %.

`-Pshifted` es el control de esa vía: los vectores son coherentes pero están desplazados 5 cm, y la prueba debe suspender (queda en 72–77 %).

- `-Pupscaler=auto -Pquality=quality` repite las pruebas de vectores con el reescalador encendido; sin eso está apagado. La ventana crece para que el mundo conserve sus píxeles.
- `-Pupscale` compara cada reescalador con la imagen de cuatro veces más píxeles; `-Pways=native,fsr-quality` elige cuáles, y `-Pspeed` mide solo el tiempo a 4K.
- `-Pmiddle=off,fsr` guarda los fotogramas generados y los reales de ese momento para `tools/middle.py`; con `-Phand`, con la mano y la interfaz.
- `-Pgenerator=built_in,fsr,fsr3,xess` elige quién los hace en `-Pmiddle`, y uno solo en `-Plive`.
- `-Plive` los enseña de verdad: cuántos, con qué regularidad, la latencia y si aguanta cambios de tamaño, pantalla completa, VSync y dimensión. `-Pways=brief` solo mide; `-Psize` y `-Pfull`, el tamaño. No abras otro juego a la vez.
- `-Pframes` enciende la generación en las demás pruebas.
- `-Pcompare` guarda las imágenes que compara `tools/quality.py` (necesita `flip-evaluator`), y falla si dos reescaladores dan exactamente la misma; `-Pnight` lo hace de noche, `-Pnatural=42` en un mundo normal con esa semilla, `-Pways=fsr4` (o `fsr3`, `xess`, `own`, `fsr1`) mide solo ese, y `-Pways=tune`, `sharpness`, `signs`, `jump` o `taa` prueban texturas, nitidez, signos, teletransportes y el antialiasing del pack.
- `-Pusage` cambia ajustes, tamaño de ventana, tiempo y dimensión con el reescalador encendido.
- `-Pscale=72` usa una escala que no es de ninguna calidad.
- `-Pmenu`, con `-Pmods=sodium` o `sodium,iris`, abre la página de los ajustes de vídeo de Sodium y comprueba que muestra, cambia y guarda lo mismo que F8.
- `-Platency=3840x2160,1920x1080@60,1920x1080@vsync` mide la latencia y los FPS de cada modo por turnos, a ese tamaño y con ese límite. No abras otro juego a la vez. `-Pways=off,latencyflex` elige modos; `-Prounds` y `-Psettle`, cuántas veces se turnan y cuántos ticks se espera tras cada cambio. Las demás pruebas van sin reducción, salvo con `-PlowLatency=auto`.
- `-Prefresh` cambia ajustes, shader, packs y dimensión, y exige que apagar y encender el reescalador no mejore la imagen. Con `-Pways=auto` o `-Pways=own` prueba solo ese, para repartirla entre dos juegos.
- `-Pshadows`, con un shader, mide lo que se arrastran las sombras. `-Psharpness=0.7` fija la nitidez de `-Pupscale`.
- `-Plibraries` consigue los archivos de AMD e Intel desde el menú, como un jugador. Las demás pruebas los esperan en `.artifacts/libs`.
- `-Pslot=2` usa otra carpeta de juego, para abrir a la vez varias pruebas de la misma versión. Con 32 GB de memoria caben cuatro.
- `-Pcontrol` repite el recorrido con los pases de Vectorius apagados, para saber si un fallo es ajeno.
- `-Pperf` mide el coste con cientos de mobs, alternando Vectorius encendido y apagado; con `-Pscenes=plants` mide la vegetación, que se compara repitiendo con `-Pnoshadermotion`; con `-Pscenes=lods`, el terreno lejano y el cielo; `-Pjfr=C:/ruta/x.jfr` guarda además un perfil.
- `-Pscenes=effects` prueba la escena de la tabla de mods. Exige el 99,8 % en lo que se mueve y el 99,9 % en el resto.
- `-Pmods=a,b` instala mods de Modrinth; las versiones están en `versions/<mc>/test-mods.properties` y, las de NeoForge, en `neoforge/<mc>/test-mods.properties`. `-PmodFiles=C:/x.jar` añade los que no están allí, y `-Ppacks=C:/a.zip,C:/b.zip` activa packs de recursos.
- `-Pbaseline` solo abre el menú y un mundo; con `-Pwithout=vectorius` lo hace sin el mod.
- `-PtestJava` abre el juego con otro Java (25 o superior).
- `-Pnohand` usa modo espectador.
- Sin nada delante se abren todas las versiones a la vez. Con una basta anteponer su proyecto: `:mc26.4:runClientGameTest` es la de Fabric y `:neo26.4:runClientGameTest` la de NeoForge, con las mismas opciones.
- Las pruebas usan el sistema de Fabric (`fabric-client-gametest-api`). En NeoForge no existe, así que `neoforge/neoforge.gradle` lo compila desde sus fuentes y `src/neoforge-gametest` pone lo que habla con el cargador. Va solo en las pruebas, no en el jar.
- En NeoForge las pruebas quitan su pantalla de carga; `-PearlyScreen` la deja.

## Estructura

- `src/client`: código común. `src/fabric` y `src/neoforge`: cómo arranca en cada cargador y lo que responde a `Loader`, que elige al abrir el juego. Las clases propias de un cargador llevan su nombre (`FabricAccess`, `NeoForgeHudLayer`): al construir se comprueba que todas las demás salen idénticas compiladas contra los dos, y si no, no hay jar.
- `versions/<mc>/src`: solo lo que cambia entre versiones (`FullscreenPass`, `MovedQuadsPass`, `Readback`, algunos mixins), y dentro, en `fabric` y `neoforge`, lo que además cambia con el cargador (`FabricHudLayer`, `NeoForgeHudLayer`).
- `neoforge/`: compila y prueba contra NeoForge; lo suyo acaba en el jar que hace `versions/<mc>`. `gradle/test-run.gradle`: las opciones de las pruebas, comunes a los dos.
- `upscale`: resolución, jitter y todos los reescaladores.
- `native/dlss`: el puente con la biblioteca de NVIDIA.
- `latency`: medida y reducción de la latencia.
- `frames`: generación de fotogramas.
- `compat/iris`: integración opcional con Iris.
- `compat/dh`: integración opcional con Distant Horizons.

## Autoría y licencia

Copyright (c) 2026 diegus0504. Si usas su código o sus ideas, cita por favor a Vectorius y a su autor (es una petición, no una condición de la licencia).

[MPL-2.0](../LICENSE), salvo lo que dice [NOTICE.txt](../NOTICE.txt): FSR 1 (MIT), LatencyFleX (Apache 2.0) y `vectorius_dlss.dll`, que lleva código cerrado de NVIDIA.
