# skiko-winui 0.156.1-alpha02

This Windows x64 prerelease targets Compose Multiplatform 1.13.0. It includes
JetBrains Skiko v0.156.1 (`16bca5bed16bb926b6ae62c0a3fd937a7a159690`), Skia
`m156-6416302ae5` and Kotlin/WinRT `0.2.0`. The build uses Kotlin `2.4.20`.

## Highlights since `0.156.1-alpha01`

### DirectComposition `SpriteVisual` rendering & `transparency` control (breaking)
- Replaced `SwapChainPanel`, `ISwapChainPanelNative`, and the `opacity = 0.999999`
  workaround with DirectComposition `SpriteVisual` + `CompositionSurfaceBrush`
  (`ICompositorSwapChainInterop` on WinUI 3, `ICompositorInterop` on UWP).
- Replaced `WinUISkiaLayerSurface.renderPanel: SwapChainPanel` with
  `renderHost: FrameworkElement`.
- Added `WinUISkiaLayerSurface.transparency: Boolean` (default `true`):
  - `true` uses `DXGI_ALPHA_MODE_PREMULTIPLIED` at full `opacity = 1.0` with an
    outset non-rectangular clip to preserve `MicaBackdrop`/`DesktopAcrylicBackdrop`
    blending across resize, maximize, and restore without clipping edge or corner
    pixels.
  - `false` uses `DXGI_ALPHA_MODE_IGNORE` with no clip for opaque windows
    (eligible for hardware MPO / Independent Flip).
  - Switching `transparency` at runtime safely recreates the swap chain and
    rebinds the composition surface.
- Switched to `CompositionStretch.None`, top-left alignment, physical-pixel
  sprite sizing and inverse sprite scaling, eliminating `SetMatrixTransform`
  and preserving `SpriteVisual`, `CompositionSurfaceBrush`, and
  `ICompositionSurface` across `ResizeBuffers`.

### Rendering, input, and runtime performance fixes
- Fixed D3D12 back-buffer fence indexing in `skiko_winui_getBufferIndex` with
  monotonic fence values so `syncCpu = false` genuinely overlaps CPU and GPU by
  one frame instead of stalling on the previous frame on the UI thread.
- Switched compositor-paced frames to `Present(0, 0)` (relying on
  `CompositionTarget.rendering` as the single VSync clock) and coalesced resize
  requests.
- Cached `PointerPointProperties`, `position`, and `deviceType` per pointer
  event, queried pen/touch/wheel properties only when applicable, and removed
  per-key-event list allocations in `WinUIKeyboardModifierState`.
- Compiled `skiko-winui.dll` (JVM) with `/O2`, `/DNDEBUG`, `/OPT:REF`, and
  `/OPT:ICF`, and switched JVM DLL extraction to a SHA-256 content-hashed cache.
- Replaced `WinUILock` busy-spin on MinGW with a reentrant Win32
  `CRITICAL_SECTION`, disabled the no-op JVM 10-second GPU cleanup timer,
  replaced `std::vector::erase(begin())` in indirect-pointer history with
  bounded deques + `GetPointerDeviceRects` caching, and cached accessibility
  models/nodes, UWP capability checks, and default locale.

## Choose one XAML framework

- WinUI 3 applications use `io.github.compose-fluent:skiko-winui:0.156.1-alpha02`.
  Both `winui-jvm` and `winui-mingw` target `Microsoft.UI.Xaml` with Windows App
  SDK `2.7.2`. Use `skiko-winui-windows` for the JVM native runtime or
  `skiko-winui-mingw-runtime` for the Native runtime.
- Experimental UWP applications use `io.github.compose-fluent:skiko-uwp:0.156.1-alpha02`.
  Select `WindowsApplicationModel.UWP`, `XamlFramework.UWP` and
  `WindowsAppSdkDeployment.None`. Stage the `skiko-uwp-mingw-runtime` DLLs and
  ICU data with the `mingwX64` app. The `skiko-uwp-jvm` artifact supports
  compilation only.

Both families expose the same Skiko packages. Keep exactly one family on the
classpath and in the app layout. Exclude upstream `skiko-awt` and its runtimes
when substituting the fork.

## Limitations

- UWP uses `Windows.UI.Composition` and XAML input; desktop HWND touchpad hooks
  are unavailable.
- For Native projects using Kotlin/WinRT `0.2.0`, include the two published
  cinterop classifiers (`winuiIndirectPointer` and `winuiMingwSkiaBridge`) during
  linking (see `samples/skiko-native-interop.gradle.kts`).
- Store certification and signed MSIX deployment remain open.
