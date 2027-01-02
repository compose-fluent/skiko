# Skia UWP sample

Build on Windows x64 with the Windows SDK, Kotlin/Native, JDK 25, NuGet and
UWP development package registration available. Publish the UWP artifacts
to the local BuildRepo first. Run from the fork root in PowerShell.

```powershell
.\gradlew.bat -p samples/SkiaUwpSample '-Pskiko.winui.version=0.156.1-alpha03' --max-workers=3 runWinAppPackageMingwX64MainDebugExecutable --detach
```

The toolkit registers a development AppX layout and activates the app.
Launching the executable directly bypasses this test. A successful run shows
the canvas size, a teal circle and a moving gold circle. Maximize and restore
to check that the content stays centered and the dimensions change.

The application uses Windows.UI.Xaml with no Windows App SDK deployment.
It stages both DLLs and ICU from skiko-uwp-mingw-runtime. The shared sample
script resolves the two published cinterop classifiers explicitly because
the Kotlin/WinRT 0.2.0 demand variant omits them. Keep these dependencies
when embedding the backend in another Native application with that toolkit.
The development manifest and logos are adapted from the Kotlin/WinRT UWP sample.
