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

/** Attached output preferred by the adapter. SDR white defaults to 80 nits on UWP. */
data class WinUIHdrDisplayInfo(
    val isHdrSupported: Boolean,
    val bitsPerColor: Int,
    val minLuminanceNits: Float,
    val maxLuminanceNits: Float,
    val maxFullFrameLuminanceNits: Float,
    val sdrWhiteLevelNits: Float,
    val deviceName: String = "",
) {
    val hdrHeadroom: Float
        get() = if (isHdrSupported && sdrWhiteLevelNits > 0f && maxLuminanceNits > sdrWhiteLevelNits) {
            maxLuminanceNits / sdrWhiteLevelNits
        } else {
            1f
        }
}

// Shared JNI and C ABI layout from skiko_winui_getHdrDisplayInfo, including DXGI's WCHAR[32].
internal inline fun readHdrDisplayInfo(query: (FloatArray, CharArray) -> Boolean): WinUIHdrDisplayInfo? {
    val values = FloatArray(6)
    val name = CharArray(32)
    if (!query(values, name)) return null
    return WinUIHdrDisplayInfo(
        values[0] != 0f, values[1].toInt(), values[2], values[3], values[4], values[5],
        name.concatToString().substringBefore('\u0000'),
    )
}
