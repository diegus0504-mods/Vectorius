@echo off
rem Copyright (c) 2026 diegus0504
rem
rem This Source Code Form is subject to the terms of the Mozilla Public
rem License, v. 2.0. If a copy of the MPL was not distributed with this
rem file, You can obtain one at https://mozilla.org/MPL/2.0/.
rem Builds vectorius_dlss.dll. Usage: build.bat <NVIDIA DLSS SDK> <Vulkan-Headers>\include <output directory>
rem   https://github.com/NVIDIA/DLSS (310.9.16) and https://github.com/KhronosGroup/Vulkan-Headers (1.4.309)
rem The result goes to src/dlss/resources/vectorius/dlss, which goes into the jar of the mod.
setlocal
for /f "usebackq tokens=*" %%i in (`"%ProgramFiles(x86)%\Microsoft Visual Studio\Installer\vswhere.exe" -products * -latest -property installationPath`) do set VS=%%i
call "%VS%\VC\Auxiliary\Build\vcvars64.bat" >nul || exit /b 1
cl /nologo /std:c++17 /O2 /MT /W3 /EHsc /LD /I "%~1\include" /I "%~2" /Fo"%TEMP%\\" /Fe"%~3\vectorius_dlss.dll" "%~dp0vectorius_dlss.cpp" ^
  "%~1\lib\Windows_x86_64\x64\nvsdk_ngx_s.lib" advapi32.lib user32.lib shell32.lib /link /Brepro /NOIMPLIB /NOEXP
