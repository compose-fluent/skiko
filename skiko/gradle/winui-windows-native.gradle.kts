import org.gradle.jvm.tasks.Jar
import java.security.MessageDigest

val uwp = providers.gradleProperty("skiko.winui.uwp").orNull == "true"
val isWindowsHost = System.getProperty("os.name").startsWith("Windows", ignoreCase = true)
val winuiNativeVsPath = providers.gradleProperty("skiko.winui.vsPath")
    .orElse(providers.environmentVariable("SKIKO_VSBT_PATH"))
val winuiNativeWindowsSdkVersion = providers.gradleProperty("skiko.winui.windowsSdkVersion")
    .orElse("10.0.26100.0")
val winuiNativeWindowsSdkRoot = providers.gradleProperty("skiko.winui.windowsSdkRoot")
    .orElse(providers.environmentVariable("WindowsSdkDir"))
    .orElse(providers.environmentVariable("WINDOWSSDKDIR"))
val winuiNativeWindowsSkiaDir = providers.gradleProperty("skiko.winui.windowsSkiaDir")
    .orElse(providers.environmentVariable("SKIKO_WINUI_WINDOWS_SKIA_DIR"))
val winuiNativeWindowsSkiaDirectory = winuiNativeWindowsSkiaDir
    .map { rootProject.file(it) }
    .orElse(tasks.named<Copy>("unzipSkiaReleaseWindowsX64").map { it.destinationDir })
val winuiSkikoWindowsDll = providers.gradleProperty("skiko.winui.windowsSkikoDll")
val winuiSkikoWindowsIcuData = providers.gradleProperty("skiko.winui.windowsIcuData")

val winuiJvmNativeSource = layout.projectDirectory.file("src/winuiJvmMain/cpp/windows/winuiRedrawer.cc")
val winuiIndirectPointerJvmNativeSource =
    layout.projectDirectory.file("src/winuiJvmMain/cpp/windows/winuiIndirectPointerInputJni.cc")
val winuiIndirectPointerNativeHeader =
    layout.projectDirectory.file("src/winuiMain/cpp/windows/winuiIndirectPointerInput.h")
val winuiIndirectPointerNativeSource =
    layout.projectDirectory.file("src/winuiMain/cpp/windows/winuiIndirectPointerInput.cc")
val winuiIndirectPointerNativeTestSource =
    layout.projectDirectory.file("src/winuiTest/cpp/windows/winuiIndirectPointerInputTest.cc")
val winuiIndirectPointerNativeTestOutputDir =
    layout.buildDirectory.dir("native/winuiIndirectPointerTest/windowsX64")
val winuiJvmNativeOutputDir = layout.buildDirectory.dir("native/winuiJvm/windowsX64")
val winuiJvmNativeResourceDir = layout.buildDirectory.dir("generated/winuiJvmNativeResources")
val winuiJvmNativeResourcePath = "org/jetbrains/skiko/winui/native/windows-x64"
val winuiMingwNativeOutputDir = layout.buildDirectory.dir("native/winuiMingw/windowsX64")
val winuiMingwNativeObjectsDir = winuiMingwNativeOutputDir.map { it.dir("obj") }
val winuiMingwNativeArchive = winuiMingwNativeOutputDir.map { it.file("skiko-winui-mingw-windows-x64.a") }
val winuiMingwLlvmDir = providers.gradleProperty("skiko.winui.mingw.llvmDir")
val winuiMingwSysroot = providers.gradleProperty("skiko.winui.mingw.sysroot")
val winuiKonanDataDir = providers.gradleProperty("konan.data.dir")
    .orElse(providers.environmentVariable("KONAN_DATA_DIR"))
    .orElse(providers.systemProperty("user.home").map { "$it/.konan" })
val winuiIncludeTestHelpers = providers.gradleProperty("deploy.release")
    .map { it != "true" }
    .orElse(true)
val winuiMingwSkikoNativeOutputDir = layout.buildDirectory.dir("native/winuiMingwSkiko/windowsX64")
val winuiMingwSkikoNativeObjectsDir = winuiMingwSkikoNativeOutputDir.map { it.dir("obj") }
val winuiMingwSkikoNativeDllFile = winuiMingwSkikoNativeOutputDir.map { it.file("skiko_winui_skia.dll") }
val winuiMingwSkikoNativeImportLibFile = winuiMingwSkikoNativeOutputDir.map { it.file("skiko_winui_skia.lib") }
val skikoWinuiWindowsRuntimeDir = layout.buildDirectory.dir("generated/skikoWinuiWindowsRuntime")
val skikoWinuiWindowsRuntimeDllName = "skiko-windows-x64.dll"
val skikoWinuiWindowsRuntimeIcuName = "icudtl.dat"
val winuiSkikoWindowsOutputDir = layout.buildDirectory.dir("native/skikoWinui/windowsX64")
val winuiSkikoWindowsDllFile = winuiSkikoWindowsOutputDir.map { it.file(skikoWinuiWindowsRuntimeDllName) }
val winuiSkikoWindowsCompatSource = layout.projectDirectory.file("src/winuiJvmMain/cpp/windows/msvcStlCompat.cc")
val skikoProjectDir = layout.projectDirectory.asFile

fun skikoProjectFile(path: String): File =
    skikoProjectDir.resolve(path)

fun Task.dependsOnIncludedSkikoWindowsSkia() {
    if (!winuiNativeWindowsSkiaDir.isPresent) {
        dependsOn("unzipSkiaReleaseWindowsX64")
    }
}

fun sha256(file: File): String {
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input ->
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            digest.update(buffer, 0, read)
        }
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
}

fun defaultWindowsIcuDataFile(): File? =
    winuiNativeWindowsSkiaDirectory.get()
        .resolve("out/Release-windows-x64/$skikoWinuiWindowsRuntimeIcuName")
        .takeIf(File::isFile)

fun defaultWindowsSkiaDir(): File? =
    winuiNativeWindowsSkiaDirectory.get()
        .takeIf { it.isDirectory && it.resolve("out/Release-windows-x64/skia.lib").isFile }

fun defaultVisualStudioPath(): File? {
    val configured = winuiNativeVsPath.orNull
        ?.let(::File)
        ?.takeIf { it.resolve("VC/Auxiliary/Build/vcvars64.bat").isFile }
    if (configured != null) {
        return configured
    }

    val vswhere = File("C:/Program Files (x86)/Microsoft Visual Studio/Installer/vswhere.exe")
    if (vswhere.isFile) {
        val output = runCatching {
            val process = ProcessBuilder(
                vswhere.absolutePath,
                "-latest",
                "-products",
                "*",
                "-requires",
                "Microsoft.VisualStudio.Component.VC.Tools.x86.x64",
                "-property",
                "installationPath",
            )
                .redirectErrorStream(true)
                .start()
            val text = process.inputStream.bufferedReader().readText().trim()
            if (process.waitFor() == 0) text else ""
        }.getOrDefault("")
        output
            .lineSequence()
            .map(::File)
            .firstOrNull { it.resolve("VC/Auxiliary/Build/vcvars64.bat").isFile }
            ?.let { return it }
    }

    return listOf(
        "D:/Program Files/Microsoft Visual Studio/2022/Community",
        "D:/Program Files/Microsoft Visual Studio/2022/BuildTools",
        "C:/Program Files/Microsoft Visual Studio/2022/Community",
        "C:/Program Files/Microsoft Visual Studio/2022/BuildTools",
        "C:/Program Files/Microsoft Visual Studio/2022/Enterprise",
        "C:/Program Files/Microsoft Visual Studio/2022/Professional",
    )
        .map(::File)
        .firstOrNull { it.resolve("VC/Auxiliary/Build/vcvars64.bat").isFile }
}

fun vcvars64Bat(): File =
    defaultVisualStudioPath()
        ?.resolve("VC/Auxiliary/Build/vcvars64.bat")
        ?: throw GradleException(
            "Visual Studio C++ tools were not found. Set -Pskiko.winui.vsPath=<Visual Studio installation path> " +
                "or SKIKO_VSBT_PATH to a directory containing VC/Auxiliary/Build/vcvars64.bat."
        )

fun defaultKonanDependencyDir(name: String): File? =
    File(winuiKonanDataDir.get())
        .resolve("dependencies")
        .takeIf(File::isDirectory)
        ?.listFiles()
        ?.filter { it.isDirectory && it.name.startsWith(name) }
        ?.maxByOrNull { it.name }

fun defaultMingwSysroot(): File? =
    defaultKonanDependencyDir("msys2-mingw-w64-x86_64")
        ?.resolve("x86_64-w64-mingw32")
        ?.takeIf(File::isDirectory)

fun defaultKonanLlvmDir(): File? =
    defaultKonanDependencyDir("llvm-")
        ?.resolve("bin")
        ?.takeIf { it.resolve("clang++.exe").isFile && it.resolve("llvm-ar.exe").isFile }

fun mingwCppIncludeDirs(sysroot: File): List<File> {
    val versionDir = sysroot.parentFile
        .resolve("include/c++")
        .listFiles()
        ?.filter(File::isDirectory)
        ?.maxByOrNull(File::getName)
        ?: throw GradleException("MinGW C++ standard-library headers were not found for '$sysroot'.")
    return listOf(
        versionDir,
        versionDir.resolve("x86_64-w64-mingw32"),
        versionDir.resolve("backward"),
    ).filter(File::isDirectory)
}

fun skikoWinuiMainSources(): List<File> {
    val sourceRoots = listOf(
        skikoProjectFile("src/commonMain/cpp/common"),
        skikoProjectFile("src/jvmMain/cpp/common"),
        skikoProjectFile("skiko-skottie/src/jvmMain/cpp/common"),
    ) + if (winuiIncludeTestHelpers.get()) {
        listOf(skikoProjectFile("src/jvmTest/cpp"))
    } else {
        emptyList()
    }
    val excluded = setOf(
        "awt_jni.cc",
        "jawt.cc",
        "openglapi.cc",
        "render.cc",
    )
    return sourceRoots
        .flatMap { root ->
            root.walkTopDown()
                .filter { file ->
                    file.isFile &&
                        file.extension in setOf("cc", "cpp") &&
                        file.name !in excluded
                }
                .toList()
        }
        .plus(winuiSkikoWindowsCompatSource.asFile)
        .sortedBy { it.absolutePath }
}

fun File.toResponseFilePath(): String = "\"${absolutePath.replace("\"", "\\\"")}\""

fun File.toCommandLinePath(): String = absolutePath.replace("\"", "\\\"")

fun File.toWinuiObjectName(): String =
    absolutePath
        .replace(skikoProjectDir.absolutePath, "")
        .replace(Regex("[^A-Za-z0-9]+"), "_")
        .trim('_')
        .let { "$it.obj" }

fun windowsSkiaIncludeDirs(skiaDir: File): List<File> = listOf(
    skiaDir,
    skiaDir.resolve("include"),
    skiaDir.resolve("include/core"),
    skiaDir.resolve("include/config"),
    skiaDir.resolve("include/codec"),
    skiaDir.resolve("include/effects"),
    skiaDir.resolve("include/encode"),
    skiaDir.resolve("include/gpu"),
    skiaDir.resolve("include/pathops"),
    skiaDir.resolve("include/ports"),
    skiaDir.resolve("include/svg"),
    skiaDir.resolve("include/utils"),
    skiaDir.resolve("modules/jsonreader"),
    skiaDir.resolve("modules/skottie/include"),
    skiaDir.resolve("modules/skparagraph/include"),
    skiaDir.resolve("modules/skresources/include"),
    skiaDir.resolve("modules/sksg/include"),
    skiaDir.resolve("modules/skshaper/include"),
    skiaDir.resolve("modules/skunicode/include"),
    skiaDir.resolve("modules/svg/include"),
    skiaDir.resolve("src/gpu"),
    skiaDir.resolve("src/base"),
    skiaDir.resolve("third_party/externals/angle2/include"),
    skiaDir.resolve("third_party/icu"),
    skiaDir.resolve("third_party/externals/icu/source/common"),
    skiaDir.resolve("third_party/externals/harfbuzz/src"),
)

fun windowsSdkRootFromRegistry(): File? {
    val keys = listOf(
        "HKLM\\SOFTWARE\\Microsoft\\Windows Kits\\Installed Roots",
        "HKLM\\SOFTWARE\\WOW6432Node\\Microsoft\\Windows Kits\\Installed Roots",
    )
    return keys.firstNotNullOfOrNull { key ->
        runCatching {
            val process = ProcessBuilder("reg", "query", key, "/v", "KitsRoot10")
                .redirectErrorStream(true)
                .start()
            val output = process.inputStream.bufferedReader().readText()
            val exitCode = process.waitFor()
            if (exitCode != 0) return@runCatching null
            output.lineSequence()
                .map { it.trim() }
                .firstOrNull { it.startsWith("KitsRoot10") }
                ?.split(Regex("\\s+"), limit = 3)
                ?.getOrNull(2)
                ?.let(::File)
                ?.takeIf(File::isDirectory)
        }.getOrNull()
    }
}

fun skikoWinuiNativeSourcesForMingwBridge(): List<File> {
    val sourceRoots = listOf(
        skikoProjectFile("src/commonMain/cpp/common"),
        skikoProjectFile("src/nativeJsMain/cpp"),
        skikoProjectFile("skiko-skottie/src/nativeJsMain/cpp"),
    ) + if (winuiIncludeTestHelpers.get()) {
        listOf(skikoProjectFile("src/nativeJsTest/cpp"))
    } else {
        emptyList()
    }
    val excluded = setOf(
        "render.cc",
    )
    return sourceRoots
        .flatMap { root ->
            root.walkTopDown()
                .filter { file ->
                    file.isFile &&
                        file.extension in setOf("cc", "cpp") &&
                        file.name !in excluded
                }
                .toList()
        }
        .plus(winuiSkikoWindowsCompatSource.asFile)
        .distinctBy { it.absolutePath }
        .sortedBy { it.absolutePath }
}

fun skikoWinuiNativeExportNames(sources: List<File>): List<String> {
    val exportRegex = Regex("""SKIKO_EXPORT\s+(?:[\w:<>*&]+\s+)+([A-Za-z_][A-Za-z0-9_]*)\s*(?:\(|$)""")
    val windowsExcludedExports = setOf(
        "skia_memGetByte",
        "skia_memSetByte",
        "skia_memGetChar",
        "skia_memSetChar",
        "skia_memGetShort",
        "skia_memSetShort",
        "skia_memGetInt",
        "skia_memSetInt",
        "skia_memGetFloat",
        "skia_memSetFloat",
        "skia_memGetDouble",
        "skia_memSetDouble",
    )
    return sources
        .flatMap { source ->
            source.readText()
                .replace("\r\n", "\n")
                .replace(Regex("""\s+"""), " ")
                .let { text -> exportRegex.findAll(text).map { it.groupValues[1] }.toList() }
        }
        .filterNot(windowsExcludedExports::contains)
        .distinct()
        .sorted()
}

fun windowsSdkRoot(): File =
    winuiNativeWindowsSdkRoot.orNull
        ?.let(::File)
        ?.takeIf(File::isDirectory)
        ?: windowsSdkRootFromRegistry()
        ?: throw GradleException(
            "Windows SDK root was not found. Set -Pskiko.winui.windowsSdkRoot=<Windows Kits 10 root> " +
                "or install a Windows SDK with KitsRoot10 registered."
        )

fun windowsSdkIncludeDirs(version: String): List<File> {
    val includeRoot = windowsSdkRoot().resolve("Include/$version")
    return listOf(
        includeRoot.resolve("shared"),
        includeRoot.resolve("ucrt"),
        includeRoot.resolve("um"),
        includeRoot.resolve("winrt"),
    )
}

fun windowsSdkLibDir(version: String): File =
    windowsSdkRoot().resolve("Lib/$version/um/x64")

fun runWinuiProcess(command: List<String>, workingDir: File? = null) {
    val output = StringBuilder()
    val processBuilder = ProcessBuilder(command)
        .redirectErrorStream(true)
    if (workingDir != null) {
        processBuilder.directory(workingDir)
    }
    val process = processBuilder.start()
    process.inputStream.bufferedReader().useLines { lines ->
        lines.forEach { line ->
            println(line)
            output.appendLine(line)
        }
    }
    val exitCode = process.waitFor()
    if (exitCode != 0) {
        throw GradleException(
            "Command failed with exit code $exitCode: ${command.joinToString(" ")}\n" +
                output.lines().takeLast(80).joinToString("\n")
        )
    }
}

fun skikoWinuiMainDefines(): List<String> = listOf(
    "SK_ALLOW_STATIC_GLOBAL_INITIALIZERS=1",
    "SK_FORCE_DISTANCE_FIELD_TEXT=0",
    "SK_GAMMA_APPLY_TO_A8",
    "SK_GAMMA_SRGB",
    "SK_SCALAR_TO_FLOAT_EXCLUDED",
    "SK_SUPPORT_GPU=1",
    "SK_GANESH",
    "SK_GL",
    "SK_SHAPER_HARFBUZZ_AVAILABLE",
    "SK_UNICODE_AVAILABLE",
    "SK_SHAPER_UNICODE_AVAILABLE",
    "SK_SUPPORT_OPENCL=0",
    "SK_USING_THIRD_PARTY_ICU",
    "U_DISABLE_RENAMING=0",
    "U_DISABLE_VERSION_SUFFIX=1",
    "U_HAVE_LIB_SUFFIX=1",
    "U_LIB_SUFFIX_C_NAME=_skiko",
    "NDEBUG",
    "SK_BUILD_FOR_WIN",
    "_CRT_SECURE_NO_WARNINGS",
    "_HAS_EXCEPTIONS=0",
    "WIN32_LEAN_AND_MEAN",
    "NOMINMAX",
    "SK_DIRECT3D",
)

fun skikoWinuiMainSkiaLibs(skiaLibDir: File): List<File> = listOf(
    "skottie.lib",
    "sksg.lib",
    "jsonreader.lib",
    "skia.lib",
    "skia_ganesh_ext.lib",
    "skunicode_core.lib",
    "skunicode_icu.lib",
    "skshaper.lib",
    "skparagraph.lib",
    "skresources.lib",
    "svg.lib",
    "icu.lib",
    "harfbuzz.lib",
    "png.lib",
    "jpeg.lib",
    "webp.lib",
    "webp_sse41.lib",
    "skcms.lib",
    "expat.lib",
    "wuffs.lib",
    "zlib.lib",
    "d3d12allocator.lib",
    // Skia m153 uses Chromium raw_ptr in SkSL on Windows, as in the upstream JVM build.
    // Do not link allocator_shim: it replaces global malloc.
    "raw_ptr.lib",
    "allocator_core.lib",
    "allocator_base.lib",
    "bentleyottmann.lib",
    "spirv_cross.lib",
).map { skiaLibDir.resolve(it) }

fun skikoWinuiMainSystemLibs(): List<String> = listOf(
    "Advapi32.lib",
    "Dwmapi.lib",
    "Gdi32.lib",
    "Ole32.lib",
    "Propsys.lib",
    "Shcore.lib",
    "Shlwapi.lib",
    "User32.lib",
    // partition_alloc (linked since Skia m151) calls timeGetTime.
    "Winmm.lib",
    "D3D12.lib",
    "Dxgi.lib",
    "D3DCompiler.lib",
    "OpenGL32.lib",
)

tasks.register("runWinuiIndirectPointerNativeTests") {
    group = "verification"
    description = "Builds and runs the synthetic WinUI indirect pointer parser/state tests."

    inputs.files(
        winuiIndirectPointerNativeHeader,
        winuiIndirectPointerNativeSource,
        winuiIndirectPointerNativeTestSource,
    )
    outputs.upToDateWhen { false }
    onlyIf { isWindowsHost }

    doLast {
        val outputDir = winuiIndirectPointerNativeTestOutputDir.get().asFile
        val outputExe = outputDir.resolve("winuiIndirectPointerInputTest.exe")
        val outputObj = outputDir.resolve("winuiIndirectPointerInputTest.obj")
        val coreObj = outputDir.resolve("winuiIndirectPointerInput.obj")
        val compileLog = outputDir.resolve("compile.log")
        val batchFile = outputDir.resolve("compile.cmd")
        val vcvars64 = vcvars64Bat()
        outputDir.mkdirs()

        batchFile.writeText(
            buildString {
                appendLine("@echo off")
                appendLine("setlocal")
                appendLine("call ${vcvars64.toResponseFilePath()} >nul || exit /b 1")
                appendLine(
                    "cl.exe /nologo /std:c++20 /EHsc /W4 /utf-8 " +
                        "/DWIN32_LEAN_AND_MEAN /DNOMINMAX " +
                        "/I${winuiIndirectPointerNativeHeader.asFile.parentFile.toResponseFilePath()} " +
                        "/Fo${coreObj.toResponseFilePath()} /c " +
                        winuiIndirectPointerNativeSource.asFile.toResponseFilePath() +
                        " || exit /b 1"
                )
                appendLine(
                    "cl.exe /nologo /std:c++20 /EHsc /W4 /utf-8 " +
                        "/DWIN32_LEAN_AND_MEAN /DNOMINMAX " +
                        "/I${winuiIndirectPointerNativeHeader.asFile.parentFile.toResponseFilePath()} " +
                        "/Fo${outputObj.toResponseFilePath()} /c " +
                        winuiIndirectPointerNativeTestSource.asFile.toResponseFilePath() +
                        " || exit /b 1"
                )
                appendLine(
                    "link.exe /NOLOGO /OUT:${outputExe.toResponseFilePath()} " +
                        "${coreObj.toResponseFilePath()} ${outputObj.toResponseFilePath()} " +
                        "User32.lib Comctl32.lib Ole32.lib || exit /b 1"
                )
            }
        )

        val compileExitCode = ProcessBuilder(
            "cmd.exe",
            "/d",
            "/s",
            "/c",
            "\"${batchFile.absolutePath}\"",
        )
            .redirectErrorStream(true)
            .redirectOutput(compileLog)
            .start()
            .waitFor()
        if (compileExitCode != 0) {
            throw GradleException(
                "WinUI indirect pointer native test compilation failed with exit code " +
                    "$compileExitCode.\n${compileLog.readText()}"
            )
        }

        runWinuiProcess(listOf(outputExe.absolutePath), workingDir = outputDir)
    }
}

fun jvmVcvars(arch: String): File {
    if (arch == "x64") return vcvars64Bat()
    val script = if (System.getProperty("os.arch").lowercase() in listOf("aarch64", "arm64"))
        "vcvarsarm64.bat" else "vcvarsamd64_arm64.bat"
    return vcvars64Bat().resolveSibling(script).also {
        if (!it.isFile) throw GradleException("Install MSVC ARM64 build tools: missing $it")
    }
}

fun registerJvmHelper(
    suffix: String,
    arch: String,
    output: Provider<Directory>,
) = tasks.register<Exec>("compileWinuiJvmNativeWindows$suffix") {
    group = "build"
    description = "Compiles the skiko-winui JVM Windows native helper without using Skiko AWT native sources."

    val nativeSources = listOf(
        winuiJvmNativeSource.asFile,
        winuiIndirectPointerJvmNativeSource.asFile,
        winuiIndirectPointerNativeSource.asFile,
    )
    inputs.files(nativeSources)
    inputs.file(winuiIndirectPointerNativeHeader)
    outputs.file(output.map { it.file("skiko-winui.dll") })

    onlyIf { isWindowsHost }

    doFirst {
        val jdkHome = File(System.getProperty("java.home"))
        val outputDir = output.get().asFile
        val outputDll = outputDir.resolve("skiko-winui.dll")
        val outputLib = outputDir.resolve("skiko-winui.lib")
        val vcvars = jvmVcvars(arch)

        outputDir.mkdirs()
        val objectFiles = nativeSources.map { source ->
            outputDir.resolve("${source.nameWithoutExtension}.obj")
        }
        val compileCommands = nativeSources.zip(objectFiles).map { (source, objectFile) ->
            listOf(
                "cl.exe",
                "/nologo",
                "/c",
                "/std:c++20",
                "/EHsc",
                "/utf-8",
                "/O2",
                "/DNDEBUG",
                "/DSK_DIRECT3D",
                "/I\"${jdkHome.resolve("include")}\"",
                "/I\"${jdkHome.resolve("include/win32")}\"",
                "/I\"${winuiIndirectPointerNativeHeader.asFile.parentFile}\"",
                "/Fo\"$objectFile\"",
                "\"$source\"",
            ).joinToString(" ")
        }
        val linkCommand = listOf(
            "link.exe",
            "/NOLOGO",
            "/DLL",
            "/MACHINE:$arch",
            "/OPT:REF",
            "/OPT:ICF",
            "/OUT:\"$outputDll\"",
            "/IMPLIB:\"$outputLib\"",
        ).plus(objectFiles.map { "\"$it\"" }).plus(
            listOf(
                "d3d12.lib",
                "dxgi.lib",
                "user32.lib",
                "comctl32.lib",
                "ole32.lib",
            )
        ).joinToString(" ")
        commandLine(
            "cmd.exe",
            "/c",
            "call \"$vcvars\" >nul && " +
                compileCommands.joinToString(" && ") +
                " && $linkCommand"
        )
    }
}

registerJvmHelper("X64", "x64", winuiJvmNativeOutputDir)
val armHelperDir = layout.buildDirectory.dir("native/winuiJvm/windowsArm64")
val armHelper = registerJvmHelper("Arm64", "arm64", armHelperDir)

val copyWinuiJvmNativeWindowsX64 by tasks.registering(Copy::class) {
    group = "build"
    description = "Copies the skiko-winui JVM Windows native helper into JVM resources."
    onlyIf { isWindowsHost }
    dependsOn("compileWinuiJvmNativeWindowsX64")

    from(winuiJvmNativeOutputDir.map { it.file("skiko-winui.dll") })
    into(winuiJvmNativeResourceDir.map { it.dir(winuiJvmNativeResourcePath) })
}

if (!uwp) tasks.named<Copy>("processWinuiJvmMainResources") {
    dependsOn(copyWinuiJvmNativeWindowsX64)
    from(winuiJvmNativeResourceDir)
}

if (!uwp) tasks.named<Copy>("winuiJvmProcessResources") {
    dependsOn(copyWinuiJvmNativeWindowsX64)
    from(winuiJvmNativeResourceDir)
}

val compileWinuiMingwNativeWindowsX64 by tasks.registering {
    group = "build"
    description = "Compiles the skiko-winui Kotlin/Native mingwX64 Direct3D bridge as a static archive."
    inputs.property("uwp", uwp)
    // On a clean host, provision LLVM and the MinGW sysroot before this prerequisite
    // of Kotlin/Native compilation runs. Explicit toolchains need no provisioning.
    if (isWindowsHost &&
        providers.gradleProperty("skiko.winui.mingw.enabled").map(String::toBoolean).getOrElse(true) &&
        (!winuiMingwLlvmDir.isPresent || !winuiMingwSysroot.isPresent)
    ) {
        dependsOn("downloadKotlinNativeDistribution")
    }

    val nativeSources = listOf(
        winuiJvmNativeSource.asFile,
        winuiIndirectPointerNativeSource.asFile,
    )
    inputs.files(nativeSources)
    inputs.file(winuiIndirectPointerNativeHeader)
    inputs.property("windowsSdkVersion", winuiNativeWindowsSdkVersion)
    inputs.property("mingwLlvmDir", winuiMingwLlvmDir.orNull ?: "")
    inputs.property("mingwSysroot", winuiMingwSysroot.orNull ?: "")
    inputs.property("konanDataDir", winuiKonanDataDir)
    outputs.file(winuiMingwNativeArchive)

    onlyIf { isWindowsHost }

    doLast {
        val llvmDir = winuiMingwLlvmDir.orNull
            ?.let(::File)
            ?: defaultKonanLlvmDir()
            ?: throw GradleException(
                "Kotlin/Native LLVM tools were not found. Set -Pskiko.winui.mingw.llvmDir=<dir with clang++.exe>."
            )
        val sysroot = winuiMingwSysroot.orNull
            ?.let(::File)
            ?: defaultMingwSysroot()
            ?: throw GradleException(
                "Kotlin/Native MinGW sysroot was not found. Set -Pskiko.winui.mingw.sysroot=<x86_64-w64-mingw32>."
            )
        val clang = llvmDir.resolve("clang++.exe")
        val ar = llvmDir.resolve("llvm-ar.exe")
        if (!clang.isFile) {
            throw GradleException("clang++.exe not found at '$clang'.")
        }
        if (!ar.isFile) {
            throw GradleException("llvm-ar.exe not found at '$ar'.")
        }

        val windowsSdkVersion = winuiNativeWindowsSdkVersion.get()
        val windowsSdkIncludes = windowsSdkIncludeDirs(windowsSdkVersion)
        val mingwCppIncludes = mingwCppIncludeDirs(sysroot)
        val missingWindowsIncludes = windowsSdkIncludes.filterNot(File::isDirectory)
        if (missingWindowsIncludes.isNotEmpty()) {
            throw GradleException(
                "Windows SDK include directories were not found for $windowsSdkVersion:\n" +
                    missingWindowsIncludes.joinToString("\n")
            )
        }

        val outputDir = winuiMingwNativeOutputDir.get().asFile
        val objectsDir = winuiMingwNativeObjectsDir.get().asFile
        val objectFiles = nativeSources.map { source ->
            objectsDir.resolve("${source.nameWithoutExtension}.o")
        }
        val archiveFile = winuiMingwNativeArchive.get().asFile
        outputDir.mkdirs()
        objectsDir.mkdirs()

        nativeSources.zip(objectFiles).forEach { (source, objectFile) ->
            runWinuiProcess(
                listOf(
                    clang.absolutePath,
                    "-target",
                    "x86_64-w64-windows-gnu",
                    "--sysroot=${sysroot.absolutePath}",
                    "-c",
                    "-std=c++20",
                    "-O2",
                    "-fno-exceptions",
                    "-fno-rtti",
                    "-DSK_DIRECT3D",
                    "-DSKIKO_WINUI_MINGW",
                    "-DCOM_NO_WINDOWS_H",
                    "-DWINVER=0x0A00",
                    "-D_WIN32_WINNT=0x0A00",
                    "-DWIN32_LEAN_AND_MEAN",
                    "-DNOMINMAX",

                    "-I${winuiIndirectPointerNativeHeader.asFile.parentFile.absolutePath}",
                ) +
                    (if (uwp) listOf("-DSKIKO_UWP", "-DSKIKO_WINUI_UWP") else emptyList()) +
                    mingwCppIncludes.flatMap { listOf("-isystem", it.absolutePath) } +
                    windowsSdkIncludes.flatMap { listOf("-idirafter", it.absolutePath) } +
                    listOf(
                        "-I${sysroot.resolve("include").absolutePath}",
                        "-o",
                        objectFile.absolutePath,
                        source.absolutePath,
                    )
            )
        }

        if (archiveFile.isFile) {
            archiveFile.delete()
        }
        runWinuiProcess(
            listOf(
                ar.absolutePath,
                "crs",
                archiveFile.absolutePath,
            ) + objectFiles.map(File::getAbsolutePath)
        )
    }
}

val compileWinuiMingwSkikoNativeWindowsX64 by tasks.registering {
    group = "build"
    description = "Builds the MSVC ABI Skia C-export bridge DLL/import library used by winui-mingw."

    val sources = skikoWinuiNativeSourcesForMingwBridge()
    inputs.files(sources)
    inputs.dir(skikoProjectFile("src/commonMain/cpp/common/include"))
    inputs.property("uwp", uwp)
    inputs.dir(skikoProjectFile("src/nativeJsMain/cpp"))
    inputs.dir(winuiNativeWindowsSkiaDirectory)
    outputs.file(winuiMingwSkikoNativeDllFile)
    outputs.file(winuiMingwSkikoNativeImportLibFile)

    onlyIf { isWindowsHost }
    dependsOnIncludedSkikoWindowsSkia()

    doLast {
        val skiaDir = defaultWindowsSkiaDir()
            ?: throw GradleException("Skia Windows Release-x64 dependency was not found under skiko/dependencies/skia.")
        val skiaLibDir = skiaDir.resolve("out/Release-windows-x64")
        val missingLibs = skikoWinuiMainSkiaLibs(skiaLibDir).filterNot(File::isFile)
        if (missingLibs.isNotEmpty()) {
            throw GradleException("Missing Skia libraries:\n${missingLibs.joinToString("\n")}")
        }

        val vcvars64 = vcvars64Bat()
        if (!vcvars64.isFile) {
            throw GradleException("vcvars64.bat not found at '$vcvars64'.")
        }

        val outputDir = winuiMingwSkikoNativeOutputDir.get().asFile
        val objectsDir = winuiMingwSkikoNativeObjectsDir.get().asFile
        val dll = winuiMingwSkikoNativeDllFile.get().asFile
        val importLib = winuiMingwSkikoNativeImportLibFile.get().asFile
        val defFile = outputDir.resolve("skiko_winui_skia.def")
        val batchFile = outputDir.resolve("compile-winui-mingw-skia-bridge.cmd")
        val logFile = outputDir.resolve("compile-winui-mingw-skia-bridge.log")
        val setupLogFile = outputDir.resolve("compile-winui-mingw-skia-bridge-setup.log")
        val launcherLogFile = outputDir.resolve("compile-winui-mingw-skia-bridge-launcher.log")
        val linkResponseFile = outputDir.resolve("link-winui-mingw-skia-bridge.rsp")
        outputDir.mkdirs()
        objectsDir.mkdirs()

        val includeDirs = windowsSkiaIncludeDirs(skiaDir) + listOf(
            skikoProjectFile("src/commonMain/cpp/common/include"),
            skikoProjectFile("src/nativeJsMain/cpp"),
        )
        val objectFiles = sources.map { source -> objectsDir.resolve(source.toWinuiObjectName()) }
        val compileResponseFiles = sources.zip(objectFiles).map { (source, obj) ->
            val responseFile = objectsDir.resolve("${obj.nameWithoutExtension}.rsp")
            responseFile.writeText(
                buildString {
                    appendLine("/nologo")
                    appendLine("/c")
                    appendLine("/std:c++20")
                    appendLine("/O2")
                    appendLine("/Zc:inline")
                    appendLine("/utf-8")
                    appendLine("/GR-")
                    appendLine("/FS")
                    appendLine("/MT")
                    if (uwp) appendLine("/DSKIKO_UWP")
                    skikoWinuiMainDefines().forEach { appendLine("/D$it") }
                    includeDirs.filter(File::isDirectory).forEach { appendLine("/I${it.toResponseFilePath()}") }
                    appendLine("/Fo${obj.toResponseFilePath()}")
                    appendLine(source.toResponseFilePath())
                }
            )
            source to responseFile
        }

        defFile.writeText(
            buildString {
                appendLine("LIBRARY skiko_winui_skia")
                appendLine("EXPORTS")
                skikoWinuiNativeExportNames(sources).forEach { appendLine("    $it") }
            }
        )

        linkResponseFile.writeText(
            buildString {
                appendLine("/NOLOGO")
                appendLine("/DLL")
                if (uwp) appendLine("/APPCONTAINER")
                appendLine("/DEBUG")
                appendLine("/OPT:REF")
                appendLine("/OPT:ICF")
                appendLine("/OUT:${dll.toResponseFilePath()}")
                appendLine("/IMPLIB:${importLib.toResponseFilePath()}")
                appendLine("/DEF:${defFile.toResponseFilePath()}")
                appendLine("/alternatename:__std_search_1=skiko_winui___std_search_1")
                appendLine("/alternatename:__std_find_first_of_trivial_pos_1=skiko_winui___std_find_first_of_trivial_pos_1")
                appendLine("/alternatename:__std_remove_8=skiko_winui___std_remove_8")
                objectFiles.forEach { appendLine(it.toResponseFilePath()) }
                skikoWinuiMainSkiaLibs(skiaLibDir).forEach { appendLine(it.toResponseFilePath()) }
                // Resolve Skia's SystemParametersInfoW through the app API contract on UWP.
                if (uwp) appendLine("WindowsApp.lib")
                skikoWinuiMainSystemLibs()
                    .filterNot { uwp && it in setOf("OpenGL32.lib", "User32.lib") }
                    .forEach { appendLine(it) }
            }
        )

        batchFile.writeText(
            buildString {
                appendLine("@echo off")
                appendLine("setlocal")
                appendLine("set \"LOG=${logFile.toCommandLinePath()}\"")
                appendLine("set \"SETUP_LOG=${setupLogFile.toCommandLinePath()}\"")
                appendLine("echo Starting winui-mingw Skia bridge build > \"%LOG%\"")
                appendLine("echo Initializing MSVC environment > \"%SETUP_LOG%\"")
                appendLine("call ${vcvars64.toResponseFilePath()} >> \"%SETUP_LOG%\" 2>&1 || goto :fail")
                appendLine("where clang-cl.exe >> \"%LOG%\" 2>&1 && set \"CL_CMD=clang-cl.exe\"")
                appendLine("if not defined CL_CMD where cl.exe >> \"%LOG%\" 2>&1 && set \"CL_CMD=cl.exe\"")
                appendLine("if not defined CL_CMD goto :fail")
                appendLine("where lld-link.exe >> \"%LOG%\" 2>&1 && set \"LINK_CMD=lld-link.exe\"")
                appendLine("if not defined LINK_CMD where link.exe >> \"%LOG%\" 2>&1 && set \"LINK_CMD=link.exe\"")
                appendLine("if not defined LINK_CMD goto :fail")
                appendLine("echo Using compiler %CL_CMD% >> \"%LOG%\"")
                appendLine("echo Using linker %LINK_CMD% >> \"%LOG%\"")
                compileResponseFiles.forEach { (source, responseFile) ->
                    appendLine("echo cl ${source.name} >> \"%LOG%\"")
                    appendLine("%CL_CMD% @${responseFile.toResponseFilePath()} >> \"%LOG%\" 2>&1 || goto :fail")
                }
                appendLine("echo link ${dll.name} >> \"%LOG%\"")
                appendLine("%LINK_CMD% @${linkResponseFile.toResponseFilePath()} >> \"%LOG%\" 2>&1 || goto :fail")
                appendLine("exit /b 0")
                appendLine(":fail")
                appendLine("set EXIT_CODE=%ERRORLEVEL%")
                appendLine("exit /b %EXIT_CODE%")
            }
        )

        val exitCode = ProcessBuilder("cmd.exe", "/d", "/s", "/c", "\"${batchFile.absolutePath}\"")
            .redirectErrorStream(true)
            .redirectOutput(ProcessBuilder.Redirect.appendTo(launcherLogFile))
            .start()
            .waitFor()
        if (exitCode != 0) {
            val nativeLog = if (logFile.isFile) {
                logFile.readLines()
                    .takeLast(240)
                    .joinToString(System.lineSeparator())
            } else {
                "<missing native log>"
            }
            val setupLog = if (setupLogFile.isFile) {
                setupLogFile.readLines()
                    .takeLast(80)
                    .joinToString(System.lineSeparator())
            } else {
                "<missing setup log>"
            }
            logger.lifecycle(
                """
                winui-mingw Skia bridge compile failed.
                exitCode=$exitCode
                batchFile=${batchFile.absolutePath}
                logFile=${logFile.absolutePath}
                setupLogFile=${setupLogFile.absolutePath}
                launcherLogFile=${launcherLogFile.absolutePath}
                ---- native log ----
                $nativeLog
                ---- setup log ----
                $setupLog
                """.trimIndent()
            )
            throw GradleException("winui-mingw Skia C ABI bridge compilation failed with exit code $exitCode.")
        }
    }
}

fun registerJvmSkiko(
    suffix: String,
    arch: String,
    skia: Provider<File>,
    output: Provider<Directory>,
) = tasks.register("compileWinuiSkikoWindows$suffix") {
    group = "build"
    description = "Builds the AWT-free skiko-winui Windows JVM Skiko native runtime DLL."

    val sources = skikoWinuiMainSources()
    inputs.files(sources)
    inputs.dir(skikoProjectFile("src/commonMain/cpp/common/include"))
    inputs.dir(skikoProjectFile("src/jvmMain/cpp/common"))
    inputs.dir(skikoProjectFile("skiko-skottie/src/jvmMain/cpp/common"))
    if (arch == "x64") dependsOnIncludedSkikoWindowsSkia()
    else if (!providers.gradleProperty("skiko.winui.windowsArm64SkiaDir").isPresent) {
        dependsOn("unzipSkiaReleaseWindowsArm64")
    }
    inputs.dir(skia)
    val dllFile = output.map { it.file("skiko-windows-$arch.dll") }
    outputs.file(dllFile)

    onlyIf {
        isWindowsHost
    }

    doLast {
        val skiaDir = skia.get()
        val skiaLibDir = skiaDir.resolve("out/Release-windows-$arch")
        val missingLibs = skikoWinuiMainSkiaLibs(skiaLibDir).filterNot(File::isFile)
        if (missingLibs.isNotEmpty()) {
            throw GradleException("Missing Skia libraries:\n${missingLibs.joinToString("\n")}")
        }

        val jdkHome = File(System.getProperty("java.home"))
        val vcvars = jvmVcvars(arch)

        val outputDir = output.get().asFile
        val objectsDir = outputDir.resolve("obj")
        val dll = dllFile.get().asFile
        val importLib = outputDir.resolve("skiko-windows-$arch.lib")
        val batchFile = outputDir.resolve("compile-skiko-winui-windows.cmd")
        val logFile = outputDir.resolve("compile-skiko-winui-windows.log")
        val setupLogFile = outputDir.resolve("compile-skiko-winui-windows-setup.log")
        val launcherLogFile = outputDir.resolve("compile-skiko-winui-windows-launcher.log")
        val linkResponseFile = outputDir.resolve("link-skiko-winui-windows.rsp")
        outputDir.mkdirs()
        objectsDir.mkdirs()
        val includeDirs = windowsSkiaIncludeDirs(skiaDir) + listOf(
            jdkHome.resolve("include"),
            jdkHome.resolve("include/win32"),
            skikoProjectFile("src/commonMain/cpp/common/include"),
            skikoProjectFile("src/jvmMain/cpp/common"),
            skikoProjectFile("src/jvmMain/cpp/include"),
            skikoProjectFile("skiko-skottie/src/jvmMain/cpp/common/skottie"),
        )
        val objectFiles = sources.map { source -> objectsDir.resolve(source.toWinuiObjectName()) }
        val compileResponseFiles = sources.zip(objectFiles).map { (source, obj) ->
            val responseFile = objectsDir.resolve("${obj.nameWithoutExtension}.rsp")
            responseFile.writeText(
                buildString {
                    appendLine("/nologo")
                    appendLine("/c")
                    appendLine("/std:c++20")
                    appendLine("/O2")
                    appendLine("/Zc:inline")
                    appendLine("/utf-8")
                    appendLine("/GR-")
                    appendLine("/FS")
                    appendLine("/MT")
                    skikoWinuiMainDefines().forEach { appendLine("/D$it") }
                    includeDirs.filter(File::isDirectory).forEach { appendLine("/I${it.toResponseFilePath()}") }
                    appendLine("/Fo${obj.toResponseFilePath()}")
                    appendLine(source.toResponseFilePath())
                }
            )
            source to responseFile
        }

        linkResponseFile.writeText(
            buildString {
                appendLine("/NOLOGO")
                appendLine("/DLL")
                appendLine("/MACHINE:$arch")
                appendLine("/DEBUG")
                appendLine("/OPT:REF")
                appendLine("/OPT:ICF")
                // interop.hh declares the helpers shared with Skiko extension modules as dllimport,
                // and this DLL is the one defining them.
                appendLine("/ignore:4217")
                appendLine("/OUT:${dll.toResponseFilePath()}")
                appendLine("/IMPLIB:${importLib.toResponseFilePath()}")
                appendLine("/alternatename:__std_search_1=skiko_winui___std_search_1")
                appendLine("/alternatename:__std_find_first_of_trivial_pos_1=skiko_winui___std_find_first_of_trivial_pos_1")
                appendLine("/alternatename:__std_remove_8=skiko_winui___std_remove_8")
                objectFiles.forEach { appendLine(it.toResponseFilePath()) }
                skikoWinuiMainSkiaLibs(skiaLibDir).forEach { appendLine(it.toResponseFilePath()) }
                skikoWinuiMainSystemLibs().forEach { appendLine(it) }
            }
        )

        batchFile.writeText(
            buildString {
                appendLine("@echo off")
                appendLine("setlocal")
                appendLine("set \"LOG=${logFile.toCommandLinePath()}\"")
                appendLine("set \"SETUP_LOG=${setupLogFile.toCommandLinePath()}\"")
                appendLine("echo Starting WinUI Skiko native build > \"%LOG%\"")
                appendLine("echo Initializing MSVC environment > \"%SETUP_LOG%\"")
                appendLine("call ${vcvars.toResponseFilePath()} >> \"%SETUP_LOG%\" 2>&1 || goto :fail")
                // clang-cl on PATH may default to the x64 host even after vcvarsamd64_arm64.
                if (arch == "arm64") appendLine("set \"CL_CMD=cl.exe\"")
                else appendLine("where clang-cl.exe >> \"%LOG%\" 2>&1 && set \"CL_CMD=clang-cl.exe\"")
                appendLine("if not defined CL_CMD where cl.exe >> \"%LOG%\" 2>&1 && set \"CL_CMD=cl.exe\"")
                appendLine("if not defined CL_CMD goto :fail")
                if (arch == "arm64") appendLine("set \"LINK_CMD=link.exe\"")
                else appendLine("where lld-link.exe >> \"%LOG%\" 2>&1 && set \"LINK_CMD=lld-link.exe\"")
                appendLine("if not defined LINK_CMD where link.exe >> \"%LOG%\" 2>&1 && set \"LINK_CMD=link.exe\"")
                appendLine("if not defined LINK_CMD goto :fail")
                appendLine("echo Using compiler %CL_CMD% >> \"%LOG%\"")
                appendLine("echo Using linker %LINK_CMD% >> \"%LOG%\"")
                compileResponseFiles.forEach { (source, responseFile) ->
                    appendLine("echo cl ${source.name} >> \"%LOG%\"")
                    appendLine("%CL_CMD% @${responseFile.toResponseFilePath()} >> \"%LOG%\" 2>&1 || goto :fail")
                }
                appendLine("echo link ${dll.name} >> \"%LOG%\"")
                appendLine("%LINK_CMD% @${linkResponseFile.toResponseFilePath()} >> \"%LOG%\" 2>&1 || goto :fail")
                appendLine("exit /b 0")
                appendLine(":fail")
                appendLine("set EXIT_CODE=%ERRORLEVEL%")
                appendLine("exit /b %EXIT_CODE%")
            }
        )

        val exitCode = ProcessBuilder("cmd.exe", "/d", "/s", "/c", "\"${batchFile.absolutePath}\"")
            .redirectErrorStream(true)
            .redirectOutput(ProcessBuilder.Redirect.appendTo(launcherLogFile))
            .start()
            .waitFor()
        if (exitCode != 0) {
            val nativeLog = if (logFile.isFile) {
                logFile.readLines()
                    .takeLast(240)
                    .joinToString(System.lineSeparator())
            } else {
                "<missing native log>"
            }
            val setupLog = if (setupLogFile.isFile) {
                setupLogFile.readLines()
                    .takeLast(80)
                    .joinToString(System.lineSeparator())
            } else {
                "<missing setup log>"
            }
            val batchTail = batchFile.readLines()
                .takeLast(40)
                .joinToString(System.lineSeparator())
            logger.lifecycle(
                """
                WinUI native compile failed.
                exitCode=$exitCode
                batchFile=${batchFile.absolutePath}
                logFile=${logFile.absolutePath}
                setupLogFile=${setupLogFile.absolutePath}
                launcherLogFile=${launcherLogFile.absolutePath}
                logExists=${logFile.isFile}
                logLength=${if (logFile.isFile) logFile.length() else 0}
                ---- native log ----
                $nativeLog
                ---- setup log ----
                $setupLog
                ---- batch tail ----
                $batchTail
                """.trimIndent()
            )
            throw GradleException("WinUI-owned Skiko Windows runtime compilation failed with exit code $exitCode.")
        }
    }
}

val compileWinuiSkikoWindowsX64 = registerJvmSkiko("X64", "x64", winuiNativeWindowsSkiaDirectory, winuiSkikoWindowsOutputDir)
val armSkia = providers.gradleProperty("skiko.winui.windowsArm64SkiaDir")
    .map { rootProject.file(it) }
    .orElse(tasks.named<Copy>("unzipSkiaReleaseWindowsArm64").map { it.destinationDir })
val armOutput = layout.buildDirectory.dir("native/skikoWinui/windowsArm64")
val armSkiko = registerJvmSkiko("Arm64", "arm64", armSkia, armOutput)

val armChecksum = layout.buildDirectory.file("generated/winuiArm64/skiko-windows-arm64.dll.sha256")
val armDll = armOutput.map { it.file("skiko-windows-arm64.dll") }
val checksumArmRuntime = tasks.register("checksumWinuiWindowsArm64Runtime") {
    dependsOn(armSkiko)
    inputs.file(armDll)
    outputs.file(armChecksum)
    doLast {
        armChecksum.get().asFile.writeText(sha256(armDll.get().asFile) + "\n")
    }
}

tasks.register<Jar>("skikoWinuiWindowsArm64RuntimeJar") {
    group = "build"
    description = "Packages both ARM64 DLLs and ICU for winui-jvm."
    dependsOn(armHelper, armSkiko)
    archiveBaseName.set("skiko-winui-runtime-windows-arm64")
    dependsOn(checksumArmRuntime)
    from(armDll)
    from(armChecksum)
    from(armSkia.map { it.resolve("out/Release-windows-arm64/icudtl.dat") })
    from(armHelperDir.map { it.file("skiko-winui.dll") }) {
        into("org/jetbrains/skiko/winui/native/windows-arm64")
    }
}

val prepareSkikoWinuiWindowsRuntimeResources by tasks.registering {
    group = "build"
    description = "Prepares the AWT-free skiko-winui Windows JVM runtime resources at the Skiko loader root."
    if (!winuiSkikoWindowsDll.isPresent) {
        dependsOn(compileWinuiSkikoWindowsX64)
    }

    inputs.file(winuiSkikoWindowsDll.map { rootProject.file(it) }.orElse(winuiSkikoWindowsDllFile.map { it.asFile }))
    inputs.property("winuiSkikoWindowsIcuData", winuiSkikoWindowsIcuData.orNull ?: "")
    inputs.property("winuiNativeWindowsSkiaDir", winuiNativeWindowsSkiaDir.orNull ?: "")
    inputs.file(winuiSkikoWindowsIcuData.map { rootProject.file(it) }
        .orElse(winuiNativeWindowsSkiaDirectory.map { it.resolve("out/Release-windows-x64/$skikoWinuiWindowsRuntimeIcuName") }))
    outputs.dir(skikoWinuiWindowsRuntimeDir)

    doLast {
        val dll = winuiSkikoWindowsDll.orNull
            ?.let { rootProject.file(it) }
            ?: winuiSkikoWindowsDllFile.get().asFile
        if (!dll.isFile) {
            throw GradleException("WinUI Skiko Windows DLL not found: $dll")
        }

        val icuData = winuiSkikoWindowsIcuData.orNull
            ?.let { rootProject.file(it) }
            ?: defaultWindowsIcuDataFile()
            ?: throw GradleException(
                "Missing Windows ICU data. Set -Pskiko.winui.windowsIcuData=<path to $skikoWinuiWindowsRuntimeIcuName> " +
                    "or use -Pskiko.winui.windowsSkiaDir=<Skia Windows package> with out/Release-windows-x64/$skikoWinuiWindowsRuntimeIcuName."
            )
        if (!icuData.isFile) {
            throw GradleException("Windows ICU data file not found: $icuData")
        }

        val outputDir = skikoWinuiWindowsRuntimeDir.get().asFile
        delete(outputDir)
        outputDir.mkdirs()

        copy {
            from(dll)
            into(outputDir)
            rename { skikoWinuiWindowsRuntimeDllName }
        }
        copy {
            from(icuData)
            into(outputDir)
            rename { skikoWinuiWindowsRuntimeIcuName }
        }

        outputDir.resolve("$skikoWinuiWindowsRuntimeDllName.sha256")
            .writeText("${sha256(dll)}\n")
    }
}

tasks.register<Jar>("skikoWinuiWindowsRuntimeJar") {
    group = "build"
    description = "Builds skiko-winui-windows.jar with the WinUI-owned Skiko Windows native runtime."
    dependsOn(prepareSkikoWinuiWindowsRuntimeResources)

    archiveBaseName.set("skiko-winui-windows")
    from(skikoWinuiWindowsRuntimeDir)
}
