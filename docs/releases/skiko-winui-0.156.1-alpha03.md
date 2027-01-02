# skiko-winui 0.156.1-alpha03

This Windows prerelease targets Compose Multiplatform 1.13.0. It includes
JetBrains Skiko v0.156.1 (`16bca5bed16bb926b6ae62c0a3fd937a7a159690`), Skia
`m156-6416302ae5` and Kotlin/WinRT `0.2.0`. The build uses Kotlin `2.4.20`.

## Highlights since `0.156.1-alpha02`

### HDR & wide-color SwapChains and display luminance info
- Added `WinUISurfaceColorFormat` (`SRGB_8888`, `SCRGB_F16` linear float16 with
  `DXGI_COLOR_SPACE_RGB_FULL_G10_NONE_P709`, and `SDR_1010102`) and fixed the
  Skia `RGBA_F16` surface color format mapping.
- Promoted `colorFormat`, `activeColorFormat`, `isHdrOutputSupported()`, and
  `hdrDisplayInfo()` onto `WinUISkiaLayerSurface` (and `WinUISkiaLayer`),
  supporting runtime format switching, graceful `SRGB_8888` fallback, and format
  preservation across D3D12 device-lost recovery.
- Added `WinUIHdrDisplayInfo` reporting `DXGI_OUTPUT_DESC1` HDR capability,
  bits per color, min/peak/max full-frame luminance (nits), desktop
  `DISPLAYCONFIG_SDR_WHITE_LEVEL` SDR white level (80 nits default on UWP
  AppContainer), and computed `hdrHeadroom`.
- Verified on real HDR hardware (`NVIDIA GeForce GTX 1660 SUPER`), including
  extended-range (> 1.0) linear float16 readback and live device-loss recovery
  on WinUI 3 JVM, WinUI 3 MinGW, and UWP MinGW.

### Direct3D 12 resilience & native UI Automation patterns
- Added automatic D3D12 WARP software fallback (with `-Dskiko.winui.forceWarp=true`
  override for testing/headless environments).
- Added automatic D3D12 Device Lost detection and bounded recovery across shared
  `WinUISharedDirect3D` devices, preserving the requested surface color format.
- Implemented 7 native WinRT UI Automation Pattern Providers on
  `WinUISkiaAutomationPeer`: `Invoke`, `Value`, `Toggle`, `RangeValue`,
  `ExpandCollapse`, `SelectionItem`, and `Scroll`.

### Windows ARM64 JVM native runtime
- Added architecture-aware native DLL selection in `WinUISkiaLayerNative` and
  `OsArch` (`windows-x64` / `windows-arm64`).
- Added `io.github.compose-fluent:skiko-winui-runtime-windows-arm64:0.156.1-alpha03`
  carrying cross-compiled ARM64 `skiko-windows-arm64.dll`, `skiko-winui.dll`,
  and `icudtl.dat`. (`winui-mingw` remains `mingwX64` as Kotlin 2.4 has no
  `mingwArm64` target.)

### Optional Skottie (Lottie) bindings for WinUI 3 & UWP
- Added framework-agnostic `io.github.compose-fluent:skiko-skottie-winui:0.156.1-alpha03`
  (`skiko-skottie-winui-jvm` and `skiko-skottie-winui-mingw`) providing
  `org.jetbrains.skia.skottie.*` and `org.jetbrains.skia.sksg.*`.
- Linked Skia `skottie`, `sksg`, and `jsonreader` native entry points directly
  into the core JVM and MinGW/UWP Skiko DLLs (no extra DLLs to stage, and core
  `skiko-winui-jvm` / `skiko-uwp-jvm` remain ABI-identical to upstream
  `skiko-awt` 0.156.1).

## Artifacts (13 total)

- **WinUI 3 (`Microsoft.UI.Xaml`, Windows App SDK `2.7.2`)**:
  `skiko-winui`, `skiko-winui-jvm`, `skiko-winui-windows`,
  `skiko-winui-runtime-windows-arm64`, `skiko-winui-mingw`,
  `skiko-winui-mingw-runtime`.
- **Experimental UWP (`Windows.UI.Xaml`)**:
  `skiko-uwp`, `skiko-uwp-jvm` (compile-only), `skiko-uwp-mingw`,
  `skiko-uwp-mingw-runtime`.
- **Optional Skottie extension (shared by WinUI 3 and UWP)**:
  `skiko-skottie-winui`, `skiko-skottie-winui-jvm`,
  `skiko-skottie-winui-mingw`.

Select exactly one core root (`skiko-winui` or `skiko-uwp`) and add
`skiko-skottie-winui` alongside it when Lottie playback is needed.

## Limitations

- `skiko-winui-runtime-windows-arm64` is cross-compiled and verified for JNI
  exports on Windows x64; execution on physical Windows ARM64 hardware has not
  yet been exercised.
- UWP uses `Windows.UI.Composition` and XAML input; desktop HWND touchpad hooks
  and Win32 `DISPLAYCONFIG_SDR_WHITE_LEVEL` are unavailable in AppContainer.
- For Native projects using Kotlin/WinRT `0.2.0`, include the two published
  cinterop classifiers (`winuiIndirectPointer` and `winuiMingwSkiaBridge`) during
  linking (see `samples/skiko-native-interop.gradle.kts`).
- Store certification and signed MSIX deployment remain open.
