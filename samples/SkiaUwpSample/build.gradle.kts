import io.github.composefluent.windows.toolkit.gradle.WindowsApplicationModel
import io.github.composefluent.windows.toolkit.gradle.WindowsAppSdkDeployment

plugins {
    kotlin("multiplatform") version "2.4.20"
    id("io.github.compose-fluent.windows-toolkit") version "0.2.0"
}

repositories {
    maven(layout.projectDirectory.dir("../../skiko/build/repo"))
    mavenCentral()
}

val skikoVersion = providers.gradleProperty("skiko.winui.version").getOrElse("0.156.1-alpha03")
val runtimeAssets by configurations.creating { isTransitive = false }
dependencies { runtimeAssets("io.github.compose-fluent:skiko-uwp-mingw-runtime:$skikoVersion") }
val assets = layout.buildDirectory.dir("skikoRuntime")
val unpackRuntime by tasks.registering(Sync::class) {
    from(provider { zipTree(runtimeAssets.singleFile) })
    include("uwp-mingw/windows-x64/*")
    into(assets)
}

kotlin {
    mingwX64 { binaries.executable() }
    sourceSets.commonMain.dependencies {
        implementation("io.github.compose-fluent:skiko-uwp:$skikoVersion")
    }
}

windows {
    application {
        applicationModel = WindowsApplicationModel.UWP
        windowsAppSdkDeployment = WindowsAppSdkDeployment.None
        mainClass = "skia.uwp.MainKt"
        executableBaseName = "SkiaUwpSample"
        minWindowsVersion = "10.0.19041.0"
        for (name in listOf("icudtl.dat", "skiko_winui_skia.dll", "skiko_winui.dll")) {
            runtimeAsset(assets.get().file("uwp-mingw/windows-x64/$name").asFile)
        }
    }
    packageReferences {
        windowsSdk("10.0.26100.0", includeExtensions = false)
        type("Windows.UI.Xaml.Application")
        type("Windows.UI.Xaml.Window")
        type("Windows.UI.Xaml.Controls.Frame")
    }
}
tasks.matching { it.name.startsWith("stageWindowsPackageRuntimeAssets") ||
    it.name.startsWith("stageWinAppPackage") }.configureEach { dependsOn(unpackRuntime) }

extra["skikoNativeCoordinates"] = "io.github.compose-fluent:skiko-uwp-mingw:$skikoVersion"
apply(from = "../skiko-native-interop.gradle.kts")

afterEvaluate {
    configurations.findByName("skikoInterops")?.let { interops ->
        tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinNativeLink>().configureEach {
            libraries.from(interops)
        }
    }
}
