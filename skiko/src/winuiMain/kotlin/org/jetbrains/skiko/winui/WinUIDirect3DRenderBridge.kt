package org.jetbrains.skiko.winui

internal expect val WinUINullPointer: WinUINativePointer

internal const val WINUI_WARP_ADAPTER = -1

internal interface WinUIDirect3DRenderBridge {
    fun isDeviceLost(device: WinUINativePointer): Boolean
    fun chooseAdapter(adapterPriority: Int): WinUINativePointer
    fun createDirectXDevice(
        adapter: WinUINativePointer,
    ): WinUINativePointer
    /** A device for a layer on the Direct3D device and queue of [sourceDevice]. */
    fun createDirectXDeviceSharing(
        sourceDevice: WinUINativePointer,
    ): WinUINativePointer
    fun getAdapterPtr(device: WinUINativePointer): WinUINativePointer
    fun getDevicePtr(device: WinUINativePointer): WinUINativePointer
    fun getQueuePtr(device: WinUINativePointer): WinUINativePointer
    fun createSwapChain(
        device: WinUINativePointer,
        width: Int,
        height: Int,
        transparent: Boolean,
        format: Int,
    ): Boolean

    fun compositionSurface(device: WinUINativePointer, interop: WinUINativePointer, uwp: Boolean): Long

    fun getHdrDisplayInfo(device: WinUINativePointer): WinUIHdrDisplayInfo?
    fun isHdrOutputSupported(device: WinUINativePointer): Boolean

    fun initSwapChain(
        device: WinUINativePointer,
        width: Int,
        height: Int,
        interop: WinUINativePointer,
        uwp: Boolean,
        transparent: Boolean,
    ): Long
    fun initFence(device: WinUINativePointer)
    fun getBufferResourcePtr(device: WinUINativePointer, index: Int): WinUINativePointer
    fun releaseBufferResources(device: WinUINativePointer)
    fun getBufferIndex(device: WinUINativePointer): Int
    fun present(device: WinUINativePointer, isVsyncEnabled: Boolean)
    fun resizeBuffers(device: WinUINativePointer, width: Int, height: Int)
    fun disposeDevice(device: WinUINativePointer)
    fun getAdapterName(adapter: WinUINativePointer): String
    fun getAdapterMemorySize(adapter: WinUINativePointer): Long
    fun getLastErrorMessage(): String
    fun throwRenderExceptionForSmoke(message: String)
}
