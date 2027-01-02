package org.jetbrains.skiko.winui

import io.github.composefluent.winrt.runtime.ComWrappersSupport
import io.github.composefluent.winrt.runtime.Guid
import io.github.composefluent.winrt.runtime.IUnknownReference
import io.github.composefluent.winrt.runtime.IWinRTObject
import io.github.composefluent.winrt.runtime.InternalWinRTApi
import io.github.composefluent.winrt.runtime.acquireInterfaceReference
import io.github.composefluent.winrt.runtime.WinAppHostConfiguration
import io.github.composefluent.winrt.runtime.WinAppPackageIdentity
import io.github.composefluent.winrt.runtime.WinAppHostScope
import io.github.composefluent.winrt.runtime.WindowsAppSdkDeploymentMode
import io.github.composefluent.winrt.runtime.asWinRT
import microsoft.ui.composition.CompositionSurfaceBrush
import microsoft.ui.composition.SpriteVisual
import microsoft.ui.dispatching.DispatcherQueueTimer
import microsoft.ui.xaml.Application
import microsoft.ui.xaml.FrameworkElement
import microsoft.ui.xaml.UIElement
import microsoft.ui.xaml.Window
import microsoft.ui.xaml.automation.AutomationProperties
import microsoft.ui.xaml.automation.peers.AutomationControlType
import microsoft.ui.xaml.automation.peers.AutomationEvents
import microsoft.ui.xaml.automation.peers.AutomationPeer
import microsoft.ui.xaml.automation.peers.AutomationNavigationDirection
import microsoft.ui.xaml.automation.peers.AutomationStructureChangeType
import microsoft.ui.xaml.automation.peers.FrameworkElementAutomationPeer
import microsoft.ui.xaml.automation.peers.PatternInterface
import microsoft.ui.xaml.automation.ScrollAmount
import microsoft.ui.xaml.automation.provider.IExpandCollapseProvider
import microsoft.ui.xaml.automation.provider.IInvokeProvider
import microsoft.ui.xaml.automation.provider.IRangeValueProvider
import microsoft.ui.xaml.automation.provider.IScrollProvider
import microsoft.ui.xaml.automation.provider.ISelectionItemProvider
import microsoft.ui.xaml.automation.provider.IToggleProvider
import microsoft.ui.xaml.automation.provider.IValueProvider
import org.jetbrains.skia.Color
import org.jetbrains.skia.Paint
import org.jetbrains.skia.PixelGeometry
import org.jetbrains.skia.Surface
import org.jetbrains.skiko.GraphicsApi
import org.jetbrains.skia.impl.Library
import windows.foundation.EventRegistrationToken
import windows.foundation.Point
import windows.foundation.Rect
import windows.foundation.Size
import kotlin.system.exitProcess
import kotlin.time.Duration.Companion.milliseconds

object WinUISkiaLayerSmoke {
    private var activeSession: SmokeSession? = null

    @JvmStatic
    fun main(args: Array<String>) {
        println("skiko-winui-smoke: main")
        val options = SmokeOptions.from(args)
        println("skiko-winui-smoke: preload skiko native")
        Library.staticLoad()
        println("skiko-winui-smoke: skiko native preloaded")
        println("skiko-winui-smoke: verify native failure exception")
        WinUISkiaLayerNative.ensureLoaded()
        verifyNativeFailureException(winuiDirect3DRenderBridge())
        println("skiko-winui-smoke: native failure exception verified")
        start(options)
    }

    private fun verifyNativeFailureException(bridge: WinUIDirect3DRenderBridge) {
        try {
            bridge.throwRenderExceptionForSmoke("expected smoke failure")
            error("Expected WinUIRenderException from native smoke hook.")
        } catch (exception: WinUIRenderException) {
            check(exception.message?.contains("expected smoke failure") == true) {
                "Unexpected WinUIRenderException message: ${exception.message}"
            }
        }
    }

    @OptIn(io.github.composefluent.winrt.runtime.InternalWinRTApi::class)
    private fun start(options: SmokeOptions = SmokeOptions()) {
        println("skiko-winui-smoke: application host begin ${options.windowsAppSdkDeployment}")
        // The application host owns the Windows App SDK deployment and the UI apartment.
        WinAppHostScope.initialize(
            WinAppHostConfiguration.fromStagedRuntimeAssets(
                packageIdentity = WinAppPackageIdentity.Unpackaged,
                windowsAppSdkDeployment = options.windowsAppSdkDeployment,
            ),
        ).use {
            println("skiko-winui-smoke: application host=initialized")
            println("skiko-winui-smoke: application start")
            Application.start {
                println("skiko-winui-smoke: application callback")
                val application = if (options.useApplicationCurrent) {
                    println("skiko-winui-smoke: use application current")
                    Application.current ?: Application()
                } else {
                    Application()
                }
                println("skiko-winui-smoke: application pointer ${application.nativeObject.pointer.value}")
                println(
                    "skiko-winui-smoke: current pointer " +
                        "${Application.current?.nativeObject?.pointer?.value ?: 0L}"
                )
                activeSession = SmokeSession(application, options).also { session ->
                    session.launch()
                }
            }
            println("skiko-winui-smoke: application returned")
            activeSession?.close()
            activeSession = null
        }
        println("skiko-winui-smoke: done")
    }
}

private class SmokeSession(
    private val application: Application,
    private val options: SmokeOptions,
) : AutoCloseable {
    private var window: Window? = null
    private var layer: WinUISkiaLayerSurface? = null
    private var closedInterop: WinUIDirect3DInterop? = null
    private var windowBinding: WinUISkiaWindowBinding? = null
    private var focusTimer: DispatcherQueueTimer? = null
    private var focusTimerTickToken: EventRegistrationToken? = null
    private var renderCount = 0
    private var failure: Throwable? = null

    fun launch() {
        println("skiko-winui-smoke: launched")
        println("skiko-winui-smoke: load skiko native")
        Library.staticLoad()
        println("skiko-winui-smoke: skiko native loaded")
        println("skiko-winui-smoke: load native")
        WinUISkiaLayerNative.ensureLoaded()
        println("skiko-winui-smoke: native loaded")
        println("skiko-winui-smoke: create layer")
        var renderDepth = 0
        lateinit var skiaLayer: WinUISkiaLayerSurface
        skiaLayer = try {
            WinUISkiaLayer { canvas, width, height, _ ->
                renderDepth += 1
                check(renderDepth == 1) {
                    "WinUISkiaLayer.needRender() re-entered rendering recursively."
                }
                println("skiko-winui-smoke: render $width x $height")
                renderCount += 1
                try {
                    if (renderCount == 1) {
                        skiaLayer.needRender(throttledToVsync = false)
                    }
                    canvas.clear(Color.WHITE)
                    val paint = Paint()
                    try {
                        paint.isAntiAlias = true
                        paint.color = Color.makeRGB(0x20, 0x78, 0xD4)
                        canvas.drawCircle(width / 2f, height / 2f, minOf(width, height) * 0.25f, paint)
                    } finally {
                        paint.close()
                    }
                } finally {
                    renderDepth -= 1
                }
            }
        } catch (exception: Throwable) {
            println("skiko-winui-smoke: create layer failed ${exception::class.qualifiedName}: ${exception.message}")
            exception.printStackTrace()
            throw exception
        }
        println("skiko-winui-smoke: layer created")
        verifyFrameCanvasIsolation(skiaLayer)
        verifySkiaLayerSurfaceApi(skiaLayer)
        if (options.verifyInputHandler) {
            verifyInputHandlerApi(skiaLayer)
        }

        println("skiko-winui-smoke: create window")
        val winuiWindow = Window()
        println("skiko-winui-smoke: window created")
        if (options.useGeneratedWindowApi) {
            println("skiko-winui-smoke: generated title set")
            winuiWindow.title = "Skiko WinUI smoke"
        }
        val component = skiaLayer.component
        val frameworkElement: FrameworkElement = component
        frameworkElement.width = INITIAL_WIDTH
        frameworkElement.height = INITIAL_HEIGHT
        check(!skiaLayer.startFrameScheduler().isRunning) {
            "Expected unattached WinUISkiaLayer frame scheduler to wait until the layer is hosted."
        }
        skiaLayer.needRender(throttledToVsync = false)
        check(renderCount == 0) {
            "Expected unattached WinUISkiaLayer.needRender() to wait until hosted, got $renderCount renders."
        }
        skiaLayer.startFrameScheduler().close()
        if (options.useGeneratedWindowApi) {
            if (options.useLayerAttach) {
                println("skiko-winui-smoke: host layer with WinUISkiaLayer.attachTo")
                skiaLayer.attachTo(winuiWindow)
                skiaLayer.detach()
                skiaLayer.attachTo(winuiWindow)
                check(skiaLayer.startFrameScheduler().isRunning) {
                    "Expected WinUISkiaLayer frame scheduler to start after attachTo(Window)."
                }
                skiaLayer.startFrameScheduler().stop()
            } else {
                println("skiko-winui-smoke: host layer with generated window api")
                windowBinding = winuiWindow.hostWinUISkiaLayer(
                    layer = skiaLayer,
                    width = INITIAL_WIDTH,
                    height = INITIAL_HEIGHT,
                )
                check(windowBinding?.startFrameScheduler()?.isRunning == true) {
                    "Expected WinUISkiaWindowBinding frame scheduler to start."
                }
                windowBinding?.startFrameScheduler()?.stop()
            }
        } else {
            setWindowContent(winuiWindow, component)
        }
        println("skiko-winui-smoke: content set")

        layer = skiaLayer
        window = winuiWindow
        println("skiko-winui-smoke: activate window")
        if (options.useGeneratedWindowApi) {
            println("skiko-winui-smoke: generated activate")
            winuiWindow.activate()
        } else {
            activateWindow(winuiWindow)
        }
        println("skiko-winui-smoke: render after activate")
        runSmokeFrames(frameworkElement, component, skiaLayer)
    }

    override fun close() {
        closeResources()
        failure?.let { throw it }
    }

    private fun closeResources() {
        println("skiko-winui-smoke: close")
        focusTimer?.stop()
        focusTimerTickToken?.let { token ->
            focusTimer?.tick?.remove(token)
        }
        focusTimerTickToken = null
        focusTimer = null
        println("skiko-winui-smoke: close window binding")
        windowBinding?.close()
        windowBinding = null
        println("skiko-winui-smoke: close layer first")
        layer?.close()
        println("skiko-winui-smoke: close layer second")
        layer?.close()
        println("skiko-winui-smoke: layer closed")
        closedInterop?.let { interop ->
            check(!interop.isValid) { "Expected the Direct3D interop to be invalid after close." }
            check((layer as? WinUISkiaLayer)?.direct3DInterop == null) { "Expected no Direct3D interop after close." }
            println("skiko-winui-smoke: interop invalidated by close")
        }
        closedInterop = null
        layer = null
        println("skiko-winui-smoke: close window")
        window?.close()
        println("skiko-winui-smoke: window closed")
        window = null
    }

    private fun runSmokeFrames(
        frameworkElement: FrameworkElement,
        uiElement: UIElement,
        skiaLayer: WinUISkiaLayerSurface,
    ) {
        println("skiko-winui-smoke: render callback")
        val timer = checkNotNull(currentXamlDispatcherQueue().createTimer())
        focusTimer = timer
        timer.interval = 16.milliseconds
        timer.isRepeating = true
        fun compositionObjects(): List<IWinRTObject> {
            val sprite = checkNotNull(ElementCompositionPreview.getElementChildVisual(skiaLayer.renderHost))
                .asWinRT<SpriteVisual>()
            val brush = checkNotNull(sprite.brush).asWinRT<CompositionSurfaceBrush>()
            check(sprite.opacity == 1f && brush.stretch == CompositionStretch.None)
            check(brush.horizontalAlignmentRatio == 0f && brush.verticalAlignmentRatio == 0f)
            check(brush.scale.x == 1f && brush.scale.y == 1f)
            check(sprite.scale.x == 1f / skiaLayer.contentScale && sprite.scale.y == sprite.scale.x)
            check(sprite.size.x == skiaLayer.renderDiagnostics.lastRenderedState?.scaledWidth?.toFloat())
            check(sprite.size.y == skiaLayer.renderDiagnostics.lastRenderedState?.scaledHeight?.toFloat())
            check((sprite.clip != null) == skiaLayer.transparency)
            return listOf(sprite, brush, checkNotNull(brush.surface) as IWinRTObject)
        }
        var initialObjects = emptyList<IWinRTObject>()
        var beforeRemoval: WinUISurfaceColorFormat? = null
        var removed: WinUIDirect3DInterop? = null
        var stage = 0
        var pacedVersion = 0L
        var ticks = 0
        val tickHandler = tickHandler@{ _: DispatcherQueueTimer?, _: Any? ->
            try {
                ticks += 1
                check(ticks < 240) {
                    "Timed out waiting for asynchronous WinUISkiaLayer render callbacks; stage=$stage renderCount=$renderCount."
                }
                when (stage) {
                    0 -> {
                        forceLayout(uiElement, INITIAL_WIDTH, INITIAL_HEIGHT)
                        println(
                            "skiko-winui-smoke: initial actual ${frameworkElement.actualWidth} x ${frameworkElement.actualHeight}"
                        )
                        check(skiaLayer.width == INITIAL_WIDTH.toFloat() && skiaLayer.height == INITIAL_HEIGHT.toFloat()) {
                            "Expected WinUISkiaLayer size ${INITIAL_WIDTH}x${INITIAL_HEIGHT}, got ${skiaLayer.width}x${skiaLayer.height}."
                        }
                        println("skiko-winui-smoke: request focus")
                        val invalidFocusRequested = skiaLayer.requestFocus(WinUIFocusState.UNFOCUSED)
                        check(!invalidFocusRequested) {
                            "Expected requestFocus(UNFOCUSED) to be rejected."
                        }
                        val focusRequested = skiaLayer.requestFocus(WinUIFocusState.KEYBOARD)
                        println("skiko-winui-smoke: request keyboard focus result $focusRequested state ${skiaLayer.focusState}")
                        skiaLayer.needRender(throttledToVsync = false)
                        stage = 1
                    }
                    1 -> {
                        if (renderCount < 1) {
                            return@tickHandler
                        }
                        if (skiaLayer is WinUISkiaLayer && System.getenv("SKIKO_WINUI_TEST_DEVICE_LOSS") == "1") {
                            val current = checkNotNull(skiaLayer.direct3DInterop)
                            val previous = removed
                            if (previous == null) {
                                if (skiaLayer.colorFormat != WinUISurfaceColorFormat.SCRGB_F16) {
                                    check(skiaLayer.activeColorFormat == WinUISurfaceColorFormat.SRGB_8888)
                                    pacedVersion = skiaLayer.renderDiagnostics.renderVersion
                                    skiaLayer.colorFormat = WinUISurfaceColorFormat.SCRGB_F16
                                    return@tickHandler
                                }
                                if (skiaLayer.renderDiagnostics.renderVersion == pacedVersion) return@tickHandler
                                beforeRemoval = checkNotNull(skiaLayer.activeColorFormat)
                                check(beforeRemoval == WinUISurfaceColorFormat.SCRGB_F16)
                                removed = current
                                removeTestDevice(current.devicePtr)
                                skiaLayer.needRender(throttledToVsync = false)
                                return@tickHandler
                            }
                            if (previous === current) return@tickHandler
                            check(skiaLayer.colorFormat == WinUISurfaceColorFormat.SCRGB_F16)
                            check(skiaLayer.activeColorFormat == beforeRemoval)
                            skiaLayer.isHdrOutputSupported()
                            check(!previous.isValid && previous.directContext.isClosed)
                            check(current.isValid && current.directContext !== previous.directContext)
                            println("skiko-winui-smoke: recovered removed D3D12 device")
                        }
                        initialObjects = compositionObjects()
                        println("skiko-winui-smoke: resize panel")
                        frameworkElement.width = RESIZED_WIDTH
                        frameworkElement.height = RESIZED_HEIGHT
                        forceLayout(uiElement, RESIZED_WIDTH, RESIZED_HEIGHT)
                        println(
                            "skiko-winui-smoke: resized actual ${frameworkElement.actualWidth} x ${frameworkElement.actualHeight}"
                        )
                        check(skiaLayer.width == RESIZED_WIDTH.toFloat() && skiaLayer.height == RESIZED_HEIGHT.toFloat()) {
                            "Expected WinUISkiaLayer resized size ${RESIZED_WIDTH}x${RESIZED_HEIGHT}, got ${skiaLayer.width}x${skiaLayer.height}."
                        }
                        skiaLayer.needRender(throttledToVsync = false)
                        stage = 2
                    }
                    2 -> {
                        if (renderCount < 2) {
                            return@tickHandler
                        }
                        println("skiko-winui-smoke: shrink panel")
                        frameworkElement.width = SHRUNK_WIDTH
                        frameworkElement.height = SHRUNK_HEIGHT
                        forceLayout(uiElement, SHRUNK_WIDTH, SHRUNK_HEIGHT)
                        println(
                            "skiko-winui-smoke: shrunk actual ${frameworkElement.actualWidth} x ${frameworkElement.actualHeight}"
                        )
                        check(skiaLayer.width == SHRUNK_WIDTH.toFloat() && skiaLayer.height == SHRUNK_HEIGHT.toFloat()) {
                            "Expected WinUISkiaLayer shrunk size ${SHRUNK_WIDTH}x${SHRUNK_HEIGHT}, got ${skiaLayer.width}x${skiaLayer.height}."
                        }
                        skiaLayer.needRender(throttledToVsync = false)
                        stage = 3
                    }
                    3 -> {
                        val diagnostics = skiaLayer.renderDiagnostics
                        if (diagnostics.lastRenderedState?.logicalWidth != SHRUNK_WIDTH.toFloat()) return@tickHandler
                        initialObjects.zip(compositionObjects()).forEach { (before, after) ->
                            check(before.nativeObject.sameIdentity(after.nativeObject))
                        }
                        initialObjects = emptyList()
                        check(skiaLayer.transparency && skiaLayer.renderHost.opacity == 1.0)
                        pacedVersion = diagnostics.renderVersion
                        skiaLayer.transparency = false
                        stage = 9
                    }
                    9, 10 -> {
                        val diagnostics = skiaLayer.renderDiagnostics
                        if (diagnostics.renderVersion == pacedVersion) return@tickHandler
                        check(diagnostics.lastPlatformResult?.swapChainCreated == true)
                        compositionObjects()
                        pacedVersion = diagnostics.renderVersion
                        if (stage == 9) {
                            skiaLayer.transparency = true
                            stage = 10
                        } else {
                            val layer = skiaLayer as WinUISkiaLayer
                            layer.colorFormat = if (layer.colorFormat == WinUISurfaceColorFormat.SCRGB_F16) {
                                WinUISurfaceColorFormat.SRGB_8888
                            } else {
                                WinUISurfaceColorFormat.SCRGB_F16
                            }
                            stage = 11
                        }
                    }
                    11 -> {
                        val layer = skiaLayer as WinUISkiaLayer
                        val diagnostics = layer.renderDiagnostics
                        if (diagnostics.renderVersion == pacedVersion) return@tickHandler
                        check(diagnostics.lastPlatformResult?.swapChainCreated == true)
                        check(layer.activeColorFormat == layer.colorFormat)
                        println("skiko-winui-smoke: active format ${layer.activeColorFormat}")
                        pacedVersion = diagnostics.renderVersion
                        if (layer.colorFormat == WinUISurfaceColorFormat.SCRGB_F16) {
                            layer.colorFormat = WinUISurfaceColorFormat.SRGB_8888
                        } else {
                            layer.needRender(throttledToVsync = true)
                            stage = 4
                        }
                    }
                    in 4..8 -> {
                        val diagnostics = skiaLayer.renderDiagnostics
                        if (diagnostics.renderVersion == pacedVersion) return@tickHandler
                        check(diagnostics.lastPlatformResult?.throttledToVsync == true)
                        check(!diagnostics.lastPlatformResult.swapChainCreated)
                        // Exercise both buffers and reuse them without a resize or CPU sync.
                        if (stage < 8) {
                            pacedVersion = diagnostics.renderVersion
                            skiaLayer.needRender(throttledToVsync = true)
                            stage++
                            return@tickHandler
                        }
                        timer.stop()
                        focusTimerTickToken?.let(timer.tick::remove)
                        focusTimerTickToken = null
                        focusTimer = null
                        println("skiko-winui-smoke: render count $renderCount")
                        if (skiaLayer is WinUISkiaLayer) {
                            verifyRenderDiagnostics(skiaLayer)
                            verifyAutomationPeer(skiaLayer)
                        }
                        if (options.verifyFocusAfterDispatcher) {
                            println("skiko-winui-smoke: schedule dispatcher focus verification")
                            scheduleDispatcherFocusVerification(skiaLayer)
                            return@tickHandler
                        }
                        autoExit()
                    }
                }
            } catch (throwable: Throwable) {
                failure = throwable
                closeResources()
                if (options.autoExit) {
                    throwable.printStackTrace()
                    exitProcess(1)
                } else {
                    application.exit()
                }
            }
        }
        focusTimerTickToken = timer.tick.add(tickHandler)
        timer.start()
    }

    private fun autoExit() {
        if (!options.autoExit) {
            return
        }
        println("skiko-winui-smoke: auto exit")
        if (options.useApplicationExit) {
            if (options.closeBeforeApplicationExit) {
                close()
            }
            println("skiko-winui-smoke: application exit")
            application.exit()
            println("skiko-winui-smoke: application exit requested")
        } else {
            close()
            println("skiko-winui-smoke: exit process")
            exitProcess(0)
        }
    }

    private fun scheduleDispatcherFocusVerification(skiaLayer: WinUISkiaLayerSurface) {
        val focusHandler = CountingInputHandler()
        skiaLayer.inputHandler = focusHandler
        val timer = checkNotNull(currentXamlDispatcherQueue().createTimer())
        focusTimer = timer
        timer.interval = 16.milliseconds
        timer.isRepeating = true
        var tickCount = 0
        var focusRequested = false
        val tickHandler = tickHandler@{ _: DispatcherQueueTimer?, _: Any? ->
            try {
                tickCount += 1
                if (tickCount == 1) {
                    val invalidFocusRequested = skiaLayer.requestFocus(WinUIFocusState.UNKNOWN)
                    check(!invalidFocusRequested) {
                        "Expected requestFocus(UNKNOWN) to be rejected."
                    }
                    focusRequested = skiaLayer.requestFocus(WinUIFocusState.KEYBOARD)
                    println(
                        "skiko-winui-smoke: dispatcher keyboard focus result " +
                            "$focusRequested state ${skiaLayer.focusState}"
                    )
                    check(focusRequested && skiaLayer.focusState == WinUIFocusState.KEYBOARD) {
                        "Expected dispatcher-delayed keyboard focus to succeed, got $focusRequested and ${skiaLayer.focusState}."
                    }
                    return@tickHandler
                }

                timer.stop()
                focusTimerTickToken?.let(timer.tick::remove)
                focusTimerTickToken = null
                focusTimer = null

                check(focusRequested) {
                    "Expected dispatcher-delayed keyboard focus request to have succeeded."
                }
                check(focusHandler.focusEvents > 0) {
                    "Expected dispatcher-delayed keyboard focus to dispatch a focus event."
                }
                println("skiko-winui-smoke: focus handler events ${focusHandler.focusEvents}")

                if (options.autoExit) {
                    close()
                    println("skiko-winui-smoke: application exit")
                    application.exit()
                    println("skiko-winui-smoke: application exit requested")
                }
            } catch (throwable: Throwable) {
                failure = throwable
                closeResources()
                if (options.autoExit) {
                    throwable.printStackTrace()
                    exitProcess(1)
                } else {
                    application.exit()
                }
            }
        }
        focusTimerTickToken = timer.tick.add(tickHandler)
        timer.start()
    }

    private fun verifyRenderDiagnostics(skiaLayer: WinUISkiaLayer) {
        println("skiko-winui-smoke: verify render diagnostics")
        val diagnostics = skiaLayer.renderDiagnostics
        val lastRenderedState = diagnostics.lastRenderedState
            ?: error("Expected render diagnostics to expose last rendered state.")
        val lastPlatformResult = diagnostics.lastPlatformResult
            ?: error("Expected render diagnostics to expose last platform result.")
        check(diagnostics.lastFailure == null) {
            "Expected no render failure in diagnostics, got ${diagnostics.lastFailure}."
        }
        check(lastRenderedState.logicalWidth == SHRUNK_WIDTH.toFloat()) {
            "Expected diagnostics logical width $SHRUNK_WIDTH, got ${lastRenderedState.logicalWidth}."
        }
        check(lastRenderedState.logicalHeight == SHRUNK_HEIGHT.toFloat()) {
            "Expected diagnostics logical height $SHRUNK_HEIGHT, got ${lastRenderedState.logicalHeight}."
        }
        check(lastPlatformResult.width == lastRenderedState.scaledWidth) {
            "Expected platform width ${lastRenderedState.scaledWidth}, got ${lastPlatformResult.width}."
        }
        check(lastPlatformResult.height == lastRenderedState.scaledHeight) {
            "Expected platform height ${lastRenderedState.scaledHeight}, got ${lastPlatformResult.height}."
        }
        check(diagnostics.pendingInvalidatedState == null) {
            "Expected no pending invalidated state after render, got ${diagnostics.pendingInvalidatedState}."
        }
        println(
            "skiko-winui-smoke: diagnostics renderVersion=${diagnostics.renderVersion} " +
                "platform=${lastPlatformResult.width}x${lastPlatformResult.height}"
        )
        verifyDirect3DInterop(skiaLayer)
    }

    private fun verifyDirect3DInterop(skiaLayer: WinUISkiaLayer) {
        println("skiko-winui-smoke: verify Direct3D interop")
        val interop = skiaLayer.direct3DInterop
            ?: error("Expected the Direct3D interop to exist after the first rendered frame.")
        check(interop.isValid) { "Expected the Direct3D interop to be valid while the layer is live." }
        check(interop.devicePtr != 0L) { "Expected a non-null ID3D12Device pointer." }
        check(interop.queuePtr != 0L) { "Expected a non-null ID3D12CommandQueue pointer." }
        check(!interop.directContext.isClosed) { "Expected the layer's DirectContext to be open." }
        check(skiaLayer.direct3DInterop === interop) {
            "Expected the same interop instance while the device lives."
        }
        closedInterop = interop
        println("skiko-winui-smoke: interop device=0x${interop.devicePtr.toString(16)} queue=0x${interop.queuePtr.toString(16)}")
    }

    private fun forceLayout(uiElement: UIElement, width: Double, height: Double) {
        uiElement.measure(Size(width.toFloat(), height.toFloat()))
        uiElement.arrange(Rect(0f, 0f, width.toFloat(), height.toFloat()))
        uiElement.updateLayout()
    }

    private fun verifyInputHandlerApi(skiaLayer: WinUISkiaLayerSurface) {
        println("skiko-winui-smoke: verify input handler api")
        val first = CountingInputHandler()
        val second = CountingInputHandler()
        skiaLayer.inputHandler = first
        check(skiaLayer.inputHandler === first) {
            "Expected first input handler to be installed."
        }
        skiaLayer.inputHandler = second
        check(skiaLayer.inputHandler === second) {
            "Expected second input handler to replace the first handler."
        }
        skiaLayer.inputHandler = null
        check(skiaLayer.inputHandler == null) {
            "Expected input handler to be clearable."
        }
        println("skiko-winui-smoke: input handler api verified")
    }

    private fun verifySkiaLayerSurfaceApi(skiaLayer: WinUISkiaLayerSurface) {
        println("skiko-winui-smoke: verify SkiaLayer surface api")
        check(skiaLayer.renderApi == GraphicsApi.DIRECT3D) {
            "Expected WinUISkiaLayer renderApi to be DIRECT3D, got ${skiaLayer.renderApi}."
        }
        skiaLayer.renderApi = GraphicsApi.DIRECT3D
        check(skiaLayer.pixelGeometry == PixelGeometry.UNKNOWN) {
            "Expected WinUISkiaLayer pixelGeometry to be UNKNOWN, got ${skiaLayer.pixelGeometry}."
        }
        check(skiaLayer.fullscreen) {
            "Expected WinUISkiaLayer fullscreen to report true."
        }
        val accessibilityInfo = WinUIAccessibilityInfo(
            name = "Skiko WinUI smoke surface",
            automationId = "SkikoWinUISmokeSurface",
            helpText = "Skiko WinUI smoke accessibility help",
            fullDescription = "Skiko WinUI smoke accessibility description",
            localizedControlType = "skia surface",
            view = WinUIAccessibilityView.CONTENT,
            liveSetting = WinUIAccessibilityLiveSetting.POLITE,
            role = WinUIAccessibilityRole.PANE,
        )
        skiaLayer.accessibilityInfo = accessibilityInfo
        check(skiaLayer.accessibilityInfo == accessibilityInfo) {
            "Expected WinUISkiaLayer accessibilityInfo to round-trip."
        }
        check(AutomationProperties.getName(skiaLayer.component) == accessibilityInfo.name) {
            "Expected WinUI AutomationProperties.Name to be updated."
        }
        check(AutomationProperties.getAutomationId(skiaLayer.component) == accessibilityInfo.automationId) {
            "Expected WinUI AutomationProperties.AutomationId to be updated."
        }
        check(AutomationProperties.getHelpText(skiaLayer.component) == accessibilityInfo.helpText) {
            "Expected WinUI AutomationProperties.HelpText to be updated."
        }
        val accessibilityProvider = SmokeAccessibilityProvider()
        skiaLayer.accessibilityProvider = accessibilityProvider
        check(skiaLayer.accessibilitySnapshot == accessibilityProvider.snapshot()) {
            "Expected WinUISkiaLayer accessibility snapshot to come from the provider."
        }
        check(skiaLayer.accessibilityDiagnostics.duplicateNodeIds.isEmpty()) {
            "Expected accessibility diagnostics to report no duplicate node ids."
        }
        check(!skiaLayer.accessibilityDiagnostics.focusedNodeMissing) {
            "Expected accessibility diagnostics to report focused node present."
        }
        check(AutomationProperties.getName(skiaLayer.component) == "Smoke root") {
            "Expected WinUI AutomationProperties.Name to follow the accessibility root node."
        }
        check(skiaLayer.accessibilityRootNode()?.id == SmokeAccessibilityProvider.ROOT_ID) {
            "Expected accessibility root query to return the root node."
        }
        check(skiaLayer.accessibilityNode(SmokeAccessibilityProvider.BUTTON_ID)?.info?.name == "Smoke button") {
            "Expected accessibility node query to return node metadata."
        }
        check(skiaLayer.accessibilityParent(SmokeAccessibilityProvider.BUTTON_ID)?.id == SmokeAccessibilityProvider.ROOT_ID) {
            "Expected accessibility parent query to return root for child node."
        }
        check(
            skiaLayer.accessibilityChildren(SmokeAccessibilityProvider.ROOT_ID).map { it.id } ==
                listOf(SmokeAccessibilityProvider.BUTTON_ID, SmokeAccessibilityProvider.TEXT_ID)
        ) {
            "Expected accessibility children query to preserve provider child order."
        }
        check(skiaLayer.accessibilityNodeAt(24f, 24f)?.id == SmokeAccessibilityProvider.BUTTON_ID) {
            "Expected accessibility hit testing to return the deepest matching node."
        }
        check(skiaLayer.performAccessibilityAction(SmokeAccessibilityProvider.BUTTON_ID, WinUIAccessibilityAction.CLICK)) {
            "Expected accessibility action to be delegated to provider."
        }
        check(accessibilityProvider.performedActions == listOf(WinUIAccessibilityAction.CLICK)) {
            "Expected provider to record delegated accessibility action."
        }
        check(skiaLayer.accessibilityFocusedNode()?.id == SmokeAccessibilityProvider.BUTTON_ID) {
            "Expected accessibility focused node to come from the provider snapshot."
        }
        check(skiaLayer.moveAccessibilityFocus(WinUIAccessibilityFocusDirection.NEXT)) {
            "Expected accessibility focus navigation to move to the next focusable node."
        }
        check(skiaLayer.accessibilityFocusedNode()?.id == SmokeAccessibilityProvider.TEXT_ID) {
            "Expected accessibility focus navigation to refresh the focused node snapshot."
        }
        check(skiaLayer.requestAccessibilityFocus(SmokeAccessibilityProvider.BUTTON_ID)) {
            "Expected accessibility focus request to delegate to provider."
        }
        check(skiaLayer.accessibilityFocusedNode()?.id == SmokeAccessibilityProvider.BUTTON_ID) {
            "Expected accessibility focus request to refresh the focused node snapshot."
        }
        if (skiaLayer is WinUISkiaLayer) {
            val versionBeforeDiff = skiaLayer.accessibilityChangeVersion
            accessibilityProvider.textValue = "updated text"
            accessibilityProvider.includeExtraNode = true
            skiaLayer.invalidateAccessibility()
            val diffChanges = skiaLayer.consumeAccessibilityChanges(versionBeforeDiff)
            check(diffChanges.version > versionBeforeDiff) {
                "Expected accessibility diff change version to advance."
            }
            check(diffChanges.changes.any {
                it.change.type == WinUIAccessibilityChangeType.TEXT_CHANGED &&
                    it.change.nodeId == SmokeAccessibilityProvider.TEXT_ID &&
                    it.change.newValue == "updated text"
            }) {
                "Expected accessibility snapshot diff to record text changes."
            }
            check(diffChanges.changes.any {
                it.change.type == WinUIAccessibilityChangeType.NODE_ADDED &&
                    it.change.nodeId == SmokeAccessibilityProvider.EXTRA_ID
            }) {
                "Expected accessibility snapshot diff to record added nodes."
            }
            val automationModel = skiaLayer.accessibilityAutomationModel
            val rootPeer = automationModel.root()
            check(automationModel === skiaLayer.accessibilityAutomationModel)
            check(rootPeer === automationModel.root())
            check(rootPeer?.nodeId == SmokeAccessibilityProvider.ROOT_ID) {
                "Expected automation model to expose the root node."
            }
            val buttonPeer = automationModel.node(SmokeAccessibilityProvider.BUTTON_ID)
                ?: error("Expected automation model to expose the button node.")
            check(buttonPeer.controlType == AutomationControlType.Button) {
                "Expected automation model to map button role to AutomationControlType.Button."
            }
            check(PatternInterface.Invoke in buttonPeer.patterns) {
                "Expected automation model to expose Invoke pattern for clickable nodes."
            }
            check(automationModel.childrenOf(SmokeAccessibilityProvider.ROOT_ID).map { it.nodeId }.contains(SmokeAccessibilityProvider.EXTRA_ID)) {
                "Expected automation model children to reflect the current snapshot."
            }
            check(automationModel.hitTest(24f, 24f)?.nodeId == SmokeAccessibilityProvider.BUTTON_ID) {
                "Expected automation model hit-test to use Skiko accessibility bounds."
            }
            check(automationModel.invoke(SmokeAccessibilityProvider.BUTTON_ID)) {
                "Expected automation model invoke to dispatch to the provider."
            }
            val automationEvents = automationModel.changes(versionBeforeDiff)
            check(automationEvents.events.any {
                it.event == AutomationEvents.TextPatternOnTextChanged &&
                    it.nodeId == SmokeAccessibilityProvider.TEXT_ID
            }) {
                "Expected automation model to map text changes to UIA text events."
            }
            check(automationEvents.events.any {
                it.event == AutomationEvents.StructureChanged &&
                    it.structureChangeType == AutomationStructureChangeType.ChildAdded &&
                    it.nodeId == SmokeAccessibilityProvider.EXTRA_ID
            }) {
                "Expected automation model to map added nodes to UIA child-added events."
            }

            val versionBeforeChange = diffChanges.version
            skiaLayer.notifyAccessibilityChanged(
                WinUIAccessibilityChange(
                    type = WinUIAccessibilityChangeType.FOCUS_CHANGED,
                    nodeId = SmokeAccessibilityProvider.BUTTON_ID,
                )
            )
            check(automationModel !== skiaLayer.accessibilityAutomationModel)
            val changes = skiaLayer.consumeAccessibilityChanges(versionBeforeChange)
            check(changes.version > versionBeforeChange) {
                "Expected accessibility change version to advance."
            }
            check(changes.changes.any {
                it.version > versionBeforeChange &&
                    it.change.type == WinUIAccessibilityChangeType.FOCUS_CHANGED &&
                    it.change.nodeId == SmokeAccessibilityProvider.BUTTON_ID
            }) {
                "Expected accessibility focus change to be recorded."
            }
            val sameChangesAgain = skiaLayer.consumeAccessibilityChanges(versionBeforeChange)
            check(sameChangesAgain.changes == changes.changes) {
                "Expected accessibility change history reads to be stable for the same version."
            }
            check(skiaLayer.consumeAccessibilityChanges(changes.version).changes.isEmpty()) {
                "Expected accessibility change history to return no changes after the latest version."
            }
        }
        skiaLayer.accessibilityProvider = null
        check(skiaLayer.accessibilitySnapshot == null) {
            "Expected accessibility snapshot to clear with provider."
        }
        check(AutomationProperties.getName(skiaLayer.component) == accessibilityInfo.name) {
            "Expected WinUI AutomationProperties.Name to fall back to layer accessibilityInfo."
        }
        if (skiaLayer is WinUISkiaLayer) {
            Surface.makeRasterN32Premul(1, 1).use { surface ->
                try {
                    skiaLayer.renderInto(surface.canvas, nanoTime = 0L)
                    error("Expected WinUISkiaLayer.renderInto(canvas) outside native render to fail.")
                } catch (exception: IllegalStateException) {
                    check(exception.message?.contains("inside native render") == true) {
                        "Unexpected renderInto failure message: ${exception.message}"
                    }
                }
            }
        }
        println("skiko-winui-smoke: SkiaLayer surface api verified")
    }

    @OptIn(InternalWinRTApi::class)
    private fun verifyAutomationPatterns(layer: WinUISkiaLayer) {
        // Force a real QueryInterface and vtable call even when Kotlin/WinRT unwraps our own object.
        fun AutomationPeer.withPattern(pattern: PatternInterface, iid: Guid, call: (IUnknownReference) -> Unit) {
            val result = checkNotNull(getPattern(pattern))
            ComWrappersSupport.createCCWForObject(result).use { reference ->
                call(acquireInterfaceReference(reference, iid))
            }
        }

        val provider = layer.accessibilityProvider as SmokeAccessibilityProvider
        val button = layer.accessibilityPeer(SmokeAccessibilityProvider.BUTTON_ID)
        val text = layer.accessibilityPeer(SmokeAccessibilityProvider.TEXT_ID)
        button.withPattern(PatternInterface.Invoke, IInvokeProvider.IID) {
            IInvokeProvider.wrap(it).invoke()
        }
        button.withPattern(PatternInterface.Toggle, IToggleProvider.IID) {
            IToggleProvider.wrap(it).toggle()
        }
        button.withPattern(PatternInterface.ExpandCollapse, IExpandCollapseProvider.IID) {
            IExpandCollapseProvider.wrap(it).apply {
                expand()
                collapse()
            }
        }
        button.withPattern(PatternInterface.RangeValue, IRangeValueProvider.IID) {
            IRangeValueProvider.wrap(it).setValue(1.0)
        }
        button.withPattern(PatternInterface.SelectionItem, ISelectionItemProvider.IID) {
            ISelectionItemProvider.wrap(it).apply {
                check(isSelected)
                removeFromSelection()
            }
        }
        text.withPattern(PatternInterface.Value, IValueProvider.IID) {
            IValueProvider.wrap(it).apply {
                check(!isReadOnly && value == "updated text")
                setValue("new text")
            }
        }
        button.withPattern(PatternInterface.Scroll, IScrollProvider.IID) {
            IScrollProvider.wrap(it).apply {
                setScrollPercent(-1.0, 25.0)
                scroll(ScrollAmount.NoAmount, ScrollAmount.SmallIncrement)
                check(verticalScrollPercent == 26.0)
            }
        }
        check(provider.performedActions == listOf(
            WinUIAccessibilityAction.CLICK, WinUIAccessibilityAction.CLICK,
            WinUIAccessibilityAction.EXPAND, WinUIAccessibilityAction.COLLAPSE,
            WinUIAccessibilityAction.INCREMENT, WinUIAccessibilityAction.CLICK, WinUIAccessibilityAction.SET_TEXT,
        ))
    }

    @Suppress("DEPRECATION") // Exercise the legacy GetPeerFromPoint override.
    private fun verifyAutomationPeer(skiaLayer: WinUISkiaLayer) {
        println("skiko-winui-smoke: verify automation peer")
        skiaLayer.accessibilityProvider = SmokeAccessibilityProvider().also { provider ->
            provider.textValue = "updated text"
            provider.includeExtraNode = true
        }
        val rootPeer = checkNotNull(FrameworkElementAutomationPeer.createPeerForElement(skiaLayer.component))
        println("skiko-winui-smoke: automation peer getName")
        check(rootPeer.getName() == "Smoke root") {
            "Expected automation peer root name to come from accessibility root."
        }
        println("skiko-winui-smoke: automation peer getAutomationControlType")
        check(rootPeer.getAutomationControlType() == AutomationControlType.Pane) {
            "Expected automation peer root control type to be Pane."
        }
        println("skiko-winui-smoke: automation peer getClassName")
        val className = rootPeer.getClassName()
        println("skiko-winui-smoke: automation peer className $className")
        check(className == "WinUISkiaLayer") {
            "Expected WinUISkiaLayer custom peer, got $className. " +
                "onCreateAutomationPeer calls=${skiaLayer.automationPeerCreateCount}."
        }
        println("skiko-winui-smoke: automation peer getAutomationId")
        check(rootPeer.getAutomationId() == "skiko-winui-${SmokeAccessibilityProvider.ROOT_ID}") {
            "Expected automation peer root automation id fallback to include node id."
        }
        println("skiko-winui-smoke: automation peer isContentElement/isControlElement")
        check(rootPeer.isContentElement() && rootPeer.isControlElement()) {
            "Expected automation peer root to be both content and control element."
        }
        println("skiko-winui-smoke: automation peer getChildren")
        val children = checkNotNull(rootPeer.getChildren()).map { checkNotNull(it) }
        check(children.map { it.getName() }.containsAll(listOf("Smoke button", "Smoke text", "Smoke extra"))) {
            "Expected automation peer children to mirror the accessibility tree, got ${children.map { it.getName() }}."
        }
        val firstChild = rootPeer.navigate(AutomationNavigationDirection.FirstChild).toAutomationPeerOrNull()
            ?: error("Expected automation peer first-child navigation to return a peer.")
        check(firstChild.getName() == "Smoke button") {
            "Expected first child peer to be Smoke button."
        }
        val nextSibling = firstChild.navigate(AutomationNavigationDirection.NextSibling).toAutomationPeerOrNull()
            ?: error("Expected automation peer next-sibling navigation to return a peer.")
        check(nextSibling.getName() == "Smoke text") {
            "Expected next sibling peer to be Smoke text."
        }
        WinUISkiaAutomationPeer.resetDiagnostics()
        val hitPeer = checkNotNull(rootPeer.getPeerFromPoint(Point(24f, 24f)))
        val hitPeerName = hitPeer.getName()
        val hitPoint = WinUISkiaAutomationPeer.lastPeerFromPoint
        println(
            "skiko-winui-smoke: automation peer hit-test $hitPeerName " +
                "calls=${WinUISkiaAutomationPeer.peerFromPointCallCount} point=${hitPoint?.x},${hitPoint?.y}"
        )
        check(hitPeerName == "Smoke button") {
            "Expected peer hit-test to return Smoke button, got $hitPeerName. " +
                "calls=${WinUISkiaAutomationPeer.peerFromPointCallCount}, point=${hitPoint?.x},${hitPoint?.y}."
        }
        val focusedPeer = rootPeer.getFocusedElement().toAutomationPeerOrNull()
            ?: error("Expected focused automation element to be a peer.")
        check(focusedPeer.getName() == "Smoke button" && focusedPeer.hasKeyboardFocus()) {
            "Expected focused automation peer to be Smoke button."
        }
        fun samePeer(first: AutomationPeer, second: AutomationPeer): Boolean =
            (first as IWinRTObject).nativeObject.sameIdentity((second as IWinRTObject).nativeObject)

        val invokePattern = firstChild.getPattern(PatternInterface.Invoke)
            ?: error("Expected the button's Invoke pattern.")
        verifyAutomationPatterns(skiaLayer)
        val textPattern = checkNotNull(nextSibling.getPattern(PatternInterface.Value))
        check(firstChild.getPattern(PatternInterface.Value) == null) {
            "Expected unsupported patterns to return null."
        }
        repeat(100) {
            check(firstChild.getPattern(PatternInterface.Invoke) === invokePattern) {
                "Repeated Invoke queries must preserve the authored pattern provider."
            }
            check(nextSibling.getPattern(PatternInterface.Value) === textPattern) {
                "Repeated Value queries must preserve the authored pattern provider."
            }
            val repeatedChildren = checkNotNull(rootPeer.getChildren()).map { checkNotNull(it) }
            check(repeatedChildren.size == children.size && children.indices.all { index ->
                samePeer(repeatedChildren[index], children[index])
            }) {
                "Repeated UIA queries must preserve child peer COM identities."
            }
            val repeatedFirstChild = rootPeer.navigate(AutomationNavigationDirection.FirstChild)
                .toAutomationPeerOrNull() ?: error("Expected repeated first-child navigation.")
            check(samePeer(repeatedFirstChild, firstChild)) {
                "Child navigation must reuse the peer returned by getChildren."
            }
            val parent = firstChild.navigate(AutomationNavigationDirection.Parent)
                .toAutomationPeerOrNull() ?: error("Expected parent navigation.")
            check(samePeer(parent, rootPeer)) {
                "Parent navigation must return the original root peer."
            }
            check(samePeer(checkNotNull(rootPeer.getPeerFromPoint(Point(24f, 24f))), firstChild)) {
                "Hit testing must reuse the peer returned by child navigation."
            }
            val focused = rootPeer.getFocusedElement().toAutomationPeerOrNull()
                ?: error("Expected repeated focus query.")
            check(samePeer(focused, firstChild)) {
                "Focus queries must reuse the peer returned by child navigation."
            }
        }
        println("skiko-winui-smoke: automation peer verified")
    }

    private fun setWindowContent(window: Window, content: UIElement) {
        window.content = content
    }

    private fun activateWindow(window: Window) {
        window.activate()
    }

    private fun Any?.toAutomationPeerOrNull(): AutomationPeer? =
        this?.let { value -> runCatching { value.asWinRT<AutomationPeer>() }.getOrNull() }

    private companion object {
        private const val INITIAL_WIDTH = 320.0
        private const val INITIAL_HEIGHT = 240.0
        private const val RESIZED_WIDTH = 480.0
        private const val RESIZED_HEIGHT = 360.0
        private const val SHRUNK_WIDTH = 64.0
        private const val SHRUNK_HEIGHT = 32.0
    }
}

private class SmokeAccessibilityProvider : WinUIAccessibilityPatternProvider {
    var scrollPosition = 0.0
    override fun scroll(nodeId: Long) = if (nodeId == BUTTON_ID) WinUIAccessibilityScroll(
        verticalPercent = scrollPosition,
        scroll = { _, _ -> scrollPosition += 1 },
        setScrollPercent = { _, vertical -> scrollPosition = vertical },
    ) else null

    var performedActions = emptyList<WinUIAccessibilityAction>()
        private set
    var textValue = "initial text"
    var includeExtraNode = false
    private var focusedNodeId = BUTTON_ID

    override fun snapshot(): WinUIAccessibilitySnapshot = WinUIAccessibilitySnapshot(
        root = rootNode(),
        focusedNodeId = focusedNodeId,
    )

    override fun performAction(request: WinUIAccessibilityActionRequest): Boolean {
        val node = rootNode().children.firstOrNull { it.id == request.nodeId } ?: return false
        if (request.action !in node.actions) {
            return false
        }
        if (request.action == WinUIAccessibilityAction.FOCUS) {
            focusedNodeId = request.nodeId
        }
        performedActions = performedActions + request.action
        return true
    }

    private fun rootNode(): WinUIAccessibilityNode = WinUIAccessibilityNode(
        id = ROOT_ID,
        bounds = WinUIRect(0f, 0f, 320f, 240f),
        info = WinUIAccessibilityInfo(
            name = "Smoke root",
            role = WinUIAccessibilityRole.PANE,
        ),
        children = listOfNotNull(
            WinUIAccessibilityNode(
                id = BUTTON_ID,
                bounds = WinUIRect(16f, 16f, 96f, 48f),
                info = WinUIAccessibilityInfo(
                    name = "Smoke button",
                    role = WinUIAccessibilityRole.BUTTON,
                ),
                state = WinUIAccessibilityState(
                    focusable = true,
                    focused = focusedNodeId == BUTTON_ID,
                    checked = true,
                    expanded = false,
                    selected = true,
                ),
                actions = setOf(
                    WinUIAccessibilityAction.CLICK,
                    WinUIAccessibilityAction.EXPAND,
                    WinUIAccessibilityAction.COLLAPSE,
                    WinUIAccessibilityAction.INCREMENT,
                    WinUIAccessibilityAction.DECREMENT,
                    WinUIAccessibilityAction.FOCUS,
                ),
            ),
            WinUIAccessibilityNode(
                id = TEXT_ID,
                bounds = WinUIRect(16f, 72f, 160f, 32f),
                info = WinUIAccessibilityInfo(
                    name = "Smoke text",
                    role = WinUIAccessibilityRole.TEXT,
                ),
                state = WinUIAccessibilityState(
                    focusable = true,
                    focused = focusedNodeId == TEXT_ID,
                ),
                value = textValue,
                actions = setOf(WinUIAccessibilityAction.FOCUS, WinUIAccessibilityAction.SET_TEXT),
            ),
            if (includeExtraNode) {
                WinUIAccessibilityNode(
                    id = EXTRA_ID,
                    bounds = WinUIRect(16f, 112f, 120f, 32f),
                    info = WinUIAccessibilityInfo(
                        name = "Smoke extra",
                        role = WinUIAccessibilityRole.TEXT,
                    ),
                )
            } else {
                null
            },
        ),
    )

    companion object {
        const val ROOT_ID = 1L
        const val BUTTON_ID = 2L
        const val TEXT_ID = 3L
        const val EXTRA_ID = 4L
    }
}

private data class SmokeOptions(
    val autoExit: Boolean = true,
    val useGeneratedWindowApi: Boolean = true,
    val useApplicationExit: Boolean = true,
    val useApplicationCurrent: Boolean = false,
    val closeBeforeApplicationExit: Boolean = true,
    val verifyInputHandler: Boolean = true,
    val verifyFocusAfterDispatcher: Boolean = false,
    val useLayerAttach: Boolean = false,
    // Matches the self-contained layout that samples/SkiaWinUISample stages.
    val windowsAppSdkDeployment: WindowsAppSdkDeploymentMode = WindowsAppSdkDeploymentMode.SelfContained,
) {
    companion object {
        fun from(args: Array<String>): SmokeOptions =
            SmokeOptions(
                windowsAppSdkDeployment = if (args.contains("--framework-dependent-windows-app-sdk")) {
                    WindowsAppSdkDeploymentMode.FrameworkDependent
                } else {
                    WindowsAppSdkDeploymentMode.SelfContained
                },
                autoExit = !args.contains("--keep-open"),
                useGeneratedWindowApi = !args.contains("--direct-window-vtable"),
                useApplicationExit = !args.contains("--use-process-exit"),
                useApplicationCurrent = args.contains("--use-application-current"),
                closeBeforeApplicationExit = !args.contains("--application-exit-before-close"),
                verifyInputHandler = !args.contains("--skip-input-handler-check"),
                verifyFocusAfterDispatcher = args.contains("--verify-focus-after-dispatcher"),
                useLayerAttach = args.contains("--use-layer-attach"),
            )
    }
}

private class CountingInputHandler : WinUIInputHandler {
    var pointerEvents = 0
        private set
    var keyEvents = 0
        private set
    var textInputEvents = 0
        private set
    var textCompositionEvents = 0
        private set
    var focusEvents = 0
        private set

    override fun onPointerEvent(event: WinUIPointerEvent): Boolean {
        pointerEvents += 1
        return false
    }

    override fun onKeyEvent(event: WinUIKeyEvent): Boolean {
        keyEvents += 1
        return false
    }

    override fun onTextInputEvent(event: WinUITextInputEvent): Boolean {
        textInputEvents += 1
        return false
    }

    override fun onTextCompositionEvent(event: WinUITextCompositionEvent): Boolean {
        textCompositionEvents += 1
        return false
    }

    override fun onFocusEvent(event: WinUIFocusEvent): Boolean {
        focusEvents += 1
        return false
    }
}
