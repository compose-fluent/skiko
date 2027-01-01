# skiko-winui 0.156.1-alpha01

This Windows x64 prerelease targets Compose Multiplatform 1.13.0. It includes
JetBrains Skiko v0.156.1 (16bca5bed16bb926b6ae62c0a3fd937a7a159690), Skia
m156-6416302ae5 and Kotlin/WinRT 0.2.0. The build uses Kotlin 2.4.20.

## Choose one XAML framework

- WinUI 3 applications use `io.github.compose-fluent:skiko-winui:0.156.1-alpha01`.
  Both winui-jvm and winui-mingw target Microsoft.UI.Xaml with Windows App SDK
  2.7.2. Use skiko-winui-windows for the JVM native runtime or
  skiko-winui-mingw-runtime for the Native runtime.
- Experimental UWP applications use `io.github.compose-fluent:skiko-uwp:0.156.1-alpha01`.
  Select WindowsApplicationModel.UWP, XamlFramework.UWP and
  WindowsAppSdkDeployment.None. Stage the skiko-uwp-mingw-runtime DLLs and ICU
  data with the mingwX64 app. The skiko-uwp-jvm artifact supports compilation
  only. OpenJDK WindowsPath.toRealPath() blocks JVM startup in AppContainer.

Both families expose the same Skiko packages. Keep exactly one family on the
classpath and in the app layout. Exclude upstream skiko-awt and its runtimes
when substituting the fork. The XAML host owns the UI thread and panel lifetime.

## Limitations

The UWP bridge uses the Windows SDK SwapChainPanel interface and XAML input.
Desktop HWND touchpad hooks are unavailable. The UWP Native sample passed
development AppX activation, drawing and resizing inside AppContainer on
Windows x64. Both WinUI sample hosts passed the same visual checks.
For Native projects using Kotlin/WinRT 0.2.0, follow the sample builds and
`samples/skiko-native-interop.gradle.kts` to include the two published
cinterop classifiers during linking. The toolkit demand variant omits them.

The prebuilt Skia and Kotlin/Native binaries still import desktop APIs.
Store certification, signed MSIX deployment and Compose application testing
remain open.
