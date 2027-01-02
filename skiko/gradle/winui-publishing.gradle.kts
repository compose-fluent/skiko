import org.jetbrains.skiko.build.utils.*
import org.gradle.api.publish.PublishingExtension
import org.gradle.api.publish.maven.MavenPublication
import org.gradle.api.publish.maven.MavenPom
import org.gradle.api.publish.maven.tasks.PublishToMavenRepository
import org.gradle.api.tasks.Exec
import org.gradle.jvm.tasks.Jar
import org.gradle.plugins.signing.SigningExtension

plugins.apply("signing")

val uwp = providers.gradleProperty("skiko.winui.uwp").orNull == "true"
val skottie = project.name == "skiko-skottie"
val publishArm64 = !skottie && !uwp && providers.gradleProperty("skiko.winui.publishArm64").orNull == "true"
val artifactBase = if (skottie) "skiko-skottie-winui" else if (uwp) "skiko-uwp" else "skiko-winui"
val frameworkName = if (skottie) "Skottie for WinUI and UWP" else if (uwp) "UWP" else "WinUI"

val skikoRelease = SkikoWinuiRelease.load(rootProject)
val skikoVersion = providers.provider { SkikoProperties(rootProject).deployVersion }
val skikoWinuiGroup = providers.gradleProperty("skiko.winui.group")
    .orElse("io.github.compose-fluent")
val mavenCentralSnapshotUrl = providers.gradleProperty("skiko.winui.mavenCentralSnapshotUrl")
    .orElse("https://central.sonatype.com/repository/maven-snapshots/")
val hasSigningKey = providers.gradleProperty("signingInMemoryKey")
    .map(String::isNotBlank)
    .orElse(false)
val hasSigningPassword = providers.gradleProperty("signingInMemoryKeyPassword")
    .map(String::isNotBlank)
    .orElse(false)
val winuiMingwEnabled = providers.gradleProperty("skiko.winui.mingw.enabled")
    .map(String::toBoolean)
    .orElse(true)

fun MavenPom.configureUpstreamIdentity() {
    properties.put("skiko.upstream.version", skikoRelease.upstreamVersion)
    properties.put("skiko.upstream.tag", skikoRelease.upstreamTag)
    properties.put("skiko.upstream.commit", skikoRelease.upstreamCommit)
    scm { tag.set(if (SkikoProperties(rootProject).isRelease) skikoRelease.tag else "HEAD") }
}

val verifySkikoWinuiRelease = tasks.register<Exec>("verifySkikoWinuiRelease") {
    group = "verification"
    description = "Checks that the pinned upstream Skiko commit is included in this release."
    workingDir(rootProject.file(".."))
    commandLine("git", "merge-base", "--is-ancestor", skikoRelease.upstreamCommit, "HEAD")
    isIgnoreExitValue = true
    doFirst {
        check(skikoVersion.get() == skikoRelease.version) {
            "Use -Pdeploy.release=true and the configured ${skikoRelease.version} release version."
        }
        logger.lifecycle("Checking upstream ${skikoRelease.upstreamTag} (${skikoRelease.upstreamCommit})")
    }
    doLast {
        check(executionResult.get().exitValue == 0) {
            "Merge pinned Skiko ${skikoRelease.upstreamTag} (${skikoRelease.upstreamCommit}) before releasing."
        }
    }
}

tasks.withType<PublishToMavenRepository>().configureEach {
    if (name.endsWith("ToMavenCentralRepository")) {
        doFirst {
            check(skikoVersion.get().endsWith("-SNAPSHOT")) {
                "MavenCentral is the SNAPSHOT repository. Use the release workflow to upload a Central Portal bundle."
            }
        }
    }
    if (name.endsWith("ToBuildRepoRepository") && SkikoProperties(rootProject).isRelease) {
        dependsOn(verifySkikoWinuiRelease)
    }
}

tasks.register<Jar>("skikoWinuiJavadocJar") {
    group = "build"
    description = "Builds an empty skiko-winui javadoc jar for Maven Central publication."
    archiveBaseName.set("${artifactBase}")
    archiveClassifier.set("javadoc")
}

tasks.register<Jar>("skikoWinuiJvmJavadocJar") {
    group = "build"
    description = "Builds an empty skiko-winui-jvm javadoc jar for Maven Central publication."
    archiveBaseName.set("${artifactBase}-jvm")
    archiveClassifier.set("javadoc")
}

tasks.register<Jar>("skikoWinuiMingwJavadocJar") {
    group = "build"
    description = "Builds an empty skiko-winui-mingw javadoc jar for Maven Central publication."
    archiveBaseName.set("${artifactBase}-mingw")
    archiveClassifier.set("javadoc")
}

tasks.register<Jar>("skikoWinuiWindowsRuntimeSourcesJar") {
    group = "build"
    description = "Builds the skiko-winui Windows x64 runtime sources jar for Maven publication."
    archiveBaseName.set("skiko-winui-windows")
    archiveClassifier.set("sources")
}

tasks.register<Jar>("skikoWinuiWindowsRuntimeJavadocJar") {
    group = "build"
    description = "Builds an empty skiko-winui Windows x64 runtime javadoc jar for Maven Central publication."
    archiveBaseName.set("skiko-winui-windows")
    archiveClassifier.set("javadoc")
}

tasks.register<Jar>("skikoWinuiWindowsArm64RuntimeSourcesJar") {
    group = "build"
    description = "Builds the skiko-winui Windows ARM64 runtime sources jar for Maven publication."
    archiveBaseName.set("skiko-winui-runtime-windows-arm64")
    archiveClassifier.set("sources")
}

tasks.register<Jar>("skikoWinuiWindowsArm64RuntimeJavadocJar") {
    group = "build"
    description = "Builds an empty skiko-winui Windows ARM64 runtime javadoc jar for Maven Central publication."
    archiveBaseName.set("skiko-winui-runtime-windows-arm64")
    archiveClassifier.set("javadoc")
}

tasks.register<Jar>("skikoWinuiMingwRuntimeSourcesJar") {
    group = "build"
    description = "Builds the skiko-winui mingw runtime sources jar for Maven publication."
    archiveBaseName.set("${artifactBase}-mingw-runtime")
    archiveClassifier.set("sources")
}

tasks.register<Jar>("skikoWinuiMingwRuntimeJavadocJar") {
    group = "build"
    description = "Builds an empty skiko-winui mingw runtime javadoc jar for Maven Central publication."
    archiveBaseName.set("${artifactBase}-mingw-runtime")
    archiveClassifier.set("javadoc")
}

extensions.configure<PublishingExtension>("publishing") {
    repositories {
        maven {
            name = "BuildRepo"
            url = rootProject.file("build/repo").toURI()
        }
        maven {
            name = "MavenCentral"
            url = uri(mavenCentralSnapshotUrl.get())
            credentials {
                username = providers.gradleProperty("mavenCentralUsername").orNull
                password = providers.gradleProperty("mavenCentralPassword").orNull
            }
        }
    }
    publications {
        fun MavenPublication.configureSkikoWinuiPom(
            displayName: String,
            displayDescription: String,
            javadocJarTaskName: String,
        ) {
            groupId = skikoWinuiGroup.get()
            version = skikoVersion.get()
            artifact(tasks.named(javadocJarTaskName))
            pom {
                configureUpstreamIdentity()
                name.set(displayName)
                description.set(displayDescription)
                url.set("https://github.com/compose-fluent/skiko")
                licenses {
                    license {
                        name.set("Apache License, Version 2.0")
                        url.set("https://www.apache.org/licenses/LICENSE-2.0")
                    }
                }
                developers {
                    developer {
                        id.set("composefluent")
                        name.set("Compose Fluent")
                        url.set("https://github.com/compose-fluent")
                    }
                }
                scm {
                    url.set("https://github.com/compose-fluent/skiko")
                    connection.set("scm:git:git://github.com/compose-fluent/skiko.git")
                    developerConnection.set("scm:git:ssh://git@github.com/compose-fluent/skiko.git")
                }
            }
        }

        named("kotlinMultiplatform", MavenPublication::class.java) {
            configureSkikoWinuiPom(
                displayName = "Skiko $frameworkName",
                displayDescription = if (skottie) "Kotlin Skottie and SkSG bindings for WinUI and UWP" else "AWT-free Skiko $frameworkName backend",
                javadocJarTaskName = "skikoWinuiJavadocJar",
            )
            artifactId = "${artifactBase}"
        }
        named("winuiJvm", MavenPublication::class.java) {
            configureSkikoWinuiPom(
                displayName = "Skiko $frameworkName JVM",
                displayDescription = if (skottie) "JVM Skottie and SkSG bindings for WinUI and UWP" else "AWT-free Skiko $frameworkName JVM backend",
                javadocJarTaskName = "skikoWinuiJvmJavadocJar",
            )
            artifactId = "${artifactBase}-jvm"
            if (!skottie && !uwp) pom.withXml {
                val root = asNode()
                val dependencies = (root.get("dependencies") as groovy.util.NodeList)
                    .filterIsInstance<groovy.util.Node>()
                    .firstOrNull()
                    ?: root.appendNode("dependencies")
                dependencies.appendNode("dependency").apply {
                    appendNode("groupId", skikoWinuiGroup.get())
                    appendNode("artifactId", "${artifactBase}-windows")
                    appendNode("version", skikoVersion.get())
                    appendNode("scope", "runtime")
                }
            }
        }
        if (!skottie && !uwp) for (arch in listOf("X64", "Arm64")) {
            val publication = if (arch == "X64") "skikoWinuiWindowsRuntime" else "skikoWinuiWindowsArm64Runtime"
            val runtimeArtifact = if (arch == "X64") "${artifactBase}-windows" else "${artifactBase}-runtime-windows-arm64"
            create(publication, MavenPublication::class.java) {
                groupId = skikoWinuiGroup.get()
                artifactId = runtimeArtifact
                version = skikoVersion.get()
                artifact(tasks.named<Jar>("${publication}Jar"))
                artifact(tasks.named("${publication}SourcesJar"))
                artifact(tasks.named("${publication}JavadocJar"))
                pom {
                    configureUpstreamIdentity()
                    name.set("Skiko $frameworkName Windows $arch Runtime")
                    description.set("Windows native runtime for the AWT-free Skiko $frameworkName backend")
                    url.set("https://github.com/compose-fluent/skiko")
                    licenses {
                        license {
                            name.set("Apache License, Version 2.0")
                            url.set("https://www.apache.org/licenses/LICENSE-2.0")
                        }
                    }
                    developers {
                        developer {
                            id.set("composefluent")
                            name.set("Compose Fluent")
                            url.set("https://github.com/compose-fluent")
                        }
                    }
                    scm {
                        url.set("https://github.com/compose-fluent/skiko")
                        connection.set("scm:git:git://github.com/compose-fluent/skiko.git")
                        developerConnection.set("scm:git:ssh://git@github.com/compose-fluent/skiko.git")
                    }
                }
            }
        }
        if (!skottie) create("skikoWinuiMingwRuntime", MavenPublication::class.java) {
            groupId = skikoWinuiGroup.get()
            artifactId = "${artifactBase}-mingw-runtime"
            version = skikoVersion.get()
            artifact(tasks.named<Jar>("skikoWinuiMingwRuntimeJar"))
            artifact(tasks.named("skikoWinuiMingwRuntimeSourcesJar"))
            artifact(tasks.named("skikoWinuiMingwRuntimeJavadocJar"))
            pom {
                configureUpstreamIdentity()
                name.set("Skiko $frameworkName MinGW Runtime")
                description.set("Kotlin/Native mingwX64 native runtime for the AWT-free Skiko $frameworkName backend")
                url.set("https://github.com/compose-fluent/skiko")
                licenses {
                    license {
                        name.set("Apache License, Version 2.0")
                        url.set("https://www.apache.org/licenses/LICENSE-2.0")
                    }
                }
                developers {
                    developer {
                        id.set("composefluent")
                        name.set("Compose Fluent")
                        url.set("https://github.com/compose-fluent")
                    }
                }
                scm {
                    url.set("https://github.com/compose-fluent/skiko")
                    connection.set("scm:git:git://github.com/compose-fluent/skiko.git")
                    developerConnection.set("scm:git:ssh://git@github.com/compose-fluent/skiko.git")
                }
            }
        }
        if (winuiMingwEnabled.get()) {
            named("winuiMingw", MavenPublication::class.java) {
                configureSkikoWinuiPom(
                    displayName = "Skiko $frameworkName MinGW",
                    displayDescription = if (skottie) "mingwX64 Skottie and SkSG bindings for WinUI and UWP" else "AWT-free Skiko $frameworkName Kotlin/Native mingwX64 backend",
                    javadocJarTaskName = "skikoWinuiMingwJavadocJar",
                )
                artifactId = "${artifactBase}-mingw"
                if (!skottie) pom.withXml {
                    val root = asNode()
                    val dependencies = (root.get("dependencies") as groovy.util.NodeList)
                        .filterIsInstance<groovy.util.Node>()
                        .firstOrNull()
                        ?: root.appendNode("dependencies")
                    dependencies.appendNode("dependency").apply {
                        appendNode("groupId", skikoWinuiGroup.get())
                        appendNode("artifactId", "${artifactBase}-mingw-runtime")
                        appendNode("version", skikoVersion.get())
                        appendNode("scope", "runtime")
                    }
                }
            }
        }
    }
}

extensions.configure<SigningExtension>("signing") {
    if (hasSigningKey.zip(hasSigningPassword, Boolean::and).get()) {
        useInMemoryPgpKeys(
            providers.gradleProperty("signingInMemoryKeyId").orNull,
            providers.gradleProperty("signingInMemoryKey").get(),
            providers.gradleProperty("signingInMemoryKeyPassword").get(),
        )
        sign(project.extensions.getByType(PublishingExtension::class.java).publications)
    }
}

for (destination in listOf("MavenLocal", "BuildRepo", "MavenCentral")) {
    val aggregate = "publishSkikoWinuiTo$destination"
    tasks.register(aggregate) {
        group = "publishing"
        description = "Publishes $artifactBase and its supported targets to $destination."
        val repository = if (destination == "MavenLocal") destination else "${destination}Repository"
        val publications = buildList {
            add("KotlinMultiplatform")
            add("WinuiJvm")
            if (!skottie && !uwp) add("SkikoWinuiWindowsRuntime")
            if (publishArm64) add("SkikoWinuiWindowsArm64Runtime")
            if (winuiMingwEnabled.get()) {
                add("WinuiMingw")
                if (!skottie) add("SkikoWinuiMingwRuntime")
            }
        }
        dependsOn(publications.map { "publish${it}PublicationTo$repository" })
        if (!skottie && !uwp) dependsOn(":skiko-skottie:$aggregate")
    }
}
