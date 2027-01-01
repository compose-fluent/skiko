@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlin.experimental.ExperimentalNativeApi::class)

package org.jetbrains.skiko.winui

import kotlinx.cinterop.*
import kotlin.native.ref.createCleaner
import platform.windows.CRITICAL_SECTION
import platform.windows.DeleteCriticalSection
import platform.windows.EnterCriticalSection
import platform.windows.InitializeCriticalSection
import platform.windows.LeaveCriticalSection

// Preserve JVM synchronized's reentrancy without spinning on a contended UI thread.
internal actual class WinUILock {
    internal val section = nativeHeap.alloc<CRITICAL_SECTION>().ptr.also { InitializeCriticalSection(it) }
    private val cleaner = createCleaner(section) {
        DeleteCriticalSection(it)
        nativeHeap.free(it)
    }
}

internal actual inline fun <T> winuiSynchronized(lock: WinUILock, block: () -> T): T {
    EnterCriticalSection(lock.section)
    try {
        return block()
    } finally {
        LeaveCriticalSection(lock.section)
    }
}
