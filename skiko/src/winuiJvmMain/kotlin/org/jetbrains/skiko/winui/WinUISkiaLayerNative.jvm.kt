package org.jetbrains.skiko.winui

import org.jetbrains.skia.impl.Library
import org.jetbrains.skiko.jvmArch
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.Paths
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.security.MessageDigest

internal actual val WinUINullPointer: WinUINativePointer = 0L

internal object WinUINativeLibrary {
    private var isLoaded = false

    @Synchronized
    fun ensureLoaded() {
        if (isLoaded) {
            return
        }
        val explicitPath = System.getProperty("skiko.winui.native.library.path")
        if (explicitPath != null) {
            System.load(explicitPath)
        } else if (!loadFromResource()) {
            System.loadLibrary(NATIVE_LIBRARY_NAME)
        }
        isLoaded = true
    }

    private fun loadFromResource(): Boolean {
        val resource = WinUINativeLibrary::class.java.getResourceAsStream(resourcePath(System.getProperty("os.arch")))
            ?: return false
        resource.use { input ->
            val bytes = input.readBytes()
            val digest = MessageDigest.getInstance("SHA-256").digest(bytes).toHexString()
            val directory = Files.createDirectories(Paths.get(System.getProperty("java.io.tmpdir"), NATIVE_LIBRARY_NAME, digest))
            val library = directory.resolve(NATIVE_LIBRARY_FILE)
            // Serialize extraction across JVMs and never expose a partially written DLL.
            FileChannel.open(directory.resolve("extract.lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE).use { channel ->
                channel.lock().use {
                    if (!Files.isRegularFile(library) || Files.size(library) != bytes.size.toLong() ||
                        !Files.readAllBytes(library).contentEquals(bytes)
                    ) {
                        val temp = Files.createTempFile(directory, "extract-", ".tmp")
                        try {
                            Files.write(temp, bytes)
                            Files.move(temp, library, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
                        } finally {
                            Files.deleteIfExists(temp)
                        }
                    }
                }
            }
            System.load(library.toAbsolutePath().toString())
            return true
        }
    }

    private const val NATIVE_LIBRARY_NAME = "skiko-winui"
    private const val NATIVE_LIBRARY_FILE = "$NATIVE_LIBRARY_NAME.dll"
    internal fun resourcePath(arch: String) =
        "/org/jetbrains/skiko/winui/native/windows-${jvmArch(arch).id}/$NATIVE_LIBRARY_FILE"
}

internal object WinUISkiaLayerNative : WinUIDirect3DRenderBridge {
    private var isLoaded = false

    @Synchronized
    fun ensureLoaded() {
        if (isLoaded) {
            return
        }
        Library.staticLoad()
        WinUINativeLibrary.ensureLoaded()
        isLoaded = true
    }

    override external fun isDeviceLost(device: WinUINativePointer): Boolean

    override fun chooseAdapter(adapterPriority: Int): WinUINativePointer =
        chooseNativeAdapter(if (java.lang.Boolean.getBoolean("skiko.winui.forceWarp")) WINUI_WARP_ADAPTER else adapterPriority)

    private external fun chooseNativeAdapter(adapterPriority: Int): WinUINativePointer

    override external fun createDirectXDevice(
        adapter: WinUINativePointer,
    ): WinUINativePointer

    override external fun createDirectXDeviceSharing(
        sourceDevice: WinUINativePointer,
    ): WinUINativePointer

    override external fun getAdapterPtr(device: WinUINativePointer): WinUINativePointer

    override external fun getDevicePtr(device: WinUINativePointer): WinUINativePointer

    override external fun getQueuePtr(device: WinUINativePointer): WinUINativePointer

    override external fun createSwapChain(
        device: WinUINativePointer,
        width: Int,
        height: Int,
        transparent: Boolean,
        format: Int,
    ): Boolean

    override external fun compositionSurface(device: WinUINativePointer, interop: WinUINativePointer, uwp: Boolean): Long

    override fun getHdrDisplayInfo(device: WinUINativePointer) =
        readHdrDisplayInfo { values, name -> queryHdrDisplayInfo(device, values, name) }

    private external fun queryHdrDisplayInfo(device: WinUINativePointer, values: FloatArray, name: CharArray): Boolean

    override external fun isHdrOutputSupported(device: WinUINativePointer): Boolean

    override external fun initSwapChain(
        device: WinUINativePointer,
        width: Int,
        height: Int,
        interop: WinUINativePointer,
        uwp: Boolean,
        transparent: Boolean,
    ): Long

    override external fun initFence(device: WinUINativePointer)

    override external fun getBufferResourcePtr(device: WinUINativePointer, index: Int): WinUINativePointer

    override external fun releaseBufferResources(device: WinUINativePointer)

    override external fun getBufferIndex(device: WinUINativePointer): Int

    override external fun present(device: WinUINativePointer, isVsyncEnabled: Boolean)

    override external fun resizeBuffers(device: WinUINativePointer, width: Int, height: Int)

    override external fun disposeDevice(device: WinUINativePointer)

    override external fun getAdapterName(adapter: WinUINativePointer): String

    override external fun getAdapterMemorySize(adapter: WinUINativePointer): Long

    override external fun getLastErrorMessage(): String

    override external fun throwRenderExceptionForSmoke(message: String)
}
