package org.jetbrains.skiko.winui

import org.jetbrains.skia.BackendRenderTarget
import org.jetbrains.skia.DirectContext
import org.jetbrains.skia.Surface
import org.jetbrains.skia.SurfaceOrigin
import kotlin.time.TimeSource

internal class WinUIDirect3DRenderer(
    private val layer: WinUISkiaLayer,
    private val bridge: WinUIDirect3DRenderBridge,
    private val binding: WinUICompositionBinding,
) : AutoCloseable {
    private val bufferCount = 2
    private var device: WinUINativePointer = WinUINullPointer
    private var shared: WinUISharedDirect3D? = null
    private var context: DirectContext? = null
    private var interop: WinUISharedDirect3D.Interop? = null
    private var surfaces = arrayOfNulls<Surface>(bufferCount)
    private var renderTargets = arrayOfNulls<BackendRenderTarget>(bufferCount)
    private var isSwapChainInitialized = false
    private var swapChainScale = Float.NaN
    private var transparent = true
    private var requestedFormat = WinUISurfaceColorFormat.SRGB_8888
    var activeColorFormat: WinUISurfaceColorFormat? = null
        private set

    fun getHdrDisplayInfo() = if (device == WinUINullPointer) null else bridge.getHdrDisplayInfo(device)

    fun isHdrOutputSupported() = device != WinUINullPointer && bridge.isHdrOutputSupported(device)

    private var lastWidth = 0
    private var lastHeight = 0
    private var isDisposed = false
    private val renderClockStart = TimeSource.Monotonic.markNow()
    private val frameStats = if (WinUIFrameStats.isEnabled) WinUIFrameStats("layer@${layer.hashCode()}") else null

    fun render(
        width: Int,
        height: Int,
        contentScale: Float,
        throttledToVsync: Boolean,
    ): WinUIPlatformRenderResult {
        check(!isDisposed) { "WinUISkiaLayer is disposed" }
        return recoverDeviceLoss(
            isLost = { device != WinUINullPointer && (shared?.lost == true || bridge.isDeviceLost(device)) },
            discard = { checkNotNull(shared).invalidate(device) },
        ) {
            renderFrame(width, height, contentScale, throttledToVsync)
        }
    }

    private fun renderFrame(
        width: Int,
        height: Int,
        contentScale: Float,
        throttledToVsync: Boolean,
    ): WinUIPlatformRenderResult {
        ensureDevice()
        if (shared?.lost == true || bridge.isDeviceLost(device)) {
            throw WinUIRenderException("D3D12 device lost")
        }
        if (isSwapChainInitialized && (transparent != layer.transparency || requestedFormat != layer.colorFormat)) {
            disposeSurfaces()
            finishGpuWork()
            bridge.releaseBufferResources(device)
            binding.unbind()
            activeColorFormat = null
            isSwapChainInitialized = false
        }
        var swapChainCreated = false
        var swapChainResized = false
        if (isSwapChainInitialized) {
            if (width != lastWidth || height != lastHeight) {
                disposeSurfaces()
                finishGpuWork()
                bridge.resizeBuffers(device, width, height)
                createSurfaces(width, height)
                swapChainResized = true
            }
        } else {
            initializeSwapChain(width, height)
            swapChainCreated = true
        }
        if (swapChainCreated || swapChainScale != contentScale) {
            binding.setScale(contentScale)
            swapChainScale = contentScale
        }
        lastWidth = width
        lastHeight = height
        val nanoTime = renderClockStart.elapsedNow().inWholeNanoseconds
        var bufferIndex = -1
        layer.inDrawScope(
            width = width,
            height = height,
            contentScale = contentScale,
            nanoTime = nanoTime,
        ) {
            frameStats?.beginFrame()
            bufferIndex = drawAndPresent(nanoTime)
            frameStats?.endFrame(width, height)
        }
        shared?.afterFrame()
        return WinUIPlatformRenderResult(
            width = width,
            height = height,
            contentScale = contentScale,
            throttledToVsync = throttledToVsync,
            swapChainCreated = swapChainCreated,
            swapChainResized = swapChainResized,
            bufferIndex = bufferIndex,
        )
    }

    override fun close() {
        if (isDisposed) {
            return
        }
        isDisposed = true
        try {
            if (device != WinUINullPointer && bridge.isDeviceLost(device)) shared?.invalidate(device)
        } finally {
            try {
                binding.close()
            } finally {
                resetDevice()
            }
        }
    }

    private fun discardLostDevice(scheduleRedraw: Boolean) {
        try {
            if (!isDisposed) binding.discardBrush()
        } finally {
            resetDevice()
        }
        if (scheduleRedraw && !isDisposed) layer.needRender(throttledToVsync = false)
    }

    private fun ensureDevice() {
        if (device != WinUINullPointer) {
            return
        }
        val (sharedDevice, nativeDevice) = WinUISharedDirect3D.acquire(bridge, ::discardLostDevice) {
            val forceWarp = winuiEnvironmentVariable("SKIKO_WINUI_FORCE_WARP")
            val adapter = bridge.chooseAdapter(if (forceWarp == "1" || forceWarp.toBoolean()) WINUI_WARP_ADAPTER else 0)
            if (adapter == WinUINullPointer) {
                throw WinUIRenderException(bridge.failureMessage("Failed to choose DirectX12 adapter for WinUI composition."))
            }
            val created = bridge.createDirectXDevice(adapter)
            if (created == WinUINullPointer) {
                throw WinUIRenderException(bridge.failureMessage("Failed to create DirectX12 device for WinUI composition."))
            }
            created
        }
        shared = sharedDevice
        device = nativeDevice
    }

    private fun createContext() {
        if (context != null) {
            return
        }
        context = shared?.context()
    }

    private fun initializeSwapChain(width: Int, height: Int) {
        transparent = layer.transparency
        requestedFormat = layer.colorFormat
        val (format, surface) = negotiateWinUIFormat(requestedFormat, { bridge.isDeviceLost(device) }) { candidate ->
            if (candidate == WinUISurfaceColorFormat.SRGB_8888) {
                bridge.initSwapChain(device, width, height, binding.pointer, isUwpCompositor, transparent)
            } else if (bridge.createSwapChain(device, width, height, transparent, candidate.dxgi)) {
                bridge.compositionSurface(device, binding.pointer, isUwpCompositor)
            } else {
                0L
            }
        }
        if (surface == 0L) throw WinUIRenderException(bridge.failureMessage("Failed to create composition surface."))
        binding.bind(surface, transparent)
        try {
            createContext()
            createSurfaces(width, height, format)
            if (interop == null) bridge.initFence(device)
            activeColorFormat = format
            isSwapChainInitialized = true
        } catch (failure: Throwable) {
            disposeSurfaces()
            binding.unbind()
            throw failure
        }
        if (interop == null) interop = checkNotNull(shared).Interop(device)
    }

    /** The GPU objects of the current device, once the first frame created them. */
    val direct3DInterop: WinUIDirect3DInterop?
        get() = interop?.takeIf { it.isValid }

    private fun createSurfaces(
        width: Int,
        height: Int,
        format: WinUISurfaceColorFormat = checkNotNull(activeColorFormat),
    ) {
        val context = context ?: return
        try {
            for (index in 0 until bufferCount) {
                val renderTarget = winuiMakeDirect3DRenderTarget(
                    width = width,
                    height = height,
                    texturePtr = bridge.getBufferResourcePtr(device, index),
                    format = format.dxgi,
                    sampleCnt = 1,
                    levelCnt = 1,
                )
                renderTargets[index] = renderTarget
                surfaces[index] = Surface.makeFromBackendRenderTarget(
                    context = context,
                    rt = renderTarget,
                    origin = SurfaceOrigin.TOP_LEFT,
                    colorFormat = format.skia,
                    colorSpace = format.colorSpace,
                ) ?: throw WinUIRenderException("Cannot wrap the $format swap chain in a Skia surface.")
            }
        } catch (throwable: Throwable) {
            disposeSurfaces()
            bridge.releaseBufferResources(device)
            throw throwable
        }
    }

    private fun drawAndPresent(nanoTime: Long): Int {
        val context = context ?: return -1
        val bufferIndex = bridge.getBufferIndex(device)
        frameStats?.mark(WinUIFrameStats.Phase.Wait)
        if (bufferIndex !in surfaces.indices) throw WinUIRenderException("Failed to acquire D3D12 back buffer")
        val surface = surfaces[bufferIndex] ?: return -1
        val canvas = surface.canvas
        canvas.clear(if (transparent) 0x00000000 else 0xFF000000.toInt())
        layer.renderInto(canvas, nanoTime)
        frameStats?.mark(WinUIFrameStats.Phase.Draw)
        // No CPU sync: rendering runs on the UI thread, which must not wait for the GPU. The fence
        // that present() signals keeps the CPU from reusing a back buffer the GPU still uses
        // (getBufferIndex waits for it), so the CPU runs at most a swap chain ahead.
        context.flushAndSubmit(surface, syncCpu = false)
        frameStats?.mark(WinUIFrameStats.Phase.Submit)
        // The dispatcher already paces throttled frames with CompositionTarget.Rendering.
        // Immediate frames (including resize) must not wait for a refresh either.
        bridge.present(device, false)
        frameStats?.mark(WinUIFrameStats.Phase.Present)
        return bufferIndex
    }

    /**
     * Waits until the GPU has run the submitted work. Frames are submitted without a CPU sync, so
     * Skia releases the back buffers of closed surfaces only once the GPU is done with them, and
     * ResizeBuffers fails while any reference to a back buffer is left.
     */
    private fun finishGpuWork() {
        val context = context ?: return
        context.flush()
        context.submit(syncCpu = true)
    }

    private fun disposeSurfaces() {
        for (index in 0 until bufferCount) {
            val surface = surfaces[index]
            val renderTarget = renderTargets[index]
            surfaces[index] = null
            renderTargets[index] = null
            surface?.close()
            renderTarget?.close()
        }
    }

    private fun resetDevice() {
        activeColorFormat = null
        if (device == WinUINullPointer) {
            isSwapChainInitialized = false
            lastWidth = 0
            lastHeight = 0
            return
        }
        interop?.released = true
        interop = null
        disposeSurfaces()
        if (shared?.lost != true) finishGpuWork()
        bridge.releaseBufferResources(device)
        // The context belongs to the device that the layers of this thread share: the last layer
        // closes it.
        context = null
        val previous = device
        device = WinUINullPointer
        val owner = shared
        shared = null
        try {
            owner?.release(previous)
        } finally {
            bridge.disposeDevice(previous)
        }
        isSwapChainInitialized = false
        lastWidth = 0
        lastHeight = 0
    }
}

private fun WinUIDirect3DRenderBridge.failureMessage(fallback: String): String {
    val lastError = getLastErrorMessage()
    return if (lastError.isBlank()) fallback else "$fallback $lastError"
}

/** Two retries per frame. Always release the final failed generation too. */
internal inline fun <T> recoverDeviceLoss(
    isLost: () -> Boolean,
    discard: () -> Unit,
    render: () -> T,
): T {
    var retries = 0
    while (true) {
        try {
            return render()
        } catch (failure: Throwable) {
            if (!isLost()) throw failure
            discard()
            if (++retries > 2) throw WinUIRenderException("D3D12 device recovery exhausted", failure)
        }
    }
}
