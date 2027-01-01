# Windows x64 validation for 0.156.1-alpha01

Use Windows x64 with an interactive desktop, JDK 25, Python 3.10+, Gradle
9.5.0 (wrapper), NuGet on PATH, Visual Studio 2026 MSVC x64 and Windows SDK
10.0.26100.0. Run from the repository root in PowerShell. Build the two
frameworks sequentially. The toolkit selects a single framework per project.

## Baseline

The published [Compose 1.13.0 UI POM](https://repo.maven.apache.org/maven2/org/jetbrains/compose/ui/ui-desktop/1.13.0/ui-desktop-1.13.0.pom)
uses [ui-skiko-desktop 1.13.0](https://repo.maven.apache.org/maven2/org/jetbrains/compose/ui/ui-skiko-desktop/1.13.0/ui-skiko-desktop-1.13.0.pom).
Both skiko-awt and skiko-awt-runtime-all resolve to 0.156.1. The release verifier
checks v0.156.1 at 16bca5bed16bb926b6ae62c0a3fd937a7a159690 and Skia m156-6416302ae5.

```powershell
python -B -m unittest discover -s scripts/tests
python scripts/skiko_winui_release.py verify --fetch-upstream
```

## WinUI 3 smoke assets

The local run used a temporary staging project in `.agent_tmp/sdk156` with a
settings.gradle.kts using Maven Central, Gradle Plugin Portal and Google plugin repositories and this build.gradle.kts. It provides self-contained
Windows App SDK runtime files without an installed framework dependency.

```kotlin
import io.github.composefluent.windows.toolkit.gradle.WindowsPackageType
plugins {
    kotlin("multiplatform") version "2.4.20"
    id("io.github.compose-fluent.windows-toolkit") version "0.2.0"
}
repositories { mavenCentral() }
kotlin { jvmToolchain(25); jvm() }
windows {
    application {
        mainClass.set("SkiaWinUISample.MainKt")
        packageType.set(WindowsPackageType.None)
        selfContained()
    }
    packageReferences {
        windowsSdk("10.0.26100.0", includeExtensions = false)
        nugetPackage("Microsoft.WindowsAppSDK.WinUI", "2.7.2")
        nugetPackage("Microsoft.WindowsAppSDK.DWrite", "2.7.2")
    }
}
```

```powershell
.\gradlew.bat -p .agent_tmp/sdk156 stageWindowsPackageRuntimeAssetsJvmMain --max-workers=2
```

## Build and test

The Native test executable needs the C++ test helpers, even for a filtered run.
Run these commands independently of the release publication. In release mode
the Skia bridge deliberately omits TestHelpers.cc.

```powershell
.\gradlew.bat '-Pskiko.winui.enabled=true' '-Pskiko.winui.mingw.enabled=true' '-Pskiko.winui.skipSamples=true' '-Pdeploy.release=false' --console=plain :skiko:winuiMingwTest --tests 'org.jetbrains.skiko.winui.WinUIMingwNativeBridgeSmokeTest' --max-workers=4
.\gradlew.bat '-Pskiko.winui.enabled=true' '-Pskiko.winui.mingw.enabled=true' '-Pskiko.winui.skipSamples=true' '-Pdeploy.release=false' --console=plain '-Pskiko.winui.uwp=true' :skiko:winuiMingwTest --tests 'org.jetbrains.skiko.winui.WinUIMingwNativeBridgeSmokeTest' --max-workers=4
```

The recorded Native test runs also used `-I .agent_tmp/showlink.gradle`, a
diagnostic init script printing the test linker's library names. Both links
included skiko-cinterop-winuiIndirectPointer and skiko-cinterop-winuiMingwSkiaBridge.
The script has no effect on the build inputs and is optional.

Rehearse both publications locally, then compare the final Maven jars.

```powershell
.\gradlew.bat '-Pskiko.winui.enabled=true' '-Pskiko.winui.mingw.enabled=true' '-Pskiko.winui.skipSamples=true' '-Pdeploy.release=true' --console=plain "-Pskiko.winui.runtimeAssetsRoot=$pwd\.agent_tmp\sdk156\build\kotlin-winrt\intermediates\jvm_main\runtime-assets" :skiko:checkWinuiAwtFreeBoundary :skiko:checkWinuiJvmApiClasspathBoundary :skiko:compileKotlinWinuiJvm :skiko:compileKotlinWinuiMingw :skiko:publishSkikoWinuiToBuildRepo --max-workers=4 :skiko:runWinuiIndirectPointerNativeTests :skiko:winuiJvmTest --tests 'org.jetbrains.skiko.winui.*' --tests 'org.jetbrains.skia.CanvasTest' --tests 'org.jetbrains.skia.PathTest' --tests 'org.jetbrains.skia.SurfaceTest' :skiko:runWinuiJvmSmoke
.\gradlew.bat '-Pskiko.winui.enabled=true' '-Pskiko.winui.mingw.enabled=true' '-Pskiko.winui.skipSamples=true' '-Pdeploy.release=true' --console=plain '-Pskiko.winui.uwp=true' :skiko:checkWinuiAwtFreeBoundary :skiko:checkWinuiJvmApiClasspathBoundary :skiko:compileKotlinWinuiJvm :skiko:compileKotlinWinuiMingw :skiko:publishSkikoWinuiToBuildRepo --max-workers=4
curl.exe -fsSL https://repo.maven.apache.org/maven2/org/jetbrains/skiko/skiko-awt/0.156.1/skiko-awt-0.156.1.jar -o .agent_tmp/official156.jar
python -B scripts/check_skia_jvm_abi.py .agent_tmp/official156.jar skiko/build/repo/io/github/compose-fluent/skiko-winui-jvm/0.156.1-alpha01/skiko-winui-jvm-0.156.1-alpha01.jar skiko/build/repo/io/github/compose-fluent/skiko-uwp-jvm/0.156.1-alpha01/skiko-uwp-jvm-0.156.1-alpha01.jar
python scripts/skiko_winui_release.py bundle --dry-run
```

## UWP release gate

```powershell
llvm-readobj --file-headers --coff-imports skiko/build/uwp/bin/winuiMingw/releaseShared/skiko_winui.dll
llvm-readobj --file-headers --coff-imports skiko/build/uwp/bin/winuiMingw/releaseShared/skiko_winui_skia.dll
llvm-nm --undefined-only skiko/build/uwp/native/winuiMingw/windowsX64/skiko-winui-mingw-windows-x64.a
```

The UWP bridge excludes the desktop pointer hooks. The Skia DLL has the
AppContainer flag and omits WGL. Its linked dependencies still import USER32,
WINMM, LoadLibraryW and CreateFileA. The Kotlin/Native shared library imports
LoadLibraryA and lacks the AppContainer flag. Rebuild or replace incompatible
dependencies, then validate an MSIX inside AppContainer with the Windows App
Certification Kit. Exercise panel activation, resize, input, accessibility,
suspend/resume and teardown. These checks remain open. JVM startup in UWP is
blocked by OpenJDK WindowsPath.toRealPath().

## Local results

Windows x64 with JDK 25.0.4, Visual Studio 2026 18.12 MSVC tools and SDK 10.0.26100.0. The local
NuGet executable was on PATH via `.agent_tmp/tools`.

| Check | Result |
| --- | --- |
| Release Python tests and upstream verification | 31 tests passed. Tag, ancestry and Skia matched. |
| Toolkit self-contained runtime staging | Passed with 2.7.2 |
| AWT boundary and JVM API classpath | Passed for both frameworks |
| JVM and mingwX64 compilation, native bridges and shared DLLs | Passed for both frameworks |
| Native bridge tests | WinUI 6/6 and UWP 6/6 on desktop. No skipped tests. |
| WinUI C++ indirect pointer tests | Passed |
| WinUI JVM selection and interactive window smoke | 51/51 tests passed. Smoke reached window and layer disposal. |
| BuildRepo publication with release versions | Both passed. Nine publications in total. |
| Public Skia signatures and descriptors | 397 upstream classes and companions per JVM jar. Zero differences. |
| Unsigned bundle | Passed with dryRun=true and publishable=false |
| UWP packaged launch, Store certification, Compose application | Not run |
| Signed bundle, remote CI and uploads | Not run |

The initial combined release and Native test run failed to link the test-only
symbols. The separate commands above passed. Kotlin/Native generated api.cpp
emitted C99 initializer warnings. The ABI comparison covers public Skia JVM
signatures and descriptors only. It does not verify Compose rendering or
Kotlin/Native consumer compatibility.
