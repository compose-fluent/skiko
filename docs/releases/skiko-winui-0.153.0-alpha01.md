# skiko-winui 0.153.0-alpha01

Adapts the WinUI JVM and MinGW backends to Skiko 0.153.0, the Skiko version used
by Compose Multiplatform 1.13.0-alpha02. The upstream source is
`219af4abf792da15dca1fc859af7b8a3a3ce0755` (`v0.153.0`) and the Skia package is
`m153-e63f5d6129`.

The release retains the WinUI rendering, compositor scheduling, input,
accessibility peer reuse, and frame canvas-state isolation fixes from
`release-0.150.1`. The obsolete WinUI `RenderFactory` placeholder is removed
because upstream moved that implementation into its AWT source set.
Skottie follows the upstream module split and is no longer linked into the
WinUI core runtime. This release does not provide separate WinUI Skottie or
Graphite artifacts.

Both backend paths use stable kotlin-winrt 0.1.0 and require the existing
Kotlin 2.4 / JDK 25 toolchain.

This version was built and verified as an unsigned local publication rehearsal.
Validation results are recorded in `docs/releases/skiko-winui-0.153.0-validation.md`.
