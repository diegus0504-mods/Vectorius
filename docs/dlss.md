# Building the bridge to DLSS

NVIDIA gives the interface of DLSS only as a library to be linked, so Java cannot call it. `native/dlss/vectorius_dlss.cpp` turns it into plain functions, and compiled it becomes `vectorius_dlss.dll`.

That file has code of NVIDIA inside. Their license lets it be distributed as part of an application, as the released jars do, but not on its own, so it is not in this repository.

To build it you need Windows, the C++ tools of Visual Studio, the [DLSS SDK 310.9.16](https://github.com/NVIDIA/DLSS/tree/v310.9.16) and the [Vulkan headers 1.4.309](https://github.com/KhronosGroup/Vulkan-Headers/tree/v1.4.309):

```
mkdir src\dlss\resources\vectorius\dlss
native\dlss\build.bat C:\path\to\DLSS C:\path\to\Vulkan-Headers\include src\dlss\resources\vectorius\dlss
gradlew build
```

The released jars are built [by GitHub](../.github/workflows/build.yml), bridge included. The build is reproducible: with exactly the same compiler, the result is the same file, byte by byte. The one in 0.1.0 was made with the compiler 19.44.35230 and its SHA-1 is `d974e85a4def3ab963d5758f9fc2ed2840b7d75a`.

Without it, the jar is built all the same and DLSS shows up as not available.
