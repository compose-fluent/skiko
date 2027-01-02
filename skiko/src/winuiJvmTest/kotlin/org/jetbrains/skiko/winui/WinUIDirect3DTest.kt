package org.jetbrains.skiko.winui

import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Color
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.Surface
import java.lang.foreign.Arena
import java.lang.foreign.FunctionDescriptor
import java.lang.foreign.Linker
import java.lang.foreign.MemorySegment
import java.lang.foreign.ValueLayout.ADDRESS
import java.lang.foreign.ValueLayout.JAVA_INT
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WinUIDirect3DTest {
    @Test
    fun rejectedColorSpaceFallsBackButDeviceRemovalRetriesScRgb() {
        val requested = WinUISurfaceColorFormat.SCRGB_F16
        val standard = WinUISurfaceColorFormat.SRGB_8888
        val fallback = negotiateWinUIFormat(requested, { false }) { if (it == standard) 1L else 0L }
        assertEquals(standard to 1L, fallback)

        var lost = true
        val attempts = mutableListOf<WinUISurfaceColorFormat>()
        val recovered = recoverDeviceLoss({ lost }, { lost = false }) {
            negotiateWinUIFormat(requested, { lost }) {
                attempts += it
                if (lost) 0L else 2L
            }.also { if (it.second == 0L) throw WinUIRenderException("removed") }
        }
        assertEquals(requested to 2L, recovered)
        assertEquals(listOf(requested, requested), attempts)
    }

    @Test
    fun resolvesNativeResourcesForWindowsJvmArchitectures() {
        val root = "/org/jetbrains/skiko/winui/native"
        for (alias in listOf("x64", "amd64", "x86_64")) {
            assertEquals("$root/windows-x64/skiko-winui.dll", WinUINativeLibrary.resourcePath(alias))
        }
        for (alias in listOf("aarch64", "arm64")) {
            assertEquals("$root/windows-arm64/skiko-winui.dll", WinUINativeLibrary.resourcePath(alias))
        }
    }

    @Test
    fun compositionColorsOnDefaultAdapter() {
        prepareWinUIDirect3DRenderBridge()
        verifyCompositionColors(0)
    }

    @Test
    fun compositionColorsOnWarp() {
        prepareWinUIDirect3DRenderBridge()
        verifyCompositionColors(WINUI_WARP_ADAPTER)
    }

    @Test
    fun forcedWarpRendersPixelsAndReportsRemoval() {
        WinUISkiaLayerNative.ensureLoaded()
        val bridge = winuiDirect3DRenderBridge()
        val key = "skiko.winui.forceWarp"
        val previous = System.setProperty(key, "true")
        val device = try {
            bridge.createDirectXDevice(bridge.chooseAdapter(0))
        } finally {
            if (previous == null) System.clearProperty(key) else System.setProperty(key, previous)
        }
        try {
            val adapter = bridge.getAdapterPtr(device)
            assertTrue(bridge.getAdapterName(adapter).contains("Microsoft"))
            assertFalse(bridge.isDeviceLost(device))
            winuiMakeDirect3DContext(adapter, bridge.getDevicePtr(device), bridge.getQueuePtr(device)).use { context ->
                Surface.makeRenderTarget(context, false, ImageInfo.makeN32Premul(8, 8)).use { surface ->
                    surface.canvas.clear(Color.RED)
                    Bitmap().use { bitmap ->
                        assertTrue(bitmap.allocN32Pixels(8, 8))
                        assertTrue(surface.readPixels(bitmap, 0, 0))
                        assertEquals(Color.RED, bitmap.getColor(4, 4))
                    }
                }
            }
            removeTestDevice(bridge.getDevicePtr(device))
            assertTrue(bridge.isDeviceLost(device))
        } finally {
            bridge.disposeDevice(device)
        }
    }

    @Test
    fun lostDeviceIsNotReusedWhileAnotherLayerStillOwnsIt() {
        WinUISkiaLayerNative.ensureLoaded()
        val bridge = winuiDirect3DRenderBridge()
        val active = mutableListOf<Pair<WinUISharedDirect3D, Long>>()
        val redraw = mutableListOf<Boolean>()
        fun release(member: Pair<WinUISharedDirect3D, Long>) {
            active.remove(member)
            member.first.release(member.second)
            bridge.disposeDevice(member.second)
        }
        fun acquire(): WinUISharedDirect3D.Interop {
            lateinit var member: Pair<WinUISharedDirect3D, Long>
            member = WinUISharedDirect3D.acquire(bridge, { scheduleRedraw ->
                redraw += scheduleRedraw
                release(member)
            }) {
                bridge.createDirectXDevice(bridge.chooseAdapter(WINUI_WARP_ADAPTER))
            }
            active += member
            return member.first.Interop(member.second)
        }
        try {
            val original = acquire()
            val sibling = acquire()
            assertTrue(original.directContext === sibling.directContext)
            val (owner, device) = active.first()
            removeTestDevice(original.devicePtr)
            assertTrue(bridge.isDeviceLost(device))
            owner.invalidate(device)
            assertFalse(original.isValid)
            assertFalse(sibling.isValid)
            assertTrue(original.directContext.isClosed)
            assertEquals(listOf(false, true), redraw)
            val next = acquire()
            assertTrue(next.isValid)
            assertTrue(next !== original && next.directContext !== original.directContext)
            assertFalse(original.isValid)
        } finally {
            active.toList().forEach(::release)
        }
    }

    @Test
    fun recoveryIsBoundedAndReleasesEvenTheLastDevice() {
        var attempts = 0
        var discarded = 0
        assertFailsWith<WinUIRenderException> {
            recoverDeviceLoss({ true }, { discarded++ }) {
                attempts++
                throw WinUIRenderException("removed")
            }
        }
        assertEquals(3, attempts)
        assertEquals(attempts, discarded)
        assertFailsWith<IllegalArgumentException> {
            recoverDeviceLoss({ false }, { error("unrelated failure") }) { throw IllegalArgumentException() }
        }
    }
}

// Windows SDK d3d12.h, ID3D12Device5::RemoveDevice. Keep fault injection out of the runtime DLL.
internal fun removeTestDevice(device: Long) {
    Arena.ofConfined().use { arena ->
        fun method(pointer: MemorySegment, slot: Long, signature: FunctionDescriptor) =
            Linker.nativeLinker().downcallHandle(
                pointer.reinterpret(8).get(ADDRESS, 0).reinterpret((slot + 1) * 8).getAtIndex(ADDRESS, slot),
                signature,
            )
        val iid = arena.allocateFrom(JAVA_INT, 0x8b4f173b.toInt(), 0x4b802fea, 0x0743588f, 0x5db91a19)
        val out = arena.allocate(ADDRESS)
        val source = MemorySegment.ofAddress(device)
        val query = method(source, 0, FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS, ADDRESS))
        check(query.invoke(source, iid, out) as Int == 0)
        val device5 = out.get(ADDRESS, 0)
        try {
            method(device5, 58, FunctionDescriptor.ofVoid(ADDRESS)).invoke(device5)
        } finally {
            method(device5, 2, FunctionDescriptor.of(JAVA_INT, ADDRESS)).invoke(device5)
        }
    }
}
