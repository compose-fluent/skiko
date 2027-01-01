// Kotlin/WinRT 0.2.0 demand variants omit the published cinterop classifiers.
// Link both classifiers explicitly so callback types and Skia import libraries survive.
val coordinates = extra["skikoNativeCoordinates"] as String
val skikoInterops by configurations.creating {
    isTransitive = false
    attributes.attribute(Attribute.of("io.github.composefluent.winrt.native-projection-artifact", String::class.java), "demand")
}
dependencies {
    for (name in listOf("winuiIndirectPointer", "winuiMingwSkiaBridge")) {
        skikoInterops("$coordinates:cinterop-$name@klib")
    }
}
