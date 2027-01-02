package org.jetbrains.skia.skottie

import org.jetbrains.skiko.Library

internal actual object SkottieLibrary {
    // JVM class initialization runs once and permits reentry from Logger during JNI setup.
    init {
        Library.load()
        _nAfterLoad()
    }

    actual fun load() = Unit
}

private external fun _nAfterLoad()
