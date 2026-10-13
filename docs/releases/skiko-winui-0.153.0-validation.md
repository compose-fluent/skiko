# Skiko WinUI 0.153.0 validation

Validated on 2026-10-13 on Windows x64, Microsoft OpenJDK 25.0.4.7,
Visual Studio 2026 MSVC x64 tools, Windows SDK 10.0.26100.0, Kotlin 2.4.0,
and stable kotlin-winrt 0.1.0. NuGet CLI was supplied on PATH.

## Source and adaptations

- Branch: `release-0.153.0`, based on the existing `release-0.150.1` WinUI
  adaptation at `f16ecf0be58d4c8695459a6db6fe680ece787304`.
- Official baseline: Skiko `v0.153.0`, commit
  `219af4abf792da15dca1fc859af7b8a3a3ce0755`.
- Skia: `m153-e63f5d6129`, matching that official tag.
- Replayed the official 0.150.1-to-0.153.0 source delta. The baseline is
  already in the parent branch's ancestry; source comparison against the
  official tag confirms shared Skia API and JVM bindings match upstream.
- Removed the obsolete WinUI `RenderFactory` actual after upstream moved
  that implementation into AWT. Both WinUI paths remain independent of AWT.
- Removed Skottie libraries from the WinUI core link and added m153's
  `raw_ptr`, `allocator_core`, and `allocator_base` libraries for both paths.
- Preserved Kotlin 2.4 compiler-plugin compatibility while adopting upstream's
  module-specific Wasm import names.
- Root `PLAN.md` was not changed.

## Passed checks

- Release tooling: 27 tests; upstream identity and Skia baseline verification.
- Both WinUI boundary checks; JVM main/test and MinGW main/test compilation.
- Public JVM signature comparison: all 393 Skia classes and companions in
  official `org.jetbrains.skiko:skiko-awt:0.153.0`, zero differences.
- JVM tests: 42 passed, covering Canvas (17), Path (11), Surface (5), and
  WinUI indirect pointer events/bindings (9).
- C++ indirect pointer parser/state tests.
- JVM window-hosted smoke: drawing, canvas-state isolation including failure
  recovery, resize/shrink, focus, D3D12 interop, accessibility peer/provider
  reuse, and idempotent close.
- MinGW native bridge smoke: all 5 tests passed.

Commands from the repository root, with JDK 25 and NuGet on PATH:

```powershell
python -B -m unittest discover -s scripts/tests
python scripts/skiko_winui_release.py verify --fetch-upstream
.\gradlew.bat '-Pskiko.winui.enabled=true' '-Pskiko.winui.mingw.enabled=true' '-Pskiko.winui.skipSamples=true' :skiko:checkWinuiAwtFreeBoundary :skiko:checkWinuiJvmApiClasspathBoundary :skiko:compileKotlinWinuiMingw :skiko:runWinuiIndirectPointerNativeTests :skiko:winuiJvmTest --tests 'org.jetbrains.skiko.winui.*' --tests 'org.jetbrains.skia.CanvasTest' --tests 'org.jetbrains.skia.PathTest' --tests 'org.jetbrains.skia.SurfaceTest' :skiko:runWinuiJvmSmoke :skiko:winuiMingwTest --tests 'org.jetbrains.skiko.winui.WinUIMingwNativeBridgeSmokeTest' --no-configuration-cache --no-daemon --max-workers=1
```

The local Python executable was the Codex bundled Python at
`C:/Users/Sanlorng/.cache/codex-runtimes/codex-primary-runtime/dependencies/python/python.exe`.
The JVM smoke used the existing self-contained runtime assets under
`samples/SkiaWinUISample/build/kotlin-winrt/application-layout/winuiJvm_main/package`.
On a fresh host those assets must first be provisioned by the sample build,
or supplied through `-Pskiko.winui.runtimeAssetsRoot=<directory>`.

## Publication rehearsal

Passed: release-mode compilation/linking and publication of all five
`0.153.0-alpha01` components to `skiko/build/repo`.

Passed: unsigned `bundle --dry-run`; 30 payload hashes/checksums, 13 Gradle
file references, all 3 runtime DLLs and their SHA-256 sidecars, and ICU bytes
matching the selected m153 package. Every packaged kotlin-winrt dependency
uses 0.1.0. The published JVM jar also matches all 393 official Skia JVM
class/companion signatures with zero differences.

```powershell
.\gradlew.bat '-Pskiko.winui.enabled=true' '-Pskiko.winui.mingw.enabled=true' '-Pskiko.winui.skipSamples=true' '-Pdeploy.release=true' :skiko:checkWinuiAwtFreeBoundary :skiko:checkWinuiJvmApiClasspathBoundary :skiko:publishSkikoWinuiToBuildRepo --no-configuration-cache --no-daemon --max-workers=1
python scripts/skiko_winui_release.py bundle --dry-run
```

Output: `skiko/build/rehearsal/0.153.0-alpha01/`, containing the rehearsal ZIP,
`release-manifest.json`, release notes, and `validation-report.json`. The
manifest marks the bundle `dryRun=true` and `publishable=false`; it is unsigned
and has not been uploaded. The final manifest identifies the committed source.

Local detailed logs are in `.agent_tmp/release-0.153.0-validation.log`,
`.agent_tmp/release-0.153.0-publish.log`, and
`.agent_tmp/release-0.153.0-release-abi.log`.

## Validation limits

The window-hosted MinGW sample was not run. MinGW validation covers native
bridge execution, compilation, and linking. Separate Skottie/Graphite WinUI
artifacts and other platform backends were not validated. Existing compiler
deprecation and WinRT source-set hierarchy warnings remain.

No remote upload or release tag is part of this rehearsal.
