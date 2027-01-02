package org.jetbrains.skiko.winui

import io.github.composefluent.winrt.runtime.Guid
import io.github.composefluent.winrt.runtime.IUnknownReference
import io.github.composefluent.winrt.runtime.InternalWinRTApi
import io.github.composefluent.winrt.runtime.RawComPtr
import windows.foundation.numerics.Vector2
import windows.foundation.numerics.Vector3

internal class WinUISkiaLayerPlatformInterop(
    layer: WinUISkiaLayer,
    host: FrameworkElement,
) : AutoCloseable {
    private val binding: WinUICompositionBinding
    private val renderer: WinUIDirect3DRenderer

    init {
        prepareWinUIDirect3DRenderBridge()
        binding = WinUICompositionBinding(host)
        renderer = WinUIDirect3DRenderer(layer, winuiDirect3DRenderBridge(), binding)
    }

    val activeColorFormat get() = renderer.activeColorFormat

    fun getHdrDisplayInfo() = renderer.getHdrDisplayInfo()

    fun isHdrOutputSupported() = renderer.isHdrOutputSupported()

    val direct3DInterop: WinUIDirect3DInterop?
        get() = renderer.direct3DInterop

    fun resize(width: Int, height: Int) = binding.resize(width, height)

    fun render(width: Int, height: Int, contentScale: Float, throttledToVsync: Boolean) =
        renderer.render(width, height, contentScale, throttledToVsync)

    override fun close() = renderer.close()
}

/** The visual lives with the host. Recreate its brush after device loss. */
@OptIn(InternalWinRTApi::class)
internal class WinUICompositionBinding(private val host: FrameworkElement) : AutoCloseable {
    private val compositor = ElementCompositionPreview.getElementVisual(host).compositor
    private val interop = compositor.nativeObject.queryInterface(Guid(compositorInteropId)).getOrThrow()
    val pointer = winuiNativePointer(interop.pointer.value)
    private fun createBrush() = compositor.createSurfaceBrush().apply {
        stretch = CompositionStretch.None
        horizontalAlignmentRatio = 0f
        verticalAlignmentRatio = 0f
    }
    private var brush = createBrush()
    private val sprite = compositor.createSpriteVisual().also {
        it.brush = brush
        ElementCompositionPreview.setElementChildVisual(host, it)
    }
    private var surface: IUnknownReference? = null

    // A full-window rectangular swap chain can bypass backdrop blending even at
    // PREMULTIPLIED. A non-rectangular clip keeps transparent content composited.
    // Its one-pixel arcs lie outside the image, including the four corner pixels.
    private val blendBounds = compositor.createRoundedRectangleGeometry().apply {
        offset = Vector2(-0.5f, -0.5f)
        cornerRadius = Vector2(1f, 1f)
    }
    private val blendClip = compositor.createGeometricClip(blendBounds)

    fun resize(width: Int, height: Int) {
        sprite.size = Vector2(width.toFloat(), height.toFloat())
        blendBounds.size = Vector2(width + 1f, height + 1f)
    }

    fun setScale(scale: Float) {
        // Stretch.None clips to the sprite before applying brush scale. Keep both
        // in pixels and convert the entire sprite to host DIPs at its top-left.
        sprite.scale = Vector3(1f / scale, 1f / scale, 1f)
    }

    fun bind(ownedPointer: Long, transparent: Boolean) {
        val reference = IUnknownReference(RawComPtr(ownedPointer), ICompositionSurface.IID)
        try {
            sprite.clip = if (transparent) blendClip else null
            brush.surface = ICompositionSurface.wrap(reference)
            surface = reference
        } catch (failure: Throwable) {
            reference.close()
            throw failure
        }
    }

    fun unbind() {
        try {
            brush.surface = null
        } finally {
            surface?.close()
            surface = null
        }
    }

    fun discardBrush() {
        val previous = brush
        val replacement = createBrush()
        try {
            sprite.brush = replacement
        } catch (failure: Throwable) {
            replacement.close()
            replacement.nativeObject.close()
            throw failure
        }
        brush = replacement
        try {
            previous.surface = null
        } finally {
            surface?.close()
            surface = null
            previous.close()
            previous.nativeObject.close()
        }
    }

    override fun close() {
        ElementCompositionPreview.setElementChildVisual(host, null)
        sprite.clip = null
        sprite.brush = null
        // Projected close() invokes IClosable. Release the owned COM references as well.
        sprite.close()
        sprite.nativeObject.close()
        blendClip.close()
        blendClip.nativeObject.close()
        blendBounds.close()
        blendBounds.nativeObject.close()
        unbind()
        brush.close()
        brush.nativeObject.close()
        interop.close()
    }
}

internal expect fun prepareWinUIDirect3DRenderBridge()

internal expect fun winuiDirect3DRenderBridge(): WinUIDirect3DRenderBridge
