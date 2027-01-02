package org.jetbrains.skiko.winui

import org.jetbrains.skia.ColorSpace
import org.jetbrains.skia.SurfaceColorFormat

/** Presentation formats for WinUI 3 and UWP composition surfaces. */
enum class WinUISurfaceColorFormat(internal val dxgi: Int, internal val skia: SurfaceColorFormat) {
    /** Standard sRGB, the default and fallback. */
    SRGB_8888(28, SurfaceColorFormat.RGBA_8888),

    /** Extended-range linear sRGB. Windows maps scRGB to the display's output space. */
    SCRGB_F16(10, SurfaceColorFormat.RGBA_F16),

    /** Higher precision SDR sRGB with two bits of alpha. No PQ encoding or HDR10 metadata. */
    SDR_1010102(24, SurfaceColorFormat.RGBA_1010102);

    internal val colorSpace: ColorSpace
        get() = if (this == SCRGB_F16) ColorSpace.sRGBLinear else ColorSpace.sRGB
}

/** Retry only a rejected optional format. Device removal needs a new device, with the original request. */
internal inline fun negotiateWinUIFormat(
    requested: WinUISurfaceColorFormat,
    isLost: () -> Boolean,
    create: (WinUISurfaceColorFormat) -> Long,
): Pair<WinUISurfaceColorFormat, Long> {
    val surface = create(requested)
    val standard = WinUISurfaceColorFormat.SRGB_8888
    if (surface != 0L || requested == standard || isLost()) return requested to surface
    return standard to create(standard)
}
