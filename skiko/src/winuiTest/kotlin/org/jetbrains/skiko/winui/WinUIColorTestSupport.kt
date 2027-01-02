package org.jetbrains.skiko.winui

import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Color
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Surface
import org.jetbrains.skia.SurfaceOrigin
import org.jetbrains.skia.impl.use
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

internal fun verifyCompositionColors(priority: Int) {
    val bridge = winuiDirect3DRenderBridge()
    val device = bridge.createDirectXDevice(bridge.chooseAdapter(priority))
    assertNotEquals(WinUINullPointer, device)
    try {
        val adapter = bridge.getAdapterPtr(device)
        val hdr = bridge.isHdrOutputSupported(device)
        println("Composition test on ${bridge.getAdapterName(adapter)}, HDR output = $hdr")
        if (priority == WINUI_WARP_ADAPTER) assertFalse(hdr)
        bridge.initFence(device)
        winuiMakeDirect3DContext(adapter, bridge.getDevicePtr(device), bridge.getQueuePtr(device)).use { context ->
            val formats = listOf(
                WinUISurfaceColorFormat.SRGB_8888 to ColorType.RGBA_8888,
                WinUISurfaceColorFormat.SCRGB_F16 to ColorType.RGBA_F16,
                WinUISurfaceColorFormat.SRGB_8888 to ColorType.RGBA_8888,
                WinUISurfaceColorFormat.SDR_1010102 to ColorType.RGBA_1010102,
            )
            for ((format, type) in formats) {
                val transparent = format != WinUISurfaceColorFormat.SDR_1010102
                assertTrue(
                    bridge.createSwapChain(device, 8, 8, transparent, format.dxgi),
                    "Failed to create or set color space for $format",
                )
                for (size in listOf(8, 12)) {
                    if (size != 8) bridge.resizeBuffers(device, size, size)
                    val texture = bridge.getBufferResourcePtr(device, bridge.getBufferIndex(device))
                    winuiMakeDirect3DRenderTarget(size, size, texture, format.dxgi, 1, 1).use { target ->
                        val wrapped = Surface.makeFromBackendRenderTarget(
                            context, target, SurfaceOrigin.TOP_LEFT, format.skia, format.colorSpace,
                        )
                        checkNotNull(wrapped) { "Cannot wrap $format" }.use { surface ->
                            val info = surface.imageInfo
                            assertEquals(type, info.colorType)
                            assertEquals(type == ColorType.RGBA_F16, info.colorSpace?.isGammaLinear)
                            surface.canvas.clear(Color.RED)
                            Bitmap().use { bitmap ->
                                assertTrue(bitmap.allocN32Pixels(size, size))
                                assertTrue(surface.readPixels(bitmap, 0, 0))
                                assertEquals(Color.RED, bitmap.getColor(4, 4))
                            }
                            context.flushAndSubmit(surface, syncCpu = true)
                        }
                    }
                    bridge.present(device, false)
                }
                bridge.releaseBufferResources(device)
            }
        }
    } finally {
        bridge.disposeDevice(device)
    }
}
