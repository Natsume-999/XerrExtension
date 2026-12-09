# OpenGL shader review

Run from the project root with JDK 21 and LWJGL 3.3.3 (core, GLFW and OpenGL jars with Windows natives). The Gradle cache must contain Kotlin 2.2.20 and its compiler dependencies. The review compiles the hover injector in isolation.

```powershell
.\harness\shader-review\run-review.ps1 -LwjglRoot 'D:\path\to\.minecraft\libraries\org\lwjgl'
```

`-XerrRoot` and `-VanillaFixtures` override the installed Xerr pack and Rafter shader fixtures used by default. The driver compiles and links original and hover-injected programs. The matrix covers the shared text programs for 1.21.6, 1.21.9 and 26.1, the GUI, world, see-through and grayscale variants for 26.2 and 26.3, and representative 26.3 OIT variants. The driver also checks that the injected 26.3 GUI shader draws both sides of the former tooltip boundary.

Generated and preprocessed GLSL, individual driver messages and totals are under `build/shader-review`. The review requires a desktop session that can create a hidden GLFW window. Minecraft's resource loader, draw calls and gameplay rendering are outside the harness.
