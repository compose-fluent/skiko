import org.gradle.jvm.tasks.Jar
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.tasks.KotlinNativeLink
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.skiko.build.context.skikoSourceSetHierarchyTemplate

plugins {
    kotlin("multiplatform")
    `maven-publish`
    signing
}

val uwp = providers.gradleProperty("skiko.winui.uwp").orNull == "true"
val mingwEnabled = providers.gradleProperty("skiko.winui.mingw.enabled").orNull != "false"
if (uwp) layout.buildDirectory.set(layout.projectDirectory.dir("build/uwp"))

repositories {
    maven("https://central.sonatype.com/repository/maven-snapshots/") {
        mavenContent { snapshotsOnly() }
    }
    mavenCentral()
    google()
}

kotlin {
    applyHierarchyTemplate(skikoSourceSetHierarchyTemplate)
    val target = providers.gradleProperty("skiko.winui.jvmTarget").getOrElse("25")
    jvmToolchain(providers.gradleProperty("skiko.winui.jvmToolchain").getOrElse(target).toInt())
    compilerOptions.freeCompilerArgs.addAll("-Xexpect-actual-classes", "-opt-in=org.jetbrains.skiko.InternalSkikoApi")
    jvm("winuiJvm") {
        compilerOptions.jvmTarget.set(JvmTarget.fromTarget(target))
    }
    if (mingwEnabled) {
        mingwX64("winuiMingw") {
            compilerOptions.freeCompilerArgs.addAll(
                "-opt-in=kotlinx.cinterop.ExperimentalForeignApi",
                "-opt-in=kotlin.native.SymbolNameIsInternal",
            )
        }
    }
    sourceSets {
        // Applications choose either core backend. Keep both out of published dependencies.
        commonMain.dependencies { compileOnly(project(":")) }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(project(":"))
            implementation(project(":test-utils"))
        }
        named("jvmMain") {
            kotlin.exclude("**/SkottieLibrary.kt")
        }
        named("winuiJvmTest") {
            dependencies {
                implementation(kotlin("test-junit"))
                implementation(libs.coroutines.test)
            }
        }
    }
}

tasks.named<Test>("winuiJvmTest") {
    val runtime = when (System.getProperty("os.arch").lowercase()) {
        "arm64", "aarch64" -> "skikoWinuiWindowsArm64RuntimeJar"
        else -> "skikoWinuiWindowsRuntimeJar"
    }
    classpath += files(rootProject.tasks.named<Jar>(runtime))
    jvmArgs("--enable-native-access=ALL-UNNAMED")
}

if (mingwEnabled) {
    // The toolkit exposes header-only KLIBs to consumers. Native executables need the
    // core implementation and the matching generated WinRT method bodies at link time.
    val core = rootProject.extensions.getByType<KotlinMultiplatformExtension>()
        .targets.getByName("winuiMingw").compilations.getByName("main")
    tasks.named<KotlinNativeLink>("linkDebugTestWinuiMingw") {
        val dependencies = libraries.filter {
            !it.name.endsWith("-reference.klib") &&
                !it.invariantSeparatorsPath.contains("/kotlin-winrt/native-header/")
        }
        dependsOn(":debugTestWinRTDemandImplementation")
        libraries.setFrom(dependencies, core.output.classesDirs,
            rootProject.layout.buildDirectory.dir("kotlin-winrt/native-demand/debugTest").map {
                it.asFileTree.matching { include("*.klib") }
            })
    }

    // The core cinterop carries the import library. Stage its matching DLL and ICU beside the test.
    val runtime = tasks.register<Copy>("copySkottieMingwTestRuntime") {
        dependsOn("linkDebugTestWinuiMingw", ":compileWinuiMingwSkikoNativeWindowsX64")
        from(rootProject.layout.buildDirectory.file("native/winuiMingwSkiko/windowsX64/skiko_winui_skia.dll"))
        from(providers.gradleProperty("skiko.winui.windowsSkiaDir")
            .orElse(providers.environmentVariable("SKIKO_WINUI_WINDOWS_SKIA_DIR"))
            .map { rootProject.file(it) }
            .orElse(rootProject.tasks.named<Copy>("unzipSkiaReleaseWindowsX64").map { it.destinationDir })
            .map { it.resolve("out/Release-windows-x64/icudtl.dat") })
        into(layout.buildDirectory.dir("bin/winuiMingw/debugTest"))
    }
    tasks.named("winuiMingwTest") { dependsOn(runtime) }
}

if (!uwp) apply(from = rootProject.file("gradle/winui-publishing.gradle.kts"))
